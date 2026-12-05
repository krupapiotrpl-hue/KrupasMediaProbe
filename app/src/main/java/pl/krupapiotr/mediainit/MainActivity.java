package pl.krupapiotr.mediainit;
import android.app.Activity;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

public final class MainActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView status,log;
    private final Runnable refresh=new Runnable(){public void run(){
        status.setText("Dostępność: "+(QfDiagnosticService.connected?"POŁĄCZONA":"NIEAKTYWNA")+"\n"+QfDiagnosticService.state(MainActivity.this)+"\n"+QfMacro.status(MainActivity.this)+"\n"+QfWake.status(MainActivity.this)+"\n"+WakeMonitorService.status(MainActivity.this));
        log.setText(getSharedPreferences("diag",0).getString("log","Brak raportu."));
        handler.postDelayed(this,800);
    }};
    @Override public void onCreate(Bundle b){super.onCreate(b); QfDiagnosticService.note(this,"WAKE DIAG: otwarcie aplikacji, PID="+android.os.Process.myPid());
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(18,14,18,14);
        ScrollView s=new ScrollView(this);s.addView(l);setContentView(s);
        TextView title=new TextView(this);title.setText("QF MEDIA Init 0.2.4");title.setTextSize(24);l.addView(title);
        TextView help=new TextView(this);help.setText("Tylko na postoju. Naucz aplikację swojej sekwencji kliknięć QF, wróć tutaj i zakończ nagrywanie. Sprawdź podgląd przed jednorazową próbą. Jeśli któregoś kliknięcia nie uda się rozpoznać, nagranie trwa dalej, ale odtwarzanie niepełnego makra będzie zablokowane. Nie zmienia Media Pro ani BLE.");l.addView(help);
        status=new TextView(this);l.addView(status);
        button(l,"Włącz dostępność",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button(l,"Nagraj nowe makro (elementy)",()->{if(QfDiagnosticService.connected)QfMacro.startRecord(this);else Toast.makeText(this,"Włącz dostępność",Toast.LENGTH_LONG).show();});
        button(l,"Nagraj dotykiem (HYBRID)",()->new android.app.AlertDialog.Builder(this).setTitle("Nauka dotykiem – tylko na postoju").setMessage("Przejdź do CANBUS QF. Dotykaj pojedynczych przycisków i czekaj na komunikat przed następnym. Aplikacja zapisze położenie i sprawdzi ekran. Nie nagrywaj kodów ani pól edycji. Przycisk Wstecz lub Home pozwoli wrócić do aplikacji.").setNegativeButton("Anuluj",null).setPositiveButton("Rozpocznij",(d,w)->{if(QfDiagnosticService.connected)QfMacro.startTouchRecord(this);else Toast.makeText(this,"Włącz dostępność",Toast.LENGTH_LONG).show();}).show());
        button(l,"Zakończ i zapisz makro",()->QfMacro.finishRecord(this));
        button(l,"Podgląd zapisanej sekwencji",()->new android.app.AlertDialog.Builder(this).setTitle("Makro QF").setMessage(QfMacro.preview(this)).setPositiveButton("OK",null).show());
        button(l,"Test odtworzenia makra",()->new android.app.AlertDialog.Builder(this).setTitle("Jednorazowy test – tylko na postoju").setMessage(QfMacro.preview(this)+"\n\nPo zatwierdzeniu przejdź ręcznie do tego samego pierwszego ekranu QF. Aplikacja sprawdzi ekran przed każdym kliknięciem. Wróć do aplikacji, aby przerwać.").setNegativeButton("Anuluj",null).setPositiveButton("Uzbrój test",(d,w)->{if(QfDiagnosticService.connected)QfMacro.startReplay(this);else Toast.makeText(this,"Włącz dostępność",Toast.LENGTH_LONG).show();}).show());
        button(l,"Uzbrój automatyczny test następnego wybudzenia",()->new android.app.AlertDialog.Builder(this).setTitle("Automatyka – jeden cykl, tylko na postoju").setMessage("Pozostań na postoju. Zapisane makro zostanie uruchomione jeden raz po kolejnym wybudzeniu lub restarcie, jeśli radio pokazuje pulpit albo QF. Nie mamy jeszcze wiarygodnego sygnału prędkości. Nie uzbrajaj przed jazdą. Po wykonaniu test sam się rozbraja.").setNegativeButton("Anuluj",null).setPositiveButton("Uzbrój",(d,w)->{if(QfDiagnosticService.connected)QfWake.arm(this);else Toast.makeText(this,"Włącz dostępność",Toast.LENGTH_LONG).show();}).show());
        button(l,"Wyłącz automatykę",()->QfWake.disarm(this,"Wyłączono ręcznie"));
        button(l,"Przerwij makro",()->{QfWake.disarm(this,"Przerwano ręcznie");QfMacro.cancel(this,"Przerwano ręcznie");});
        button(l,"Rozpocznij zapis (3 min)",()->{if(!QfDiagnosticService.connected){Toast.makeText(this,"Najpierw włącz usługę dostępności",Toast.LENGTH_LONG).show();return;} QfDiagnosticService.arm(this);});
        button(l,"Otwórz CANBUS QF",()->{
            if(!QfDiagnosticService.connected){Toast.makeText(this,"Najpierw włącz dostępność",Toast.LENGTH_LONG).show();return;}
            if(!QfDiagnosticService.active())QfDiagnosticService.arm(this);
            try{startActivity(new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.qf.vehicle","com.qf.vehicle.activities.CarTypeActivity")));}
            catch(RuntimeException e){QfDiagnosticService.note(this,"Otwarcie CANBUS nieudane: "+e.getClass().getSimpleName());Toast.makeText(this,"Otwórz menu QF ręcznie",Toast.LENGTH_LONG).show();}
        });
        button(l,"Zakończ zapis",()->QfDiagnosticService.stop(this));
        button(l,"Kopiuj raport",()->{
            ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(c!=null)c.setPrimaryClip(ClipData.newPlainText("QF MEDIA Init",getSharedPreferences("diag",0).getString("log","Brak raportu.")));
            Toast.makeText(this,"Raport skopiowany",Toast.LENGTH_SHORT).show();
        });
        log=new TextView(this);log.setTextIsSelectable(true);log.setTextSize(12);l.addView(log);
    }
    private void button(LinearLayout l,String t,Runnable r){Button b=new Button(this);b.setText(t);b.setAllCaps(false);b.setOnClickListener(v->r.run());l.addView(b);}
    @Override protected void onResume(){super.onResume();QfMacro.onAppVisible(this);handler.removeCallbacks(refresh);handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
