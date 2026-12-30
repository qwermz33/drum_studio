package com.qwermz33.drumstudio;

import java.util.*;

final class ChannelMap {
    static int match(String name){
        if(name==null)return -1;
        switch(name.toLowerCase(Locale.ROOT).replaceAll("[^a-zа-яё0-9]","")){
            case "kick":case "bd":case "bassdrum":case "бочка":return 0;
            case "snare":case "sn":case "sd":case "maliy":case "maly":case "malyy":case "малый":case "малыйбарабан":return 1;
            case "hh":case "hihet":case "hihat":case "hat":case "хэт":case "хет":case "хайхэт":case "хайхет":return 2;
            case "tomsmall":case "smalltom":case "hightom":case "tom1":case "томмалый":case "малыйтом":return 3;
            case "tommiddle":case "middletom":case "midtom":case "tommid":case "tom2":case "томсредний":case "среднийтом":return 4;
            case "tombig":case "bigtom":case "floortom":case "tomfloor":case "lowtom":case "tom3":case "томбольшой":case "большойтом":return 5;
            default:return -1;
        }
    }
    static int[] propose(String[] names,int[] current,boolean[] manual){
        int[] found=new int[6],result=current.clone();
        Arrays.fill(found,-1);
        for(int ch=0;ch<names.length;ch++){
            int i=match(names[ch]);
            if(i>=0)found[i]=found[i]==-1?ch:-2;
        }
        for(int i=0;i<6;i++)if(!manual[i])result[i]=found[i]>=0?found[i]:-1;
        for(int i=0;i<6;i++)if(!manual[i]&&result[i]>=0)
            for(int j=0;j<6;j++)if(manual[j]&&result[i]==result[j])result[i]=-1;
        return result;
    }
}
