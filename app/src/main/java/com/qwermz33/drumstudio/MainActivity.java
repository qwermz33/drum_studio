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
import android.view.MotionEvent;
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
    private static final int[] DEFAULT_THRESHOLDS={-28,-31,-35,-28,-30,-28};
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final float[] db=new float[32];
    private final int[] icons=new int[32];
    private final String[] names=new String[32];
    private final int[] mapping=new int[6], threshold=new int[6], counts=new int[6];
    private final long[] flashes=new long[6];
    private final HitDetector[] detectors=new HitDetector[6];
    private final LevelBar[] instrumentBars=new LevelBar[6], channelBars=new LevelBar[32];
    private final TextView[] countViews=new TextView[6], channelLabels=new TextView[32];
    private final Spinner[] channelSpinners=new Spinner[6];
    private final SeekBar[] sliders=new SeekBar[6];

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
            if(recording&&now()<recordStart){demoTick=0;i=-1;}
            if(i%10==0) pulseDemo(levels,0,0.75f);
            if(i%10==5) pulseDemo(levels,1,0.6f);
            if(i%5==0) pulseDemo(levels,2,0.35f);
            if(i%40==29) pulseDemo(levels,3,0.5f);
            if(i%40==31) pulseDemo(levels,4,0.5f);
            if(i%40==33) pulseDemo(levels,5,0.5f);
            feed(levels,System.nanoTime()/1_000_000L);
            ui.postDelayed(this,Math.round(6000.0/bpm));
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
            mapping[i]=prefs.getInt("channel"+i,-1);manual[i]=prefs.getBoolean("manual"+i,false);
            threshold[i]=prefs.getInt("threshold"+i,DEFAULT_THRESHOLDS[i]);
            detectors[i]=new HitDetector();
        }
        bpm=prefs.getInt("bpm",100);
        numerator=prefs.getInt("num",4);denominator=prefs.getInt("den",4);
        for(int j=0;j<6;j++)lab.restore(j,prefs.getString("lab"+j,""));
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
    private final Lab lab=new Lab();
    private final Button[] learnButtons=new Button[6];
    private final float[] peaks=new float[6];
    private final long[] times=new long[6];
    private int pending, numerator=4,denominator=4,lastBeat=-1;
    private long windowStart;
    private Meter meter,takeMeter;
    private TextView metroText,labText;
    private Button signature,clearButton;
    private Switch protection;
    private Swing swing;
    private android.media.ToneGenerator tone;
    private static long now(){return System.nanoTime()/1000000L;}
    private final Runnable finishWindow=this::flush;
    private void discard(){
        ui.removeCallbacks(finishWindow);pending=0;
    }
    private void flush(){
        int mask=pending;
        discard();
        if(mask==0)return;
        if(lab.target>=0){
            int src=lab.target;
            if(lab.learn(peaks,mask,windowStart)){
                prefs.edit().putString("lab"+src,lab.encode(src)).apply();
                notice(INSTRUMENTS[src]+"  ·  8/8\nКалибровка сохранена",true);
            }
            updateControls();return;
        }
        if(!demo&&protection.isChecked())mask=lab.filter(mask,peaks);
        for(int i=0;i<6;i++)if((mask&(1<<i))!=0){
            flashes[i]=SystemClock.elapsedRealtime()+180;
            if(recording&&times[i]>=recordStart){
                counts[i]++;
                
                hits.add(new Notation.Hit(i,(times[i]-recordStart)*meter.bpm/2500.0));dirty=true;
            }
        }
    }
    private boolean fresh(){return running&&lastPacket>0&&now()-lastPacket<1000;}
    private boolean validMapping(){
        boolean[] used=new boolean[32];
        for(int ch:mapping)if(ch>=0){
            if(used[ch]){notice("Назначь каждому инструменту отдельный канал",false);return false;}
            used[ch]=true;
        }
        return true;
    }
    private void calibrate(int i){
        if(lab.target==i){discard();lab.cancel();updateControls();return;}
        if(!fresh()||demo||mapping[i]<0){
            notice("Подключи X32 и назначь канал",false);return;
        }
        if(!validMapping())return;
        discard();lab.begin(i);updateControls();
    }
    private void resetLab(){
        discard();lab.forget();
        SharedPreferences.Editor e=prefs.edit();
        for(int j=0;j<6;j++)e.remove("lab"+j);
        e.apply();
        if(labText!=null)updateControls();
    }
    private void buildLab(LinearLayout root){
        LinearLayout l=card();add(root,l,12);
        add(l,heading("Lab · Калибровка"),0);
        protection=new Switch(this);protection.setText("Подавлять соседние удары");
        protection.setChecked(prefs.getBoolean("protect",true));
        protection.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("protect",on).apply());
        add(l,protection,8);
        add(l,label("Сначала назначь все каналы. Сыграй 8 одиночных ударов разной силы с интервалом около секунды. При смене каналов калибровка сбросится.",13,MUTED),8);
        labText=label("",14,GREEN);add(l,labText,8);
        for(int i=0;i<6;i++){
            int k=i;
            learnButtons[i]=btn("",false,()->calibrate(k));add(l,learnButtons[i],6);
        }
    }
    private void chooseMeter(){
        NumberPicker n=new NumberPicker(this),d=new NumberPicker(this);
        n.setMinValue(1);n.setMaxValue(16);n.setValue(numerator);
        d.setMinValue(0);d.setMaxValue(5);d.setDisplayedValues(new String[]{"1","2","4","8","16","32"});
        d.setValue(Integer.numberOfTrailingZeros(denominator));
        LinearLayout l=row();weight(l,n,0);l.addView(label("/",24,FG));weight(l,d,0);
        new android.app.AlertDialog.Builder(this).setTitle("Размер такта").setView(l)
            .setNegativeButton("Отмена",null).setPositiveButton("Готово",(dialog,which)->{
                n.clearFocus();d.clearFocus();numerator=n.getValue();denominator=1<<d.getValue();
                prefs.edit().putInt("num",numerator).putInt("den",denominator).apply();
                dirty=true;updateControls();refreshScore();
            }).show();
    }
    private class Swing extends View{
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Swing(){super(MainActivity.this);}
        protected void onDraw(Canvas c){
            float cx=getWidth()/2f,cy=getHeight()-dp(6),r=cy-dp(8);
            double angle=recording?-1.03*Math.cos(Math.PI*Math.max(0,now()-meter.start)/meter.beatMs):0;
            float x=cx+(float)Math.sin(angle)*r,y=cy-(float)Math.cos(angle)*r;
            paint.setColor(LINE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));
            c.drawArc(cx-r,cy-r,cx+r,cy+r,211,118,false,paint);
            paint.setColor(ACCENT);paint.setStrokeWidth(dp(3));c.drawLine(cx,cy,x,y,paint);
            paint.setStyle(Paint.Style.FILL);paint.setColor(GREEN);c.drawCircle(x,y,dp(5),paint);
            if(recording)postInvalidateOnAnimation();
        }
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!recording)return;
            long time=now();
            int b=meter.index(time);
            if(b>=0&&b!=lastBeat){
                lastBeat=b;
                boolean count=b<2*numerator;
                if(meter.audible(b)&&tone!=null)tone.startTone(b%numerator==0?android.media.ToneGenerator.TONE_DTMF_D:android.media.ToneGenerator.TONE_PROP_BEEP,
                    (int)Math.min(b%numerator==0?85:42,meter.beatMs*.65));
                metroText.setText((count?"Отсчёт "+(b/numerator+1)+"/2":"Такт "+(b/numerator-1))+"   ·   "+(b%numerator+1)+" / "+numerator);
                if(!count)record.setText("Остановить");
            }
            ui.postDelayed(this,Math.max(1,meter.start+Math.round((b+1)*meter.beatMs)-time));
        }
    };
    private void endSession(){
        discard();lab.cancel();recording=false;ui.removeCallbacks(tick);
        if(tone!=null){tone.stopTone();tone.release();tone=null;}
        metroText.setText("Два такта отсчёта и клик до остановки");swing.invalidate();
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private LinearLayout banner;
    private TextView bannerIcon,bannerText;
    private final Runnable hideBanner=()->{
        banner.animate().alpha(0).translationY(dp(12)).setDuration(170)
            .withEndAction(()->banner.setVisibility(View.GONE)).start();
    };
    private void attachBanner(ScrollView scroll){
        FrameLayout host=new FrameLayout(this);
        host.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        banner=row();banner.setPadding(dp(14),dp(13),dp(14),dp(13));
        banner.setElevation(dp(9));banner.setVisibility(View.GONE);
        bannerIcon=label("",18,BG);bannerIcon.setGravity(Gravity.CENTER);
        banner.addView(bannerIcon,new LinearLayout.LayoutParams(dp(28),dp(28)));
        bannerText=label("",14,FG);bannerText.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        weight(banner,bannerText,12);
        banner.setOnClickListener(v->{ui.removeCallbacks(hideBanner);hideBanner.run();});
        banner.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        lp.setMargins(dp(18),0,dp(18),dp(22));host.addView(banner,lp);
        setContentView(host);
    }
    private void notice(String message,boolean ok){
        ui.removeCallbacks(hideBanner);banner.animate().cancel();
        int tint=ok?GREEN:0xffffbf89;
        GradientDrawable bg=rounded(ok?0xff1a3033:0xff35282a,16);
        bg.setStroke(dp(1),ok?0xff396763:0xff78574a);
        banner.setBackground(bg);
        bannerIcon.setBackground(rounded(tint,14));bannerIcon.setText(ok?"✓":"!");
        bannerText.setText(message);banner.setAlpha(0f);banner.setTranslationY(dp(14));
        banner.setVisibility(View.VISIBLE);
        banner.animate().alpha(1).translationY(0).setDuration(190).start();
        ui.postDelayed(hideBanner,ok?2400:3600);
    }
    private final boolean[] manual=new boolean[6];
    private Button remap,traceStart,traceSave;
    private TextView mappingInfo,traceInfo;
    private Trace trace;
    private boolean writing;
    private int exercise;
    private final String[] tags={"quiet","snare","hat","snare_hat","kick","kick_hat","tom_small","tom_mid","tom_big","groove","roll"};
    private boolean collecting(){return trace!=null&&trace.active;}
    private void autoAssign(){
        refreshNames();
        if(client==null||recording||lab.target>=0||collecting())return;
        int n=0;for(String s:names)if(s!=null)n++;
        if(n<32){mappingInfo.setText("Получено названий: "+n+"/32. При необходимости обнови список.");return;}
        int[] proposed=ChannelMap.propose(names,icons,mapping,manual);
        if(!Arrays.equals(proposed,mapping)){
            SharedPreferences.Editor edit=prefs.edit();
            for(int i=0;i<6;i++){
                mapping[i]=proposed[i];edit.putInt("channel"+i,mapping[i]);detectors[i].reset();
            }
            edit.apply();resetLab();refreshNames();
        }
        int assigned=0;for(int ch:mapping)if(ch>=0)assigned++;
        mappingInfo.setText("Назначено "+assigned+"/6  ·  "+(assigned==6?"Проверь каналы ниже":"Для остальных выбери канал вручную"));
    }
    private void retryNames(){
        if(client==null){notice("Сначала подключи X32",false);return;}
        for(int i=0;i<6;i++){manual[i]=false;prefs.edit().putBoolean("manual"+i,false).apply();}
        Arrays.fill(names,null);Arrays.fill(icons,0);mappingInfo.setText("Запрашиваю названия каналов…");
        client.reloadNames=true;
    }
    private void buildTrace(LinearLayout root){
        LinearLayout l=card();add(root,l,12);add(l,heading("Диагностика X32"),0);
        add(l,label("Выбирай этап перед игрой. Пишутся уровни 32 входов, Gate, динамика и доступный RTA. Без аудио. До 5 минут.",12,MUTED),6);
        Spinner stages=new Spinner(this);
        String[] list={"Тишина","Малый","Хэт","Малый + хэт","Бочка","Бочка + хэт","Том малый","Том средний","Том большой","Ритм","Дробь"};
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,list);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        stages.setAdapter(a);
        stages.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> v,View child,int pos,long id){
                exercise=pos;if(collecting())trace.tag=tags[pos];
            }
            public void onNothingSelected(AdapterView<?> v){}
        });
        add(l,stages,8);
        traceInfo=label("Нет записи",13,GREEN);add(l,traceInfo,6);
        traceStart=btn("Начать диагностику",true,this::toggleTrace);
        traceSave=btn("Сохранить CSV",false,this::saveTrace);
        add(l,traceStart,10);add(l,traceSave,6);
    }
    private void beginTrace(){
        if(!fresh()||client==null||!validMapping()){notice("Проверь подключение и каналы",false);return;}
        trace=new Trace(now(),mapping);trace.tag=tags[exercise];
        client.diagnostics=true;traceInfo.setText("Ожидание пакетов…");
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);updateControls();
    }
    private void toggleTrace(){
        if(collecting()){finishTrace();return;}
        if(trace==null){beginTrace();return;}
        new android.app.AlertDialog.Builder(this).setTitle("Заменить предыдущую диагностику?")
          .setNegativeButton("Отмена",null).setPositiveButton("Начать",(d,k)->beginTrace()).show();
    }
    private void finishTrace(){
        if(client!=null)client.diagnostics=false;
        if(trace!=null){
            trace.active=false;traceInfo.setText(trace.summary());
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            updateControls();
        }
    }
    private void saveTrace(){
        android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);i.setType("text/csv");
        i.putExtra(android.content.Intent.EXTRA_TITLE,"DrumStudio-X32-"+System.currentTimeMillis()+".csv");
        try{startActivityForResult(i,78);}catch(android.content.ActivityNotFoundException e){notice("Нет приложения для сохранения файлов",false);}
    }
    private void writeTrace(android.net.Uri uri){
        Trace copy=trace;writing=true;updateControls();
        new Thread(()->{
            
            try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"w")){
                if(out==null)throw new java.io.IOException();
                out.write(copy.csv().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.flush();
            }catch(Exception e){
                ui.post(()->{if(!isDestroyed()){writing=false;updateControls();notice("Ошибка сохранения CSV",false);}});return;
            }
            ui.post(()->{if(!isDestroyed()){writing=false;updateControls();notice("Диагностика сохранена",true);}});
        },"Studio-CSV").start();
    }
    private void buildUI(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        LinearLayout root=col();root.setPadding(dp(16),dp(18),dp(16),dp(24));scroll.addView(root);attachBanner(scroll);
        LinearLayout titleRow=row();
        TextView title=label("DrumStudio",30,FG);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        titleRow.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView ver=label("0.7.1  /  X32",12,ACCENT);titleRow.addView(ver);add(root,titleRow,0);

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

        buildTrace(root);
        LinearLayout notation=card();add(root,notation,12);
        add(notation,heading("Метроном"),0);
        LinearLayout rhythm=row();
        signature=btn("4/4",false,this::chooseMeter);weight(rhythm,signature,0);
        rhythm.addView(tempoButton("−",-1),new LinearLayout.LayoutParams(dp(42),dp(44)));
        bpmView=label(bpm+" BPM",14,FG);bpmView.setGravity(Gravity.CENTER);rhythm.addView(bpmView,new LinearLayout.LayoutParams(dp(78),-2));
        rhythm.addView(tempoButton("+",1),new LinearLayout.LayoutParams(dp(42),dp(44)));
        add(notation,rhythm,8);
        swing=new Swing();notation.addView(swing,new LinearLayout.LayoutParams(-1,dp(60)));
        metroText=label("Два такта отсчёта и клик до остановки",13,GREEN);metroText.setGravity(Gravity.CENTER);add(notation,metroText,4);
        add(notation,heading("Нотная запись"),12);
        score=new ScoreView();notation.addView(score,new LinearLayout.LayoutParams(-1,dp(135)));
        hitCount=label("Удары: 0",13,MUTED);add(notation,hitCount,0);
        LinearLayout recRow=row();record=btn("Начать запись",true,this::toggleRecord);
        weight(recRow,record,0);clearButton=btn("Очистить",false,this::clearHits);weight(recRow,clearButton,8);add(notation,recRow,12);
        buildReader(notation);
        LinearLayout setup=card();add(root,setup,12);add(setup,heading("Микрофоны"),0);
        mappingInfo=label("Автовыбор по названиям и иконкам при подключении",13,GREEN);add(setup,mappingInfo,6);
        remap=btn("Обновить по названиям и иконкам",false,()->new android.app.AlertDialog.Builder(this)
            .setTitle("Заменить ручные назначения?").setMessage("При изменении каналов калибровка сбросится.")
            .setNegativeButton("Отмена",null).setPositiveButton("Обновить",(dialog,k)->retryNames()).show());
        add(setup,remap,8);
        for(int i=0;i<6;i++) buildInstrument(setup,i);

        buildLab(root);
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
                if(binding||pos!=p.getSelectedItemPosition()||collecting())return;
                int newChannel=pos-1;
                if(mapping[i]!=newChannel){
                    manual[i]=true;prefs.edit().putBoolean("manual"+i,true).apply();mapping[i]=newChannel;detectors[i].reset();resetLab();
                    prefs.edit().putInt("channel"+i,newChannel).apply();
                    if(newChannel>=0){
                        for(int other=0;other<6;other++)if(other!=i&&mapping[other]==newChannel){
                            notice("Один канал назначен на два инструмента",false);break;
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
    private View heldTempo;
    private int tempoDelta, repeats;
    private final Runnable repeatTempo=new Runnable(){
        @Override public void run(){
            if(heldTempo==null||!heldTempo.isPressed()||!heldTempo.hasWindowFocus()
                    ||!heldTempo.isShown()||recording){
                stopTempoRepeat();
                return;
            }
            int before=bpm;
            changeBpm(tempoDelta);
            if(bpm==before){stopTempoRepeat();return;}
            ui.postDelayed(this,++repeats<8?100:45);
        }
    };
    private void stopTempoRepeat(){
        ui.removeCallbacks(repeatTempo);
        heldTempo=null;
    }
    private Button tempoButton(String label,int delta){
        Button b=btn(label,false,()->changeBpm(delta));
        b.setOnLongClickListener(v->{
            stopTempoRepeat();
            if(!recording){
                heldTempo=v;
                tempoDelta=delta;
                repeats=0;
                repeatTempo.run();
            }
            return true; // Android suppresses the extra click on release.
        });
        b.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            if(heldTempo==v&&(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL
                    ||action==MotionEvent.ACTION_POINTER_UP
                    ||event.getX()<0||event.getX()>=v.getWidth()
                    ||event.getY()<0||event.getY()>=v.getHeight()))stopTempoRepeat();
            return false; // Preserve native button clicks and scrolling.
        });
        return b;
    }
    @Override protected void onPause(){stopTempoRepeat();super.onPause();}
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
        if(!validIp(addr)){notice("Введи IPv4-адрес пульта",false);ip.requestFocus();return;}
        stopSource();prefs.edit().putString("ip",addr).apply();running=true;demo=false;
        int token=++generation;status.setText("Ожидание данных X32…");status.setTextColor(MUTED);
        client=new X32Client(addr,new X32Client.Listener(){
            public void onFrame(Osc.Message msg,long t){ui.post(()->{
                if(generation!=token||!running)return;
                if(collecting()){
                    trace.append(msg,t);
                    if(!trace.active)finishTrace();
                    else if((trace.meters+trace.spectra)%8==0)traceInfo.setText(trace.summary());
                }
                if(msg.levels!=null)feed(msg.levels,t);
            });}
            public void onIcon(int ch,int icon){ui.post(()->{
                if(generation==token&&running){
                    icons[ch-1]=icon;
                    ui.removeCallbacks(nameRefresh);ui.postDelayed(nameRefresh,350);
                }
            });}
            public void onName(int ch,String name){ui.post(()->{
                if(generation==token&&running){names[ch-1]=name;channelLabels[ch-1].setText(channelTitle(ch-1));ui.removeCallbacks(nameRefresh);ui.postDelayed(nameRefresh,350);}
            });}
            public void onStatus(String s){ui.post(()->{
                if(generation==token&&running){status.setText(s);status.setTextColor(s.equals("X32 подключён")?GREEN:MUTED);}
            });}
        });
        updateControls();client.start();
    }
    private final Runnable nameRefresh=this::autoAssign;
    private void toggleDemo(){
        if(demo){stopSource();return;}
        stopSource();running=true;demo=true;demoTick=0;
        demoUnmapped=true;for(int ch:mapping)if(ch>=0)demoUnmapped=false;
        status.setText(demoUnmapped?"Демо · CH 01–06 (временное назначение)":"Демо · симуляция сигналов");
        status.setTextColor(ACCENT);updateControls();ui.post(demoLoop);
    }
    private void stopSource(){
        if(collecting())finishTrace();
        endSession();generation++;running=false;demo=false;recording=false;demoUnmapped=false;
        if(client!=null){client.close();client=null;}
        ui.removeCallbacks(demoLoop);ui.removeCallbacks(nameRefresh);
        Arrays.fill(db,-90);Arrays.fill(names,null);Arrays.fill(icons,0);lastPacket=0;packetCount=0;packetInterval=0;
        for(HitDetector d:detectors)d.reset();
        if(status!=null){status.setText("Не подключён");status.setTextColor(MUTED);refreshNames();updateControls();drawLive();}
    }
    private void updateControls(){
        connect.setText(running&&!demo?"Отключить":"Подключить");demoBtn.setText(demo?"Стоп демо":"Демо");
        boolean learning=lab.target>=0;
        boolean tracing=collecting();
        traceStart.setText(tracing?"Остановить диагностику":"Начать диагностику");
        traceStart.setEnabled(!writing&&!learning&&!recording&&client!=null);
        traceSave.setEnabled(!writing&&!tracing&&trace!=null&&trace.meters>0);
        remap.setEnabled(!learning&&!tracing&&!recording&&client!=null);
        demoBtn.setEnabled(!tracing);
        signature.setText(numerator+"/"+denominator);
        signature.setEnabled(!recording);clearButton.setEnabled(!recording);record.setEnabled(!learning&&!tracing);
        protection.setEnabled(!learning&&!recording);
        labText.setText(learning?INSTRUMENTS[lab.target]+"  ·  "+lab.count+"/8":"");
        labText.setVisibility(learning?View.VISIBLE:View.GONE);
        for(int k=0;k<6;k++){
            Button b=learnButtons[k];
            b.setEnabled(!tracing&&!recording&&(!learning||lab.target==k));
            b.setText(INSTRUMENTS[k]+"   ·   "+(lab.target==k?"Отмена  "+lab.count+"/8":mapping[k]<0?"Нет канала":lab.ready(k)?"8/8   ↻":"Начать  0/8"));
            sliders[k].setEnabled(!learning);
        }
        record.setText(recording?(now()<recordStart?"Отменить":"Остановить"):"Начать запись");ip.setEnabled(!running||demo);
        for(Spinner s:channelSpinners)if(s!=null)s.setEnabled(!recording&&!learning&&!tracing);
    }
    private void toggleRecord(){
        if(recording){flush();endSession();updateControls();return;}
        if(!fresh()){notice("Сначала подключи пульт или включи демо",false);return;}
        boolean has=demo&&demoUnmapped;for(int ch:mapping)has|=ch>=0;
        if(!has){notice("Назначь хотя бы один инструмент",false);return;}
        if(!validMapping())return;
        try{tone=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,65);}
        catch(RuntimeException e){notice("Звук метронома недоступен",false);return;}
        stopTempoRepeat();
        discard();clearHits();meter=new Meter(numerator,denominator,bpm,now()+150);takeMeter=meter;
        recordStart=meter.record;recording=true;lastBeat=-1;swing.invalidate();ui.post(tick);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        updateControls();
    }
    private void clearHits(){hits.clear();dirty=true;rowIndex=-1;Arrays.fill(counts,0);Arrays.fill(flashes,0);
        takeMeter=null;drawLive();}
    private void feed(float[] levels,long timestamp){
        if(lastPacket>0&&timestamp-lastPacket>600){for(HitDetector d:detectors)d.reset();packetInterval=0;}
        else if(lastPacket>0&&timestamp>lastPacket){double diff=timestamp-lastPacket;packetInterval=packetInterval==0?diff:0.9*packetInterval+0.1*diff;}
        lastPacket=timestamp;packetCount++;
        for(int ch=0;ch<32;ch++)db[ch]=Osc.db(levels[ch]);
        if(pending!=0&&timestamp-windowStart>=65)flush();
        int mask=0;
        for(int i=0;i<6;i++){
            int ch=effectiveChannel(i);
            if(ch>=0&&detectors[i].accept(db[ch],threshold[i],timestamp)){
                mask|=1<<i;times[i]=timestamp;
            }
        }
        if((mask&pending)!=0)flush();
        if(mask!=0&&pending==0){
            windowStart=timestamp;Arrays.fill(peaks,-90);ui.postDelayed(finishWindow,65);
        }
        pending|=mask;
        if(pending!=0)for(int i=0;i<6;i++){
            int ch=effectiveChannel(i);if(ch>=0)peaks[i]=Math.max(peaks[i],db[ch]);
        }
        drawLive();
    }
    private int effectiveChannel(int i){return demo&&demoUnmapped&&mapping[i]<0?i:mapping[i];}
    private void drawLive(){
        if(rate==null)return;
        boolean stale=lastPacket>0&&System.nanoTime()/1_000_000L-lastPacket>1000;
        rate.setText("Пакеты: "+packetCount+"  ·  частота: "+(!stale&&packetInterval>0?String.format(Locale.US,"%.1f Гц",1000.0/packetInterval):"—"));
        if(recording&&hits.size()>=20000){flush();endSession();updateControls();notice("Предел 20 000 ударов. Сохрани PDF.",false);}
        if(stale&&(recording||lab.target>=0)){endSession();updateControls();}
        for(int i=0;i<6;i++){
            int ch=effectiveChannel(i);
            instrumentBars[i].set(ch<0||stale?-90:db[ch],threshold[i],SystemClock.elapsedRealtime()<flashes[i]);
            countViews[i].setText(String.valueOf(counts[i]));
        }
        if(inputList.getVisibility()==View.VISIBLE)for(int ch=0;ch<32;ch++)channelBars[ch].set(stale?-90:db[ch],Float.NaN,false);
        int sum=0;for(int n:counts)sum+=n;hitCount.setText("Удары: "+sum+(recording&&now()>=recordStart?"  ·  запись идёт":""));if(dirty||export.isEnabled()!=(!recording&&!hits.isEmpty()&&pdfRows==null))refreshScore();
    }
    @Override protected void onStop(){super.onStop();stopSource();}
    @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);if(client!=null)client.close();super.onDestroy();}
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
    private final ArrayList<Notation.Hit> hits=new ArrayList<>();
    private java.util.List<Notation.Row> rows;
    private Button back,forward,export;
    private TextView page;
    private int rowIndex=-1;
    private boolean dirty=true;
    private Meter displayMeter(){return takeMeter!=null?takeMeter:new Meter(numerator,denominator,bpm,0);}
    private void navigate(int direction){
        rowIndex=Math.max(0,Math.min(rows.size()-1,current()+direction));
        if(rowIndex==rows.size()-1)rowIndex=-1;
        refreshScore();
    }
    private int current(){return rowIndex<0?rows.size()-1:Math.min(rowIndex,rows.size()-1);}
    private void refreshScore(){
        if(dirty||rows==null){
            rows=Notation.automatic(hits,displayMeter(),12);dirty=false;
        }
        int i=current();
        page.setText((i+1)+" / "+rows.size());
        back.setEnabled(i>0);forward.setEnabled(i+1<rows.size());
        export.setEnabled(!recording&&!hits.isEmpty()&&pdfRows==null);
        score.invalidate();
    }
    private void buildReader(LinearLayout parent){
        export=btn("Сохранить PDF",false,this::savePdf);add(parent,export,10);
        LinearLayout nav=row();back=btn("‹",false,()->navigate(-1));forward=btn("›",false,()->navigate(1));
        page=label("",15,FG);page.setGravity(Gravity.CENTER);
        weight(nav,back,0);weight(nav,page,0);weight(nav,forward,0);add(parent,nav,8);
        refreshScore();
    }
    private class ScoreView extends View{
        ScoreView(){
            super(MainActivity.this);setBackgroundColor(Color.WHITE);
            if(android.os.Build.VERSION.SDK_INT>=29)setForceDarkAllowed(false);
        }
        @Override protected void onDraw(Canvas c){
            if(rows==null||getWidth()==0)return;
            c.drawColor(Color.WHITE);
            float scale=Math.min(getWidth()/316f,getHeight()/124f);
            c.save();c.translate(8*scale,getHeight()/2f+scale*5);c.scale(scale,scale);
            new Staff(c).draw(rows.get(current()),displayMeter(),getWidth()/scale-16);
            c.restore();
        }
    }
    private java.util.List<Notation.Row> pdfRows;
    private Meter pdfMeter;
    private void savePdf(){
        if(recording||hits.isEmpty()||pdfRows!=null)return;
        pdfRows=rows;pdfMeter=displayMeter();refreshScore();
        android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        intent.setType("application/pdf");
        intent.putExtra(android.content.Intent.EXTRA_TITLE,"DrumStudio-"+System.currentTimeMillis()+".pdf");
        try{startActivityForResult(intent,77);}
        catch(android.content.ActivityNotFoundException e){pdfRows=null;refreshScore();notice("Нет приложения для сохранения файлов",false);}
    }
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(request==78){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null&&trace!=null)writeTrace(data.getData());
            return;
        }
        if(request!=77||pdfRows==null)return;
        if(result!=RESULT_OK||data==null||data.getData()==null){pdfRows=null;refreshScore();return;}
        android.net.Uri uri=data.getData();
        java.util.List<Notation.Row> copy=pdfRows;Meter m=pdfMeter;
        new Thread(()->{
            String message="PDF сохранён";
            android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();try(
                java.io.OutputStream out=getContentResolver().openOutputStream(uri,"w")){
                if(out==null)throw new java.io.IOException();
                for(int first=0;first<copy.size();first+=6){
                    int number=first/6+1;
                    android.graphics.pdf.PdfDocument.Page pg=doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,number).create());
                    try{
                        Canvas c=pg.getCanvas();c.drawColor(Color.WHITE);
                        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(15);
                        c.drawText("DrumStudio    "+m.top+"/"+m.bottom+"    "+m.bpm+" BPM",32,34,p);
                        c.drawText(number+" / "+((copy.size()+5)/6),500,34,p);
                        Staff staff=new Staff(c);
                        for(int j=0;j<6&&first+j<copy.size();j++){
                            c.save();c.translate(32,112+j*127);staff.draw(copy.get(first+j),m,531);c.restore();
                        }
                    }finally{doc.finishPage(pg);}
                }
                doc.writeTo(out);
            }catch(Exception e){message="Не удалось записать PDF. Выбери другую папку.";}finally{doc.close();}
            String resultText=message;
            ui.post(()->{pdfRows=null;if(!isDestroyed()){refreshScore();notice(resultText,resultText.equals("PDF сохранён"));}});
        },"Studio-PDF").start();
    }
}
