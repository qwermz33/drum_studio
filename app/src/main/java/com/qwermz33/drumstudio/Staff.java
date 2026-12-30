package com.qwermz33.drumstudio;

import android.graphics.*;
import java.util.List;
import static com.qwermz33.drumstudio.Notation.*;

final class Staff {
    private static final float[] POS={35,15,-5,5,10,25};
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Canvas c;
    Staff(Canvas canvas){c=canvas;}
    private void line(float x,float y,float a,float b,float w){
        p.setStrokeWidth(w);c.drawLine(x,y,a,b,p);
    }
    private void label(String s,float x,float y,int size){
        p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);c.drawText(s,x,y,p);
    }
    private void rest(Note n,float x){
        if(n.base>=48){float y=n.base==96?10:16;c.drawRect(x-5,y,x+5,y+4,p);return;}
        if(n.base==24){
            line(x-2,6,x+3,14,2);line(x+3,14,x-2,21,3);line(x-2,21,x+3,27,2);
            line(x+3,27,x-3,26,2);line(x-3,26,x,33,2);return;
        }
        int levels=n.beams();
        line(x+4,14-(levels-1)*5,x-2,32,1.6f);
        for(int f=0;f<levels;f++){
            float y=14-f*5;c.drawCircle(x-3,y,2.1f,p);line(x-3,y+1,x+4,y,1.5f);
        }
    }
    private float heads(Note n,float x){
        float low=-10;
        for(int i=0;i<6;i++)if((n.mask&(1<<i))!=0){
            float y=POS[i];low=Math.max(low,y);
            float a=x;
            if(i==4&&(n.mask&8)!=0)a+=8;
            if(i==1&&(n.mask&16)!=0&&(n.mask&8)==0)a+=8;
            if(i==2){line(a-4,y-4,a+4,y+4,1.9f);line(a+4,y-4,a-4,y+4,1.9f);
                if(n.base>=48)c.drawCircle(a,y-9,1.7f,p);
            }else{
                c.save();c.rotate(-19,a,y);
                c.drawOval(a-4.7f,y-3.5f,a+4.7f,y+3.5f,p);
                if(n.base>=48){p.setColor(Color.WHITE);c.drawOval(a-2.9f,y-1.6f,a+2.9f,y+1.6f,p);p.setColor(Color.BLACK);}
                c.restore();
            }
        }
        return low;
    }
    // Logical staff occupies y=0..40, with 60 units above for beams and tuplets.
    void draw(Row row,Meter m,float w){
        p.setColor(0xff79818b);
        for(int i=0;i<5;i++)line(0,i*10,w,i*10,.9f);
        p.setColor(Color.BLACK);line(4,0,4,40,2.7f);line(10,0,10,40,2.7f);
        label(""+m.top,24,16,15);label(""+m.bottom,24,35,15);
        label(""+row.bar+(row.notes.get(0).tick>0?"…":""),16,-28,12);
        if(row.last)line(w,0,w,40,1.6f);
        List<Note> ns=row.notes;float dx=(w-42)/ns.size();
        for(int i=0;i<ns.size();){
            Note a=ns.get(i);float x=38+dx*(i+.5f);
            if(a.tuplet>0&&a.tick%24==0){
                float right=x+dx*(a.tuplet-1),mid=(x+right)/2;
                line(x,-43,mid-7,-43,1);line(mid+7,-43,right,-43,1);
                line(x,-43,x,-39,1);line(right,-43,right,-39,1);label(""+a.tuplet,mid,-39,13);
            }
            if(a.mask==0){rest(a,x);i++;continue;}
            int end=beamEnd(ns,i);float roof=40;
            for(int j=i;j<end;j++)for(int k=0;k<6;k++)
                if((ns.get(j).mask&(1<<k))!=0)roof=Math.min(roof,POS[k]-28);
            for(int j=i;j<end;j++){
                Note n=ns.get(j);float xx=x+(j-i)*dx,stem=xx+4;
                float low=heads(n,xx);
                if(n.base<96)line(stem,low,stem,roof,1.45f);
                for(int f=0;f<n.beams();f++){
                    float y=roof+f*5.7f;
                    if(end==i+1){
                        Path flag=new Path();flag.moveTo(stem,y);flag.cubicTo(stem+2,y+5,stem+9,y+5,stem+6,y+12);
                        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);c.drawPath(flag,p);p.setStyle(Paint.Style.FILL);
                    }else if(j+1<end&&ns.get(j+1).beams()>f)line(stem,y+1,stem+dx,y+1,3.4f);
                    else if(j==i||ns.get(j-1).beams()<=f)line(stem,y+1,stem+(j==i?1:-1)*dx*.4f,y+1,3.4f);
                }
            }
            i=end;
        }
    }
}
