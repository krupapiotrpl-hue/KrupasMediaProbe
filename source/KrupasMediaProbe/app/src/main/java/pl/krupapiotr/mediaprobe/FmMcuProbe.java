package pl.krupapiotr.mediaprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.lang.reflect.Proxy;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;
import java.util.TreeMap;

/** Receive-only optional QF MCU callback. No tuner commands or vendor permission transactions. */
final class FmMcuProbe {
    private final Context c;
    private final Handler h=new Handler(Looper.getMainLooper());
    private Object mcu,listener;
    private Class<?> listenerClass;
    private boolean registered;
    private volatile boolean listening;
    private boolean callbackRegistered;
    private long lastInventory = -60000L;
    private final FmMcuState state=new FmMcuState();
    FmMcuState state(){return state;}
    FmMcuProbe(Context ctx){c=ctx.getApplicationContext();}
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context ctx,Intent i){
            if(!listening || i==null)return;
            TreeMap<String,String> data=new TreeMap<>();
            try{
                android.os.Bundle b=i.getExtras();
                if(b!=null)for(String key:b.keySet()){
                    String k=key.toLowerCase(Locale.ROOT);
                    if(!k.matches(".*(freq|stereo|mono|traffic|rds|pty|signal|radio|local|(^|_)af($|_)|(^|_)ta($|_)|(^|_)tp($|_)).*"))continue;
                    Object v=b.get(key);
                    if(v instanceof Number || v instanceof Boolean)data.put(key,String.valueOf(v));
                    else if(v instanceof CharSequence) data.put(key, String.valueOf(v).substring(0,Math.min(120,String.valueOf(v).length())));
                    else data.put(key,"["+ (v==null?"null":v.getClass().getSimpleName()) +"]");
                }
            }catch(RuntimeException ignored){}
            c.getSharedPreferences("krupas_diag",0).edit()
                .putString("qf_fm_event",i.getAction()+" "+data)
                .putLong("qf_fm_event_at",System.currentTimeMillis()).apply();
            FmTrace.recordQf(c,i.getAction()+" "+data);
        }
    };
    void start(){
        listening=true;
        if(!registered)try{
            IntentFilter f=new IntentFilter("com.qf.radio.update_action");
            if(Build.VERSION.SDK_INT>=33)c.registerReceiver(receiver,f,Context.RECEIVER_EXPORTED);
            else c.registerReceiver(receiver,f);
            registered=true;
        }catch(RuntimeException e){FmTrace.recordQf(c,"NIEDOSTEPNY "+e.getClass().getSimpleName());}
        // Inventory only: do not invoke undocumented tuner methods or write MCU commands.
        long now=android.os.SystemClock.elapsedRealtime();
        if(now-lastInventory>=10000L){
            lastInventory=now;
            try {
                Object service=c.getSystemService("mcu_service");
                java.util.TreeSet<String> methods=new java.util.TreeSet<>();
                if(service!=null) for(Method method:service.getClass().getMethods()){
                    String name=method.getName().toLowerCase(Locale.ROOT);
                    if(name.matches(".*(radio|tuner|rds|station|freq|mcuinfo).*"))
                        methods.add(method.getName()+"("+method.getParameterTypes().length+"):"+method.getReturnType().getSimpleName());
                }
                c.getSharedPreferences("krupas_diag",0).edit().putString("qf_fm_api",
                        service==null?"BRAK MCU SERVICE":methods.isEmpty()?"BRAK DOPASOWANYCH METOD":methods.toString()).apply();
            } catch(Exception|LinkageError e){
                c.getSharedPreferences("krupas_diag",0).edit().putString("qf_fm_api",e.getClass().getSimpleName()).apply();
            }
        }
        if(callbackRegistered){FmTrace.mcuStatus(c,"NASLUCH ZAREJESTROWANY");return;}
        try{
            mcu=c.getSystemService("mcu_service");
            if(mcu==null){FmTrace.mcuStatus(c,"BRAK mcu_service");return;}
            listenerClass=Class.forName("android.qf.mcu.McuListener");
            listener=Proxy.newProxyInstance(listenerClass.getClassLoader(),new Class<?>[]{listenerClass},(proxy,method,args)->{
                switch(method.getName()){
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return args!=null && args.length==1 && proxy==args[0];
                    case "toString": return "KMP FmMcuProbe";
                    case "onMcuInfoChanged":
                        if(listening && args!=null && args.length>0 && args[0] instanceof byte[]){
                            byte[] data=(byte[])args[0];
                            if(data.length>0 && (FmTrace.tunerStatus(data[0]&255,data.length) || (FmTrace.active(c) && FmTrace.extraCandidate(data[0]&255,data.length)))){
                                byte[] copy=Arrays.copyOf(data,data.length);
                                h.post(()->{
                                    if(listening){
                                        if(FmTrace.tunerStatus(copy[0]&255,copy.length))state.accept(copy);
                                        FmTrace.recordMcu(c,copy);
                                    }
                                });
                            }
                        }
                        return null;
                    default: return null;
                }
            });
            Method register=mcu.getClass().getMethod("RPC_RequestMcuInfoChangedListener",listenerClass);
            register.invoke(mcu,listener);
            callbackRegistered=true;
            FmTrace.mcuStatus(c,"NASLUCH ZAREJESTROWANY / czekam na ramki");
        }catch(Exception|LinkageError e){
            FmTrace.mcuStatus(c,"NIEDOSTEPNY "+e.getClass().getSimpleName()
                +(e.getCause()==null?"":" / "+e.getCause().getClass().getSimpleName()));
        }
    }
    void stop(){
        listening=false;
        if(registered){try{c.unregisterReceiver(receiver);}catch(RuntimeException ignored){}registered=false;}
        if(callbackRegistered && mcu!=null && listener!=null){
            // The exact removal method varies by QF firmware. If absent, keep
            // the one inert proxy instead of registering duplicates on restart.
            for(String name:new String[]{"RPC_ReleaseMcuInfoChangedListener","RPC_RemoveMcuInfoChangedListener","RPC_UnregisterMcuInfoChangedListener"}){
                try{mcu.getClass().getMethod(name,listenerClass).invoke(mcu,listener);
                    callbackRegistered=false;listener=null;break;
                }catch(Exception|LinkageError ignored){}
            }
        }
    }
}
