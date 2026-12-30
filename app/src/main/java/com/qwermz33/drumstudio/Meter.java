package com.qwermz33.drumstudio;

final class Meter {
    final int top,bottom,bpm;
    final double beatMs;
    final long start,record;
    Meter(int top,int bottom,int bpm,long start){
        this.top=top;this.bottom=bottom;this.bpm=bpm;this.start=start;
        beatMs=240000.0/bpm/bottom;
        record=start+Math.round(2*top*beatMs);
    }
    int index(long ms){return (int)Math.floor((ms-start+.5)/beatMs);}
    boolean audible(int i){return i>=0&&i<2*top;}
    int grid(){return Math.max(16,bottom);}
    int steps(){return top*grid()/bottom;}
    int step(long ms){return (int)Math.round((ms-record)*bpm*grid()/240000.0);}
}
