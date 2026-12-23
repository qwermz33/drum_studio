package com.qwermz33.drumstudio;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int BG=0xff11121c, PANEL=0xff1d1f2c, LINE=0xff34364a, FG=0xfff0effa,
        MUTED=0xffa5a7bd, ACCENT=0xffac9bff, GREEN=0xff69d5be;
    private static final String[] INSTRUMENTS={"Бочка","Малый","Хэт","Том малый","Том средний","Том большой"};
    private static final int[] DEFAULT_THRESHOLDS={-28,-28,-35,-28,-28,-28};
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final float[] db=new float[32];
    private final String[] names=new String[32];
    private final int[] mapping=new int[6], threshold=new int[6], counts=new int[6];
    private final long[] flashes=new long[6];
    private final HitDetector[] detectors=new HitDetector[6];
    private final LevelBar[] instrumentBars=new LevelBar[6], channelBars=new LevelBar[32];
    private final TextView[] countViews=new TextView[6], channelLabels=new TextView[32];
    private final Spinner[] channelSpinners=new Spinner[6];
    private final SeekBar[] sliders=new SeekBar[6];
    private final ArrayList<Hit> hits=new ArrayList<>();
    private SharedPreferences prefs;
    private X32Client client;
    private int generation=0, bpm=100, demoTick;
    private boolean running=false, demo=false, recording=false, binding=false, demoUnmapped=false;
    private long recordStart=0,lastPacket=0;
    private int packetCount=0;
    private double packetInterval=0;
    private TextView status, rate, bpmView, hitCount;
    private EditText ip;
    private Button connect, demoBtn, record;
    private LinearLayout inputList;
    private ScoreView score;
    private final Runnable renderTick = new Runnable(){
        public void run(){
            drawLive();
            ui.postDelayed(this, 100);
        }
    };
    private final Runnable demoLoop = new Runnable(){
        public void run(){
            if(!demo || !running)return;
            float[] levels=new float[32];
            Arrays.fill(levels,0.001f);
            int i=demoTick++;
            if(i%10==0) pulseDemo(levels,0,0.75f);
            if(i%10==5) pulseDemo(levels,1,0.6f);
            if(i%5==0) pulseDemo(levels,2,0.35f);
            if(i%40==29) pulseDemo(levels,3,0.5f);
            if(i%40==31) pulseDemo(levels,4,0.5f);
            if(i%40==33) pulseDemo(levels,5,0.5f);
            feed(levels,System.nanoTime()/1_000_000L);
            ui.postDelayed(this,50);
        }
    };
    private void pulseDemo(float[] signal,int inst,float v){
        int ch=mapping[inst];
        if(ch<0){if(!demoUnmapped)return;ch=inst;}
        signal[ch]=Math.max(signal[ch],v);
    }

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("studio",MODE_PRIVATE);
        Arrays.fill(db,-90);
        for(int i=0;i<6;i++){
            mapping[i]=prefs.getInt("channel"+i,-1);
            threshold[i]=prefs.getInt("threshold"+i,DEFAULT_THRESHOLDS[i]);
            detectors[i]=new HitDetector();
        }
        bpm=prefs.getInt("bpm",100);
        if(android.os.Build.VERSION.SDK_INT>=35){
            getWindow().getDecorView().setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return insets;
            });
        }
        buildUI();
        ui.post(renderTick);
    }
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable rounded(int fill,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));return d;
    }
    private TextView label(String t,float size,int color){
        TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);return v;
    }
    private TextView heading(String t){
        TextView v=label(t,19,FG);v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;
    }
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private LinearLayout card(){
        LinearLayout l=col();l.setBackground(rounded(PANEL,18));l.setPadding(dp(16),dp(14),dp(16),dp(14));return l;
    }
    private void add(LinearLayout parent,View child,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);parent.addView(child,lp);
    }
    private void weight(LinearLayout parent,View child,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(gap);parent.addView(child,lp);
    }
    private Button btn(String t,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(t);b.setAllCaps(false);b.setTextSize(14);b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));b.setTextColor(primary?BG:FG);b.setBackground(rounded(primary?ACCENT:LINE,12));
        b.setPadding(dp(8),dp(8),dp(8),dp(8));b.setOnClickListener(v->action.run());return b;
    }
    private void buildUI(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        LinearLayout root=col();root.setPadding(dp(16),dp(18),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        LinearLayout titleRow=row();
        TextView title=label("DrumStudio",30,FG);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        titleRow.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView ver=label("0.1  /  X32",12,ACCENT);titleRow.addView(ver);add(root,titleRow,0);

        LinearLayout network=card();add(root,network,18);
        add(network,heading("Подключение"),0);
        status=label("Не подключён",14,MUTED);add(network,status,6);
        ip=new EditText(this);ip.setSingleLine(true);ip.setTextSize(16);ip.setTextColor(FG);ip.setHintTextColor(MUTED);
        ip.setHint("IP пульта, например 192.168.1.32");ip.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        ip.setPadding(dp(12),dp(9),dp(12),dp(9));ip.setBackground(rounded(BG,10));
        ip.setText(prefs.getString("ip",""));add(network,ip,14);
        LinearLayout buttons=row();connect=btn("Подключить",true,this::toggleConnection);
        demoBtn=btn("Демо",false,this::toggleDemo);weight(buttons,connect,0);weight(buttons,demoBtn,8);add(network,buttons,10);
        rate=label("Пакеты: 0  ·  частота: —",12,MUTED);add(network,rate,9);
        add(network,label("Телефон и пульт должны быть в одной локальной сети. Приложение не изменяет настройки пульта.",12,MUTED),7);

        LinearLayout notation=card();add(root,notation,12);
        LinearLayout rhythm=row();rhythm.addView(heading("Нотная запись"),new LinearLayout.LayoutParams(0,-2,1));
        rhythm.addView(btn("−",false,()->changeBpm(-1)),new LinearLayout.LayoutParams(dp(42),dp(44)));
        bpmView=label(bpm+" BPM",14,FG);bpmView.setGravity(Gravity.CENTER);rhythm.addView(bpmView,new LinearLayout.LayoutParams(dp(84),-2));
        rhythm.addView(btn("+",false,()->changeBpm(1)),new LinearLayout.LayoutParams(dp(42),dp(44)));
        add(notation,rhythm,0);
        score=new ScoreView();notation.addView(score,new LinearLayout.LayoutParams(-1,dp(135)));
        hitCount=label("Удары: 0",13,MUTED);add(notation,hitCount,0);
        LinearLayout recRow=row();record=btn("Начать запись",true,this::toggleRecord);
        weight(recRow,record,0);weight(recRow,btn("Очистить",false,this::clearHits),8);add(notation,recRow,12);
        add(notation,label("Черновая сетка 4/4 · 1/16. Показывает последние 2 такта; длительности пока не определяются.",12,MUTED),8);

        LinearLayout setup=card();add(root,setup,12);add(setup,heading("Микрофоны"),0);
        add(setup,label("Назначь каждому инструменту свой канал. Порог ниже — чувствительность выше.",12,MUTED),6);
        for(int i=0;i<6;i++) buildInstrument(setup,i);

        LinearLayout all=card();add(root,all,12);
        add(all,heading("Все входы X32"),0);
        add(all,label("Проверка каналов и уровня звука в dBFS.",12,MUTED),5);
        inputList=col();
        Button show=btn("Показать 32 канала",false,()->{boolean visible=inputList.getVisibility()==View.VISIBLE;inputList.setVisibility(visible?View.GONE:View.VISIBLE);});
        add(all,show,10);inputList.setVisibility(View.GONE);add(all,inputList,8);
        for(int ch=0;ch<32;ch++){
            LinearLayout rr=row();TextView name=label(channelTitle(ch),12,MUTED);name.setSingleLine(true);
            channelLabels[ch]=name;rr.addView(name,new LinearLayout.LayoutParams(dp(110),-2));
            LevelBar bar=new LevelBar();channelBars[ch]=bar;rr.addView(bar,new LinearLayout.LayoutParams(0,dp(24),1));
            add(inputList,rr,3);
        }
        updateControls();
    }
    private void buildInstrument(LinearLayout parent,int i){
        View line=new View(this);line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams sep=new LinearLayout.LayoutParams(-1,dp(1));sep.topMargin=dp(12);parent.addView(line,sep);
        LinearLayout top=row();
        TextView title=label(INSTRUMENTS[i],16,FG);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        countViews[i]=label("0",16,ACCENT);top.addView(countViews[i]);add(parent,top,10);
        Spinner spinner=new Spinner(this,Spinner.MODE_DROPDOWN);channelSpinners[i]=spinner;
        refillSpinner(i);spinner.setSelection(mapping[i]+1);add(parent,spinner,5);
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
                if(binding)return;
                int newChannel=pos-1;
                if(mapping[i]!=newChannel){
                    mapping[i]=newChannel;detectors[i].reset();
                    prefs.edit().putInt("channel"+i,newChannel).apply();
                    if(newChannel>=0){
                        for(int other=0;other<6;other++)if(other!=i&&mapping[other]==newChannel){
                            Toast.makeText(MainActivity.this,"Один канал назначен на два инструмента",Toast.LENGTH_SHORT).show();break;
                        }
                    }
                }
            }
            @Override public void onNothingSelected(AdapterView<?> p){}
        });
        LevelBar bar=new LevelBar();instrumentBars[i]=bar;add(parent,bar,5);
        bar.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(35)));
        LinearLayout adjust=row();TextView th=label("Порог "+threshold[i]+" dB",12,MUTED);adjust.addView(th,new LinearLayout.LayoutParams(dp(95),-2));
        SeekBar seek=new SeekBar(this);sliders[i]=seek;seek.setMax(55);seek.setProgress(threshold[i]+60);
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        adjust.addView(seek,new LinearLayout.LayoutParams(0,-2,1));add(parent,adjust,3);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){
                threshold[i]=progress-60;th.setText("Порог "+threshold[i]+" dB");
                if(user){detectors[i].reset();prefs.edit().putInt("threshold"+i,threshold[i]).apply();}
            }
            public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
        });
    }
    private String channelTitle(int ch){
        String n=names[ch];return String.format(Locale.US,"CH %02d%s",ch+1,n==null||n.trim().isEmpty()?"":"  "+n.trim());
    }
    private void refillSpinner(int i){
        String[] options=new String[33];options[0]="Не назначен";for(int ch=0;ch<32;ch++)options[ch+1]=channelTitle(ch);
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,options);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        channelSpinners[i].setAdapter(a);
        channelSpinners[i].setSelection(mapping[i]+1);
    }
    private void refreshNames(){
        binding=true;for(int i=0;i<6;i++)refillSpinner(i);binding=false;
        for(int ch=0;ch<32;ch++)channelLabels[ch].setText(channelTitle(ch));
    }
    private void changeBpm(int delta){
        if(recording)return;
        bpm=Math.max(30,Math.min(300,bpm+delta));bpmView.setText(bpm+" BPM");prefs.edit().putInt("bpm",bpm).apply();
    }
    private boolean validIp(String s){
        String[] parts=s.split("\\.",-1);if(parts.length!=4)return false;
        try{for(String p:parts)if(!p.matches("[0-9]{1,3}")||Integer.parseInt(p)>255)return false;return true;}catch(Exception e){return false;}
    }
    private void toggleConnection(){
        if(running&&!demo){stopSource();return;}
        String addr=ip.getText().toString().trim();
        if(!validIp(addr)){ip.setError("Введи IPv4-адрес пульта");return;}
        stopSource();prefs.edit().putString("ip",addr).apply();running=true;demo=false;
        int token=++generation;status.setText("Ожидание данных X32…");status.setTextColor(MUTED);
        client=new X32Client(addr,new X32Client.Listener(){
            public void onLevels(float[] levels,long t){ui.post(()->{if(generation==token&&running)feed(levels,t);});}
            public void onName(int ch,String name){ui.post(()->{
                if(generation==token&&running){names[ch-1]=name;channelLabels[ch-1].setText(channelTitle(ch-1));ui.removeCallbacks(nameRefresh);ui.postDelayed(nameRefresh,350);}
            });}
            public void onStatus(String s){ui.post(()->{
                if(generation==token&&running){status.setText(s);status.setTextColor(s.equals("X32 подключён")?GREEN:MUTED);}
            });}
        });
        updateControls();client.start();
    }
    private final Runnable nameRefresh=()->refreshNames();
    private void toggleDemo(){
        if(demo){stopSource();return;}
        stopSource();running=true;demo=true;demoTick=0;
        demoUnmapped=true;for(int ch:mapping)if(ch>=0)demoUnmapped=false;
        status.setText(demoUnmapped?"Демо · CH 01–06 (временное назначение)":"Демо · симуляция сигналов");
        status.setTextColor(ACCENT);updateControls();ui.post(demoLoop);
    }
    private void stopSource(){
        generation++;running=false;demo=false;recording=false;demoUnmapped=false;
        if(client!=null){client.close();client=null;}
        ui.removeCallbacks(demoLoop);ui.removeCallbacks(nameRefresh);
        Arrays.fill(db,-90);Arrays.fill(names,null);lastPacket=0;packetCount=0;packetInterval=0;
        for(HitDetector d:detectors)d.reset();
        if(status!=null){status.setText("Не подключён");status.setTextColor(MUTED);refreshNames();updateControls();drawLive();}
    }
    private void updateControls(){
        connect.setText(running&&!demo?"Отключить":"Подключить");demoBtn.setText(demo?"Стоп демо":"Демо");
        record.setText(recording?"Остановить":"Начать запись");ip.setEnabled(!running||demo);
        for(Spinner s:channelSpinners)if(s!=null)s.setEnabled(!recording);
    }
    private void toggleRecord(){
        if(recording){recording=false;updateControls();return;}
        if(!running||lastPacket==0){Toast.makeText(this,"Сначала подключи пульт или включи демо",Toast.LENGTH_SHORT).show();return;}
        boolean has=demo&&demoUnmapped;for(int ch:mapping)has|=ch>=0;
        if(!has){Toast.makeText(this,"Назначь хотя бы один инструмент",Toast.LENGTH_SHORT).show();return;}
        clearHits();recordStart=System.nanoTime()/1_000_000L;recording=true;
        updateControls();
    }
    private void clearHits(){hits.clear();Arrays.fill(counts,0);Arrays.fill(flashes,0);
        if(recording)recordStart=System.nanoTime()/1_000_000L;drawLive();}
    private void feed(float[] levels,long timestamp){
        if(lastPacket>0&&timestamp-lastPacket>600){for(HitDetector d:detectors)d.reset();packetInterval=0;}
        else if(lastPacket>0&&timestamp>lastPacket){double diff=timestamp-lastPacket;packetInterval=packetInterval==0?diff:0.9*packetInterval+0.1*diff;}
        lastPacket=timestamp;packetCount++;
        for(int ch=0;ch<32;ch++)db[ch]=Osc.db(levels[ch]);
        for(int i=0;i<6;i++){
            int ch=effectiveChannel(i);
            if(ch<0)continue;
            if(detectors[i].accept(db[ch],threshold[i],timestamp)){
                flashes[i]=SystemClock.elapsedRealtime()+180;
                if(recording&&timestamp>=recordStart){
                    counts[i]++;
                    int step=(int)Math.round((timestamp-recordStart)*bpm/15000.0);
                    if(hits.size()>=20000)hits.remove(0);
                    hits.add(new Hit(i,step));
                }
            }
        }
        drawLive();
    }
    private int effectiveChannel(int i){return demo&&demoUnmapped&&mapping[i]<0?i:mapping[i];}
    private void drawLive(){
        if(rate==null)return;
        boolean stale=lastPacket>0&&System.nanoTime()/1_000_000L-lastPacket>1000;
        rate.setText("Пакеты: "+packetCount+"  ·  частота: "+(!stale&&packetInterval>0?String.format(Locale.US,"%.1f Гц",1000.0/packetInterval):"—"));
        if(stale&&recording){recording=false;updateControls();}
        for(int i=0;i<6;i++){
            int ch=effectiveChannel(i);
            instrumentBars[i].set(ch<0||stale?-90:db[ch],threshold[i],SystemClock.elapsedRealtime()<flashes[i]);
            countViews[i].setText(String.valueOf(counts[i]));
        }
        if(inputList.getVisibility()==View.VISIBLE)for(int ch=0;ch<32;ch++)channelBars[ch].set(stale?-90:db[ch],Float.NaN,false);
        int sum=0;for(int n:counts)sum+=n;hitCount.setText("Удары: "+sum+(recording?"  ·  запись идёт":""));score.invalidate();
    }
    @Override protected void onStop(){super.onStop();stopSource();}
    @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);if(client!=null)client.close();super.onDestroy();}
    private static final class Hit{
        final int instrument,step;Hit(int instrument,int step){this.instrument=instrument;this.step=step;}
    }
    private class LevelBar extends View{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float level=-90,th=Float.NaN;boolean active;
        LevelBar(){super(MainActivity.this);setMinimumHeight(dp(28));}
        void set(float db,float threshold,boolean act){level=db;th=threshold;active=act;invalidate();}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),right=Math.max(dp(20),w-dp(53)),y=h*.5f;
            p.setColor(BG);c.drawRoundRect(0,y-dp(5),right,y+dp(5),dp(5),dp(5),p);
            float fraction=Math.max(0,Math.min(1,(level+60)/60));
            p.setColor(active?ACCENT:GREEN);if(fraction>0)c.drawRoundRect(0,y-dp(5),right*fraction,y+dp(5),dp(5),dp(5),p);
            if(!Float.isNaN(th)){float x=right*Math.max(0,Math.min(1,(th+60)/60));p.setColor(FG);p.setStrokeWidth(dp(1.5f));c.drawLine(x,y-dp(8),x,y+dp(8),p);}
            p.setColor(MUTED);p.setTextSize(dp(11));p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(level<=-90?"—":Math.round(level)+" dB",w,y+dp(4),p);
        }
    }
    private class ScoreView extends View{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);ScoreView(){super(MainActivity.this);}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),line=dp(9),top=dp(38),left=dp(36),right=w-dp(6);
            if(right<=left)return;
            p.setColor(MUTED);p.setStrokeWidth(dp(1));
            for(int i=0;i<5;i++)c.drawLine(dp(3),top+i*line,right,top+i*line,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));c.drawRect(dp(5),top,dp(10),top+line*4,p);p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(14));c.drawText("4",dp(22),top+line*1.6f,p);c.drawText("4",dp(22),top+line*3.6f,p);
            int latest=hits.isEmpty()?0:hits.get(hits.size()-1).step;
            int first=Math.max(0,(latest/16-1)*16);
            float sw=(right-left)/32;
            for(int n=0;n<=32;n+=16){float x=left+n*sw;p.setColor(LINE);p.setStrokeWidth(dp(1));c.drawLine(x,top-dp(2),x,top+line*4+dp(2),p);}
            p.setTextSize(dp(10));p.setColor(MUTED);c.drawText(String.valueOf(first/16+1),left+dp(5),top-dp(12),p);c.drawText(String.valueOf(first/16+2),left+16*sw+dp(5),top-dp(12),p);
            float[] pos={3.5f,1.5f,-.5f,.5f,1f,2.5f};
            int[] mask=new int[32];
            for(int h=hits.size()-1;h>=0;h--){Hit hit=hits.get(h);int step=hit.step-first;if(step<0)break;if(step<32)mask[step]|=1<<hit.instrument;}
            for(int step=0;step<32;step++)if(mask[step]!=0){
                float x=left+(step+.5f)*sw;float min=0,max=0;boolean firstNote=true;
                for(int i=0;i<6;i++)if((mask[step]&(1<<i))!=0){
                    float y=top+pos[i]*line;
                    if(firstNote){min=max=y;firstNote=false;}else{min=Math.min(min,y);max=Math.max(max,y);}
                    p.setColor(FG);p.setStrokeWidth(dp(1.5f));
                    if(i==2){c.drawLine(x-dp(3),y-dp(3),x+dp(3),y+dp(3),p);c.drawLine(x-dp(3),y+dp(3),x+dp(3),y-dp(3),p);}
                    else c.drawOval(x-dp(3.2f),y-dp(2.5f),x+dp(3.2f),y+dp(2.5f),p);
                }
                p.setStrokeWidth(dp(1.2f));c.drawLine(x+dp(3),max,x+dp(3),min-dp(17),p);
            }
            if(hits.isEmpty()){p.setColor(MUTED);p.setTextSize(dp(12));c.drawText("Ноты появятся после начала записи",w/2,top+line*4+dp(27),p);}
        }
    }
}
