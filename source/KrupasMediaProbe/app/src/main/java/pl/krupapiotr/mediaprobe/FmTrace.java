package pl.krupapiotr.mediaprobe;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;
import java.util.LinkedHashMap;

/** Local opt-in, bounded trace; records FM controls and short tuner frames only. */
final class FmTrace {
    private static final String PREF="krupas_fm_trace";
    private static final int LIMIT=220, MAX_CHARS=45000;
    private static final LinkedHashMap<String,String> last=new LinkedHashMap<>();
    private static boolean enabled;
    private static long start;
    private static SharedPreferences p(Context c){return c.getSharedPreferences(PREF,0);}
    static synchronized boolean active(Context c){return enabled;}
    static synchronized void begin(Context c){
        enabled=true;start=android.os.SystemClock.elapsedRealtime();last.clear();
        p(c).edit().putString("history","").putString("mcu","OCZEKIWANIE")
            .putInt("count",0).putInt("rx",0).apply();
        add(c,"START","FM TRACE",false);
    }
    static synchronized void end(Context c){
        if(enabled)add(c,"STOP","FM TRACE",false);
        enabled=false;
    }
    static synchronized void mark(Context c,String label){
        if(enabled){last.clear();add(c,"MARK",label,false);}
    }
    static synchronized void mcuStatus(Context c,String status){
        p(c).edit().putString("mcu",status).apply();
        if(enabled)add(c,"MCU API",status,true);
    }
    static synchronized void recordMcu(Context c, byte[] data){
        if(!enabled || data==null || data.length==0)return;
        int code=data[0]&255;
        if(!tunerStatus(code,data.length))return;
        int n=p(c).getInt("rx",0);
        p(c).edit().putInt("rx",n+1).apply();
        StringBuilder b=new StringBuilder();
        for(byte v:data){if(b.length()>0)b.append(' ');b.append(String.format(Locale.ROOT,"%02X",v&255));}
        add(c,"MCU "+String.format(Locale.ROOT,"%02X",code),b.toString(),true);
    }
    // Only short tuner-status packets. Exclude PS/RadioText and unrelated MCU traffic.
    static boolean tunerStatus(int code,int length){return code>=0xB0 && code<=0xB5 && length>=1 && length<=32;}
    static synchronized void recordUi(Context c,String sample){if(enabled)add(c,"UI",sample,true);}
    static synchronized void recordQf(Context c,String value){if(enabled)add(c,"QF RADIO",value,true);}
    private static void add(Context c,String channel,String value,boolean dedup){
        if(dedup && value.equals(last.get(channel)))return;
        last.put(channel,value);
        SharedPreferences s=p(c);
        String clean=value.replace('\n',' ').replace('\r',' ');
        if(clean.length()>1800)clean=clean.substring(0,1800);
        String line=(android.os.SystemClock.elapsedRealtime()-start)+"ms "+channel+" "+clean+"\n";
        String h=s.getString("history","")+line;
        String[] rows=h.split("\n");
        if(rows.length>LIMIT){
            StringBuilder tail=new StringBuilder();
            for(int i=rows.length-LIMIT;i<rows.length;i++)tail.append(rows[i]).append('\n');
            h=tail.toString();
        }
        if(h.length()>MAX_CHARS){int ix=h.indexOf('\n',h.length()-MAX_CHARS);h=ix>=0?h.substring(ix+1):h.substring(h.length()-MAX_CHARS);}
        s.edit().putString("history",h).putInt("count",s.getInt("count",0)+1).apply();
    }
    static synchronized String summary(Context c){
        SharedPreferences s=p(c);
        return (enabled?"AKTYWNY":"STOP")+" / MCU="+s.getString("mcu","NIE URUCHOMIONO")
            +" / RAMKI="+s.getInt("rx",0)+" / ZMIANY="+s.getInt("count",0);
    }
    static synchronized String history(Context c){return p(c).getString("history","—");}
    private static String label(CharSequence t){
        if(t==null)return "";
        String s=t.toString().trim().toUpperCase(Locale.ROOT);
        return s.matches("ST|STEREO|MONO|TA|TP|AF|LOC|DX|PTY")?s:"";
    }
    private static String state(AccessibilityNodeInfo n){
        return " chk="+n.isCheckable()+"/"+n.isChecked()+" sel="+n.isSelected()+" enabled="+n.isEnabled()+" click="+n.isClickable();
    }
    static String node(AccessibilityNodeInfo n){
        String label=label(n.getText());if(label.isEmpty())label=label(n.getContentDescription());
        if(label.isEmpty())return "";
        String id=n.getViewIdResourceName();
        String s=label+" id="+(id==null?"-":id)+state(n);
        AccessibilityNodeInfo parent=n.getParent();
        if(parent!=null){try{s+=" parent:"+state(parent);}finally{parent.recycle();}}
        return s;
    }
}
