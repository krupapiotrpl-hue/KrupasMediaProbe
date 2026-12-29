package pl.krupapiotr.mediaprobe;

import java.util.List;
import java.util.Locale;
import java.util.HashMap;

/** Main thread only. Keep durations in RAM, never labels or contact data. */
final class QfCallSignal {
    static final QfCallSignal INSTANCE = new QfCallSignal();
    private static final class Tick {
        long at;
        int steps;
        Tick(long t,int s){at=t;steps=s;}
    }
    private final HashMap<String,Tick> ticks=new HashMap<>();
    private long timer=-1, chip=-1, seed=-1, hint=-1;
    private String source="";
    void clear(){
        timer=chip=seed=hint=-1;
        ticks.clear();
        source="";
    }
    private static boolean fresh(long now,long at,long limit){
        return at>=0 && now>=at && now-at<limit;
    }
    void observe(long now,String pkg,List<String> labels,boolean active,boolean ended){
        boolean qf="com.qf.bluetooth".equals(pkg);
        if(!qf && !"com.android.systemui".equals(pkg))return;
        if(ended){clear();return;}
        if(active)seed=now;
        if(qf)hint=now;
        if(ticks.size()>128)ticks.clear();
        for(String label:labels){
            String s=label.trim().toLowerCase(Locale.ROOT);
            if(s.matches("(.+:id/)?(ongoing_call_chip|ongoing_call|incall_float|float_call|call_float|bt_call_float|return_to_call|in_call_chip|powrót do rozmowy|wróć do rozmowy|return to call|ongoing call|trwa rozmowa)")){
                chip=now;
            }
            if(!s.matches("[0-9]{1,3}:[0-5][0-9](:[0-5][0-9])?"))continue;
            String[] parts=s.split(":");
            if(!qf && parts.length==3 && !fresh(now,chip,4000))continue;
            int seconds=0;
            for(String part:parts)seconds=seconds*60+Integer.parseInt(part);
            String key=pkg+"/"+parts.length+"/";
            if(ticks.containsKey(key+seconds) && fresh(now,ticks.get(key+seconds).at,6500))continue;
            int steps=0;
            for(int i=1;i<=6;i++){
                Tick prev=ticks.get(key+(seconds-i));
                if(prev!=null && now-prev.at>=450 && Math.abs(now-prev.at-i*1000L)<=950)
                    steps=Math.max(steps,prev.steps+1);
            }
            ticks.put(key+seconds,new Tick(now,steps));
            if(steps>=2 && (qf || fresh(now,seed,12000) || fresh(now,chip,4000))){
                timer=now;
                source=pkg;
                seed=now;
            }
        }
    }
    String evidence(long now,boolean gpt){
        if(gpt)return "";
        if(fresh(now,timer,4200))return "LICZNIK "+source;
        if(fresh(now,chip,3500))return "IKONA ROZMOWY";
        return "";
    }
    boolean hold(long now,boolean displayed,boolean gpt){
        return displayed && !gpt && fresh(now,seed,45000) && fresh(now,hint,6500) && hint>=seed;
    }
    String status(long now){
        return "licznik="+fresh(now,timer,4200)+" / ikona="+fresh(now,chip,3500)
            +" / oknoQF="+fresh(now,hint,6500)+" / potwierdzenie="+fresh(now,seed,45000);
    }
}
