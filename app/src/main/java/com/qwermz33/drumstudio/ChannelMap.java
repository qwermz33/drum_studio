package com.qwermz33.drumstudio;

import java.util.*;

final class ChannelMap {
    static int match(String name){
        if(name==null)return -1;
        switch(name.toLowerCase(Locale.ROOT).replaceAll("[^a-zа-яё0-9]","")){
            case "kick":case "kickdrum":case "kickin":case "kickout":case "bd":case "bassdrum":case "бочка":return 0;
            case "snare":case "snaretop":case "snarebottom":case "sn":case "sd":case "maliy":case "maly":case "malyy":case "малый":case "малыйбарабан":return 1;
            case "hh":case "hihet":case "hihat":case "hat":case "хэт":case "хет":case "хайхэт":case "хайхет":return 2;
            case "tomsmall":case "smalltom":case "hightom":case "tom1":case "томмалый":case "малыйтом":return 3;
            case "tommiddle":case "middletom":case "midtom":case "tommid":case "tom2":case "томсредний":case "среднийтом":return 4;
            case "tombig":case "bigtom":case "floortom":case "tomfloor":case "lowtom":case "tom3":case "томбольшой":case "большойтом":return 5;
            default:return -1;
        }
    }
    static int[] propose(String[] names,int[] current,boolean[] manual){
        return propose(names,new int[names.length],current,manual);
    }
    static int fromIcon(int icon){
        switch(icon){
            case 2:case 3:return 0;
            case 4:case 5:return 1;
            case 6:return 3;
            case 7:return 4;
            case 8:return 5;
            case 9:return 2;
            default:return -1;
        }
    }
    static int[] propose(String[] names,int[] icons,int[] current,boolean[] manual){
        int[] found=new int[6],result=current.clone();
        Arrays.fill(found,-1);
        for(int ch=0;ch<names.length;ch++){
            int i=match(names[ch]);
            if(i>=0)found[i]=found[i]==-1?ch:-2;
        }
        // Unambiguous names take precedence. Never guess between duplicate mics.
        int[] fallback=new int[6];
        Arrays.fill(fallback,-1);
        for(int ch=0;ch<names.length;ch++){
            if(match(names[ch])>=0)continue;
            int i=fromIcon(icons[ch]);
            if(i>=0)fallback[i]=fallback[i]==-1?ch:-2;
        }
        for(int i=0;i<6;i++)if(found[i]==-1)found[i]=fallback[i];
        for(int i=0;i<6;i++)if(!manual[i])result[i]=found[i]>=0?found[i]:-1;
        for(int i=0;i<6;i++)if(!manual[i]&&result[i]>=0)
            for(int j=0;j<6;j++)if(manual[j]&&result[i]==result[j])result[i]=-1;
        return result;
    }
}
