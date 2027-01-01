package pl.krupapiotr.mediaprobe;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import android.graphics.Typeface;

public final class MainActivity extends Activity {
    private final Handler h=new Handler(Looper.getMainLooper());
    private TextView status;
    private final Runnable tick=new Runnable(){@Override public void run(){refresh();h.postDelayed(this,1300);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setPadding(24,12,24,12);root.setOrientation(LinearLayout.VERTICAL);
        TextView heading=new TextView(this);heading.setText("KRUPAS MEDIA PRO " + getAppVersion() + " • K706");
        heading.setTextSize(24);heading.setTypeface(Typeface.DEFAULT_BOLD);root.addView(heading);
        HorizontalScrollView buttonsScroll=new HorizontalScrollView(this);
        buttonsScroll.setHorizontalScrollBarEnabled(true);
        buttonsScroll.setFillViewport(true);
        LinearLayout buttons=new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttonsScroll.addView(buttons);
        root.addView(buttonsScroll,new LinearLayout.LayoutParams(-1,-2));
        addButton(buttons,"Bluetooth",()->requestBle());
        addButton(buttons,"BLE w tle",()->requestBleBackground());
        addButton(buttons,"Powiadomienia",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        addButton(buttons,"Dostępność",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        addButton(buttons,"Telefon",()->requestPhone());
        addButton(buttons,"Start BLE",()->startBridge(null));
        addButton(buttons,"Przywróć MEDIA",()->offerMediaRecovery());
        addButton(buttons,"Test FM",()->startBridge(MediaBridgeService.ACTION_TEST_FM));
        addButton(buttons,"Test MP3",()->startBridge(MediaBridgeService.ACTION_TEST_MP3));
        addButton(buttons,"Test MEDIA",()->new android.app.AlertDialog.Builder(this)
                .setTitle("Test MEDIA").setMessage("Tylko na postoju. Wysyła polecenie testowe do ESP32.")
                .setPositiveButton("Uruchom",(d,w)->startBridge(MediaBridgeService.ACTION_TEST_MEDIA))
                .setNegativeButton("Anuluj",null).show());
        addButton(buttons,"Test telefonu",()->startBridge(MediaBridgeService.ACTION_TEST_PHONE));
        addButton(buttons,"FM: START LOG",()->startBridge(MediaBridgeService.ACTION_FM_TRACE_START));
        addButton(buttons,"FM: ZNACZNIK",()->{
            final String[] marks={"TA ON","TA OFF","AF ON","AF OFF","LOC ON","LOC OFF","STEREO","MONO","TP/PTY","INNE"};
            new android.app.AlertDialog.Builder(this).setTitle("Oznacz aktualny stan radia")
                .setItems(marks,(dialog,which)->{FmTrace.mark(this,marks[which]);refresh();}).show();
        });
        addButton(buttons,"FM: STOP LOG",()->{startBridge(MediaBridgeService.ACTION_FM_TRACE_STOP);});
        addButton(buttons,"TEKST",()->editBrandText());
        addButton(buttons,"Kopiuj",()->{
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null && status!=null)clipboard.setPrimaryClip(android.content.ClipData.newPlainText("KRUPAS diagnostyka",status.getText()));
            android.widget.Toast.makeText(this,"Skopiowano diagnostykę",android.widget.Toast.LENGTH_SHORT).show();
        });
        ScrollView sv=new ScrollView(this);
        status=new TextView(this);status.setTextSize(18);status.setTypeface(Typeface.MONOSPACE);status.setTextIsSelectable(true);
        sv.addView(status);root.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        requestBle();startBridge(null);
        h.post(tick);
    }
    private void editBrandText(){
        final android.content.SharedPreferences prefs=getSharedPreferences("krupas_brand",MODE_PRIVATE);
        final EditText field=new EditText(this);
        field.setSingleLine(true);
        field.setText(prefs.getString("text","TELE TECHNIKA"));
        field.setSelectAllOnFocus(true);
        final LinearLayout holder=new LinearLayout(this);
        holder.setPadding(24,8,24,8);
        holder.addView(field,new LinearLayout.LayoutParams(-1,-2));
        new android.app.AlertDialog.Builder(this)
            .setTitle("Napis firmowy — linia 3")
            .setMessage("Wpisz własny tekst. Polskie znaki pozostają bez automatycznej zamiany.")
            .setView(holder)
            .setNegativeButton("Anuluj",null)
            .setNeutralButton("Domyślny",(dialog,which)->{
                prefs.edit().putString("text","TELE TECHNIKA").apply();
            })
            .setPositiveButton("Zapisz",(dialog,which)->{
                String value=field.getText().toString().trim();
                if(value.isEmpty()) value="TELE TECHNIKA";
                prefs.edit().putString("text",value).apply();
                android.widget.Toast.makeText(this,"Zapisano napis firmowy",android.widget.Toast.LENGTH_SHORT).show();
            }).show();
    }
    private String getAppVersion(){
        try {
            return getPackageManager().getPackageInfo(getPackageName(),0).versionName;
        } catch(Exception e) {
            return "wersja nieznana";
        }
    }
    private void addButton(LinearLayout layout,String title,Runnable f){Button b=new Button(this);b.setText(title);b.setTextSize(16);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(18,9,18,9);b.setAllCaps(false);b.setSingleLine(true);b.setOnClickListener(v->f.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,8,0);layout.addView(b,lp);}
    private void startBridge(String action){
        try{Intent i=new Intent(this,MediaBridgeService.class);if(action!=null)i.setAction(action);
            if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);
        }catch(Exception ex){getSharedPreferences("krupas_diag",0).edit().putString("error","start: "+ex).apply();}
    }
    private void requestPhone(){
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},9);
        else startBridge(null);
    }
    private void requestBle(){
        if(Build.VERSION.SDK_INT>=31 && getApplicationInfo().targetSdkVersion>=31){
            String[] p={Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT};
            if(checkSelfPermission(p[0])!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(p[1])!=PackageManager.PERMISSION_GRANTED)requestPermissions(p,8);
        }else if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},8);
        }
    }
    private void requestBleBackground(){
        if(Build.VERSION.SDK_INT<29 || getApplicationInfo().targetSdkVersion>=31){startBridge(null);return;}
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestBle();return;}
        if(checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED){startBridge(null);return;}
        new android.app.AlertDialog.Builder(this)
            .setTitle("BLE w tle – tryb zgodności API 30")
            .setMessage("Starsze API Bluetooth wymaga uprawnienia lokalizacji do skanowania BLE w tle. Aplikacja nie pobiera współrzędnych. W ustawieniach uprawnień wybierz dokładną lokalizację i Zezwalaj zawsze, jeśli chcesz testować autostart.")
            .setNegativeButton("Anuluj",null)
            .setPositiveButton("Ustawienia",(dialog,which)->{
                if(Build.VERSION.SDK_INT>=30){
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));
                }else requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},10);
            }).show();
    }
    private String platformSummary(){
        boolean fine=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
        boolean bg=Build.VERSION.SDK_INT<29 || checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED;
        String location="nieznany";
        try {
            android.location.LocationManager lm=(android.location.LocationManager)getSystemService(LOCATION_SERVICE);
            if(lm!=null && Build.VERSION.SDK_INT>=28)location=lm.isLocationEnabled()?"ON":"OFF";
        }catch(Exception ignored){}
        return "ANDROID: "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT+" / TARGET "+getApplicationInfo().targetSdkVersion+" / "+Build.MODEL+
            "\nBLE LEGACY: dokładna lokalizacja="+fine+" / w tle="+bg+" / system lokalizacji="+location;
    }
    @Override public void onRequestPermissionsResult(int rc,String[] perms,int[] grants){super.onRequestPermissionsResult(rc,perms,grants);startBridge(null);}
    private long mediaOffMs(){
        android.content.SharedPreferences d=getSharedPreferences("krupas_diag",0);
        long now=android.os.SystemClock.elapsedRealtime();
        long at=d.getLong("telemetry_at",-1L),since=d.getLong("media_off_since",-1L);
        if(at<0L||since<0L||now<at||at<since||now-at>3500L
                ||!"0".equals(d.getString("telemetry_media","U"))||d.getInt("telemetry_quality",0)!=1)return -1L;
        return at-since;
    }
    private String mediaRecoveryStatus(){
        long off=mediaOffMs();
        if(off>=10000L)return "OFF potwierdzone / "+(off/1000L)+" s / można otworzyć QF na postoju";
        if(off>=0L)return "OFF / potwierdzanie "+(off/1000L)+"/10 s";
        return "czuwanie / brak potwierdzonego OFF";
    }
    private void offerMediaRecovery(){
        if(mediaOffMs()<10000L){
            android.widget.Toast.makeText(this,"Brak potwierdzonego MEDIA OFF przez 10 s",android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        new android.app.AlertDialog.Builder(this).setTitle("Przywrócenie MEDIA")
            .setMessage("Tylko na postoju. Otworzy QF MEDIA Init; makro nie zostanie uruchomione automatycznie. Sprawdź kompletność makra przed testem.")
            .setNegativeButton("Anuluj",null)
            .setPositiveButton("Jestem na postoju",(dialog,which)->{
                if(mediaOffMs()<10000L){android.widget.Toast.makeText(this,"Stan MEDIA zmienił się lub dane wygasły",android.widget.Toast.LENGTH_LONG).show();return;}
                try{
                    Intent i=getPackageManager().getLaunchIntentForPackage("pl.krupapiotr.mediainit");
                    if(i==null)throw new IllegalStateException("QF MEDIA Init unavailable");
                    startActivity(i);
                }catch(Exception e){android.widget.Toast.makeText(this,"Nie można otworzyć QF MEDIA Init",android.widget.Toast.LENGTH_LONG).show();}
            }).show();
    }
    private String telemetrySummary(android.content.SharedPreferences d){
        long at=d.getLong("telemetry_at",-1L);
        long age=android.os.SystemClock.elapsedRealtime()-at;
        if(at<0L||age<0L||age>5000L)return "PŁYN: -- °C / brak świeżej telemetrii";
        String m=d.getString("telemetry_media","U");
        String media="1".equals(m)?"ON (bit B5.1)":"0".equals(m)?"OFF (bit B5.1)":"S".equals(m)?"nieaktualne":"nieznane";
        int q=d.getInt("telemetry_quality",0);
        String t=CoolantFreshness.display(q, age, d.getString("telemetry_temp","--"));
        return "MEDIA: "+media+" / PŁYN: "+t+"\nESP: "+d.getString("telemetry_raw","—");
    }
    private void refresh(){
        if(status==null)return;
        android.content.SharedPreferences d=getSharedPreferences("krupas_diag",0);
        android.content.SharedPreferences r=getSharedPreferences("krupas_radio",0);
        android.content.SharedPreferences fm=getSharedPreferences("krupas_fm_diagnostics",0);

        status.setText("WERSJA: "+getAppVersion()+" / pl.krupapiotr.mediaprobe\n"+
                platformSummary()+"\n"+
                "BLE: "+d.getString("ble","BRAK")+"\n"+
                "TELEMETRIA: "+telemetrySummary(d)+"\n"+
                "MEDIA ASSIST: "+mediaRecoveryStatus()+"\n"+
                "OSTATNIA TRANSMISJA: "+d.getString("last_tx","BRAK")+"\n"+
                "POTWIERDZENIE ZAPISU BLE: "+d.getString("last_tx_ack","BRAK")+"\n"+
                "TEST MEDIA: "+d.getString("media_test","—")+"\n"+
                "OKNO ROZMOWY: "+d.getString("call_window_lease","—")+"\n"+
                "ŹRÓDŁO: "+d.getString("route","BRAK")+"\n"+
                "MP3: "+d.getString("media_status","BRAK")+"\n"+
                "TELEFON: "+d.getString("phone_status","BRAK")+"\n"+
                "HFP BLUETOOTH: "+d.getString("hfp_status","BRAK") +"\n"+
                "POWIADOMIENIE ROZMOWY: "+d.getString("call_notification","BRAK")+"\n"+
                "AUDIO ROZMOWY: "+d.getString("audio_status","BRAK") +"\n"+
                "QF OEM BLUETOOTH: "+d.getString("qf_oem_status","BRAK ODCZYTU") +"\n"+

                "QF ROZMOWA: "+d.getString("qf_call","—")+"\n"+
                "GPT VOICE: "+d.getString("gpt_voice","—")+"\n"+
                "DECYZJA T|: "+d.getString("call_decision","BRAK ODCZYTU") +"\n"+
                "TELEFON OKNO K706: "+getSharedPreferences("krupas_phone_ui",0).getString("status","BRAK ODCZYTU")+"\n"+
                "OSTATNIE POTWIERDZONE OKNO: "+getSharedPreferences("krupas_phone_ui",0).getString("last_positive_status","BRAK")+"\n"+
                "OSTATNI KANDYDAT OKNA: "+getSharedPreferences("krupas_phone_ui",0).getString("last_candidate_status","BRAK")+"\n"+
                "TELEFON OKNA / PANEL: "+getSharedPreferences("krupas_phone_ui",0).getString("windows","BRAK ODCZYTU")+"\n"+
                "TEST TELEFONU: "+d.getString("phone_test","—")+"\n"+
                "HISTORIA DECYZJI TELEFONU:\n"+d.getString("call_trace","brak")+"\n"+
                "RADIO: "+d.getString("radio_status","BRAK")+"\n"+
                "DAB+: "+d.getString("dab_status","BRAK")+"\n"+
                "RDS DYNAMICZNY: "+d.getString("rds_status","BRAK")+"\n"+
                "PODTRZYMANIE FM: "+d.getString("fm_hold","BRAK")+"\n"+
                AccessHealth.summary(this)+"\n"+
                "SYNCHRONIZACJA STARTOWA: "+d.getString("startup_sync","BRAK")+"\n"+
                "QF FM API (ODCZYT LISTY METOD): "+d.getString("qf_fm_api","BRAK")+"\n"+
                "QF FM OSTATNIE ZDARZENIE: "+d.getString("qf_fm_event","BRAK")+" / "+d.getLong("qf_fm_event_at",0L)+"\n"+
                "AUTOSTART: "+d.getString("autostart","BRAK")+"\n"+
                "AUTOSTART AWARYJNY: "+d.getString("recovery_scheduler","BRAK")+"\n"+
                "TRYB TELEMETRII: "+d.getString("telemetry_mode","BRAK")+"\n"+
                "ODZYSKIWANIE TELEMETRII: "+d.getString("telemetry_recovery","—")+" / PROBY="+d.getInt("telemetry_recovery_count",0)+"\n"+
                "ODCZYT TELEMETRII: "+d.getString("telemetry_read_result","—")+" / RAMKI="+d.getInt("telemetry_frames",0)+" / BLEDY="+d.getInt("telemetry_read_errors",0)+"\n"+
                "USLUGI GATT: "+d.getString("telemetry_gatt","—")+"\n"+
                "HISTORIA DOSTĘPU (czas UTC ms / uptime ms):\n"+
                getSharedPreferences("krupas_access_health",0).getString("events", "brak")+"\n"+
                "FM STEREO/MONO / PTY / TP / TA (z UI): "+fm.getString("ui_indicators","BRAK ODCZYTU")+"\n"+
                "FM NAV ST/MONO: "+d.getString("fm_nav_audio","OCZEKIWANIE")+"\n"+
                "FM LINIA 3 (TX): "+d.getString("fm_line3","BRAK")+"\n"+
                "FM MCU DEKODER: "+d.getString("fm_mcu_state","OCZEKIWANIE")+"\n"+
                "FM TRACE: "+FmTrace.summary(this)+"\n"+
                "FM HISTORIA (MCU/UI/QF):\n"+FmTrace.history(this)+"\n"+
                "FM OSTATNI ODCZYT: "+(fm.getLong("seen",0L)==0L?"BRAK":new java.util.Date(fm.getLong("seen",0L)).toString())+"\n"+
                "FM SUROWE ELEMENTY: "+fm.getString("ui_nodes","BRAK ODCZYTU")+"\n"+
                "OSTATNI EKRAN FM: "+r.getString("nodes","brak")+"\n\n"+
                "OSTATNIE MP3 Z POWIADOMIENIA: "+getSharedPreferences("krupas_mp3_notification",0).getString("title","brak")+"\n"+
                "MP3 Z WIDOKU: "+getSharedPreferences("krupas_mp3_ui",0).getString("title","brak")+"\n\n"+
                "SESJE: "+d.getString("sessions","—")+"\n"+
                "BLOKADA TODO: "+d.getString("blocked_tx","—")+"\n"+
                "DIAG SESJI: "+d.getString("session_error","—")+"\n"+
                "BŁĄD: "+d.getString("error","—"));
    }
    @Override protected void onResume() {
        super.onResume();
        startBridge(null);
        AccessHealth.summary(this);
        AccessHealth.recoverNotificationListener(this);
    }
    @Override protected void onDestroy(){h.removeCallbacks(tick);super.onDestroy();}
}



