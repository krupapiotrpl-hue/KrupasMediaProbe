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
        status.setText("Dostępność: "+(QfDiagnosticService.connected?"POŁĄCZONA":"NIEAKTYWNA")+"\n"+QfDiagnosticService.state(MainActivity.this));
        log.setText(getSharedPreferences("diag",0).getString("log","Brak raportu."));
        handler.postDelayed(this,800);
    }};
    @Override public void onCreate(Bundle b){super.onCreate(b);
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(18,14,18,14);
        ScrollView s=new ScrollView(this);s.addView(l);setContentView(s);
        TextView title=new TextView(this);title.setText("QF MEDIA Init 0.1.0");title.setTextSize(24);l.addView(title);
        TextView help=new TextView(this);help.setText("Diagnostyka tylko na postoju. Aplikacja nie naciska przycisków QF, nie zapisuje konfiguracji CANBUS i nie dotyka BLE ani Media Pro. Włącz dostępność, rozpocznij zapis, otwórz CANBUS lub przejdź ręcznie ścieżkę Serwis → CANBUS. Wróć tutaj i skopiuj raport.");l.addView(help);
        status=new TextView(this);l.addView(status);
        button(l,"Włącz dostępność",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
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
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(refresh);handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
