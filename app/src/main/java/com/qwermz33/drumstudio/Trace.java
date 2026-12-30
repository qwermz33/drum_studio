package com.qwermz33.drumstudio;

import java.util.*;

// Variable-length CSV records. No channel names, IP, PCM, or absolute timestamps.
final class Trace {
    private final StringBuilder data=new StringBuilder();
    private final long start;
    private long firstMeter,lastMeter,firstRta,lastRta;
    int meters,spectra;
    boolean active=true;
    String tag="quiet";
    Trace(long now,int[] channels){
        start=now;
        data.append("ms,kind,exercise,values...\n0,channels_kick_snare_hat_small_mid_big,setup");
        for(int ch:channels)data.append(',').append(ch+1);
        data.append('\n');
    }
    private double rate(int n,long a,long b){return b>a?(n-1)*1000.0/(b-a):0;}
    String summary(){
        return String.format(Locale.US,"X32  %.1f Гц  ·  RTA  %.1f Гц  ·  %d / %d",
            rate(meters,firstMeter,lastMeter),rate(spectra,firstRta,lastRta),meters,spectra);
    }
    void append(Osc.Message msg,long t){
        if(!active||t<start)return;
        if(t-start>=300000||data.length()>12000000){active=false;return;}
        String kind;
        if(msg.values!=null){
            kind="levels_gate_dyn";
            if(meters++==0)firstMeter=t;
            lastMeter=t;
        }else if(msg.spectrum!=null){
            kind="rta_db";
            if(spectra++==0)firstRta=t;
            lastRta=t;
        }else if(Osc.SOURCE.equals(msg.address))kind="rta_source";
        else return;
        data.append(t-start).append(',').append(kind).append(',').append(tag);
        if(msg.values!=null)for(float f:msg.values)data.append(',').append(f);
        else if(msg.spectrum!=null)for(float f:msg.spectrum)data.append(',').append(f);
        else data.append(',').append(msg.value);
        data.append('\n');
    }
    String csv(){return data.toString();}
}
