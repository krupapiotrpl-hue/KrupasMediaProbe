package pl.krupapiotr.mediaprobe;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Passive OEM FM/RDS and MP3 reader for K706.
 * Refreshes the visible radio window even when Android does not send text events.
 * Radio/phone reading is passive.
 */
public final class RadioAccessibilityService extends AccessibilityService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastScan;
    private final NavStVisibility navSt = new NavStVisibility();
    private boolean connected;
    private static volatile boolean serviceConnected;
    private static volatile long lastSample;
    private static volatile String sampleError = "";
    static boolean isConnected() { return serviceConnected; }
    static String sampleStatus() {
        if (!serviceConnected) return "USŁUGA NIEPOŁĄCZONA";
        String age = lastSample == 0 ? "OCZEKIWANIE" :
                (android.os.SystemClock.elapsedRealtime() - lastSample) + " ms temu";
        return age + (sampleError.isEmpty() ? "" : " / BŁĄD: " + sampleError);
    }
    private long lastStartRequest;
    private boolean wakeHookRegistered;
    private final android.content.BroadcastReceiver wakeHook = new android.content.BroadcastReceiver(){
        @Override public void onReceive(android.content.Context c, android.content.Intent i){
            if(!connected)return;
            if(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED.equals(i.getAction()) &&
                    i.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE,-1)!=android.bluetooth.BluetoothAdapter.STATE_ON)return;
            lastStartRequest=android.os.SystemClock.elapsedRealtime();
            BootReceiver.startBridge(RadioAccessibilityService.this,"ACCESSIBILITY_WAKE");
        }
    };
    private void registerWakeHook(){
        if(wakeHookRegistered)return;
        android.content.IntentFilter f=new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON);
        f.addAction(android.content.Intent.ACTION_USER_PRESENT);
        f.addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED);
        try{
            if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(wakeHook,f,android.content.Context.RECEIVER_EXPORTED);
            else registerReceiver(wakeHook,f);
            wakeHookRegistered=true;
        }catch(Exception e){AccessHealth.event(this,"WAKE_HOOK_ERROR "+e.getClass().getSimpleName());}
    }
    private void unregisterWakeHook(){
        if(!wakeHookRegistered)return;
        try{unregisterReceiver(wakeHook);}catch(Exception ignored){}
        wakeHookRegistered=false;
    }
    private long lastPhoneScan;
    private final Runnable sampler = new Runnable() {
        @Override public void run() {
            if (!connected) return;
            long uptime = android.os.SystemClock.elapsedRealtime();
            if (uptime - lastStartRequest >= 15000) {
                lastStartRequest = uptime;
                BootReceiver.startBridge(RadioAccessibilityService.this, "ACCESSIBILITY_WATCHDOG");
            }
            try {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null && root.getPackageName() != null) {
                    String pkg = root.getPackageName().toString();
                    if (SourceRouter.isRadioPackage(pkg) || SourceRouter.isAudioPackage(pkg) || SourceRouter.isDabPackage(pkg)) {
                        capture(pkg, null, root);
                    }
                }
                scanPhoneWindows(null);
                lastSample = android.os.SystemClock.elapsedRealtime();
                sampleError = "";
            } catch (Exception error) {
                String message = error.getClass().getSimpleName();
                if (!message.equals(sampleError)) AccessHealth.event(
                        RadioAccessibilityService.this, "READ_ERROR " + message);
                sampleError = message;
            }
            handler.postDelayed(this, 2000);
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        serviceConnected = true;
        lastSample = 0;
        sampleError = "";
        AccessHealth.event(this, "ACCESSIBILITY_CONNECTED");
        registerWakeHook();
        BootReceiver.startBridge(this, "ACCESSIBILITY_CONNECTED");
        lastStartRequest = android.os.SystemClock.elapsedRealtime();
        handler.removeCallbacks(sampler);
        handler.postDelayed(sampler, 2000);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        // On some K706 firmware standby does not broadcast BOOT_COMPLETED.
        // A newly visible music window can request the already-idempotent service.
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                android.os.SystemClock.elapsedRealtime() - lastStartRequest >= 15000 &&
                (!MediaBridgeService.isRunning() || SourceRouter.isRadioPackage(pkg) || SourceRouter.isAudioPackage(pkg) || SourceRouter.isDabPackage(pkg))) {
            lastStartRequest = android.os.SystemClock.elapsedRealtime();
            BootReceiver.startBridge(this, "MEDIA_WINDOW");
        }
        boolean radio = SourceRouter.isRadioPackage(pkg);
        boolean dab = SourceRouter.isDabPackage(pkg);
        boolean mp3 = SourceRouter.isAudioPackage(pkg) && !radio && !dab;

        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (!SourceRouter.isNavRadioPackage(pkg)) navSt.reset();
            getSharedPreferences("krupas_radio", MODE_PRIVATE).edit()
                    .putBoolean("visible", radio).apply();
            getSharedPreferences("krupas_mp3_ui", MODE_PRIVATE).edit()
                    .putBoolean("visible", mp3).apply();
            getSharedPreferences("krupas_dab_ui", MODE_PRIVATE).edit()
                    .putBoolean("visible", dab).apply();
        }
        // Passive Bluetooth phone window monitor; media parsing stays unchanged.
        scanPhoneWindows(event);
        if (!radio && !mp3 && !dab) return;

        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastScan < 250 &&
                event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        lastScan = now;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        // Do not attach labels from another application to an OEM FM event.
        if (root != null && root.getPackageName() != null &&
                !pkg.equals(root.getPackageName().toString())) root = null;
        capture(pkg, event, root);
    }

    private void capture(String pkg, AccessibilityEvent event, AccessibilityNodeInfo root) {
        boolean radio = SourceRouter.isRadioPackage(pkg);
        boolean dab = SourceRouter.isDabPackage(pkg);
        boolean mp3 = SourceRouter.isAudioPackage(pkg) && !radio && !dab;
        if (!radio && !mp3 && !dab) return;

        List<String> strings = new ArrayList<>();
        List<String> screenLabels = new ArrayList<>();
        boolean navRadio = SourceRouter.isNavRadioPackage(pkg);
        FmIndicatorPolicy fmStatus = new FmIndicatorPolicy();
        java.util.TreeSet<String> fmNodes = new java.util.TreeSet<>();
        boolean traceFm = radio && FmTrace.active(this);
        boolean navStVisible = false;
        java.util.TreeSet<String> navControls = new java.util.TreeSet<>();
        if (event != null) {
            if (event.getText() != null)
                for (CharSequence text : event.getText())
                    if (text != null) addUnique(strings, text.toString());
            if (event.getContentDescription() != null)
                addUnique(strings, event.getContentDescription().toString());
        }
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        if (root != null) queue.add(root);
        int visited = 0;
        while (!queue.isEmpty() && visited++ < 250) {
            AccessibilityNodeInfo node = queue.removeFirst();
            if (radio && root != null && root.isVisibleToUser() && node.isVisibleToUser()) {
                String a = NavStVisibility.label(node.getText());
                String b = NavStVisibility.label(node.getContentDescription());
                if (a.equals("ST") || b.equals("ST")) navStVisible = true;
                if (NavStVisibility.anchor(a)) navControls.add(a);
                if (NavStVisibility.anchor(b)) navControls.add(b);
                fmStatus.observe(node.getText(), node.isCheckable(), node.isChecked(), node.isSelected());
                fmStatus.observe(node.getContentDescription(), node.isCheckable(), node.isChecked(), node.isSelected());
                if (traceFm) {
                    String detail = FmTrace.node(node);
                    if (!detail.isEmpty() && fmNodes.size() < 24) fmNodes.add(detail);
                }
            }
            boolean visibleLabel = !navRadio || node.isVisibleToUser();
            if (node.getText() != null) {
                addUnique(strings, node.getText().toString());
                if (visibleLabel) addRadioLabel(screenLabels, radio, node.getText().toString());
            }
            if (node.getContentDescription() != null) {
                addUnique(strings, node.getContentDescription().toString());
                if (visibleLabel) addRadioLabel(screenLabels, radio, node.getContentDescription().toString());
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        long now = System.currentTimeMillis();
        if (dab) {
            String candidate = "";
            // Best-effort on-screen DLS/station fallback, never a stale background UI.
            for (String item : strings) {
                String u=item.toUpperCase(java.util.Locale.ROOT);
                if (item.length()<3 || item.length()>90 || !item.matches(".*[\\p{L}].*")) continue;
                if (u.equals("DAB-Z") || u.equals("DAB+") || u.equals("DAB") ||
                        u.equals("USB") || u.equals("RADIO") || u.equals("SETTINGS") ||
                        u.equals("SCAN") || u.equals("SEARCH") || u.equals("PLAY") ||
                        u.equals("STOP") || u.equals("FAVORITES")) continue;
                candidate=item;
                break;
            }
            android.content.SharedPreferences.Editor e=getSharedPreferences("krupas_dab_ui",MODE_PRIVATE)
                    .edit().putString("pkg",pkg).putString("nodes",strings.toString())
                    .putBoolean("visible",true);
            if (!candidate.isEmpty())e.putString("title",candidate).putLong("seen",now);
            e.apply();
            return;
        }
        if (mp3) {
            String title = "";
            for (String item : strings) {
                String u = item.toUpperCase(java.util.Locale.ROOT);
                if (item.length() < 5 || item.length() > 90 || !item.matches(".*[\\p{L}].*")) continue;
                if (u.matches(".*\\b(?:MP3|USB|SD|MUSIC|LOCAL|ALL SONGS|PLAYLIST|ALBUM|ARTIST|REPEAT|SHUFFLE|NEXT|BACK|PLAY|PAUSE|STOP|NOW PLAYING|FOLDER|FAVORITES|SETTINGS)\\b.*")) continue;
                if (item.matches("^[0-9:./ -]+$")) continue;
                title = item;
                break;
            }
            android.content.SharedPreferences.Editor e = getSharedPreferences("krupas_mp3_ui", MODE_PRIVATE)
                    .edit().putString("pkg", pkg).putString("nodes", strings.toString())
                    .putBoolean("visible", true);
            if (!title.isEmpty()) e.putString("title", title).putLong("seen", now);
            e.apply();
            return;
        }

        String freq = "";
        for (String item : navRadio ? screenLabels : strings) {
            String detected = SourceRouter.frequency(item);
            if (!detected.isEmpty()) { freq = detected; break; }
        }

        android.content.SharedPreferences pref = getSharedPreferences("krupas_radio", MODE_PRIVATE);
        String previousFreq = pref.getString("freq", "");
        String previousStation = pref.getString("station", "");
        if (!SourceRouter.validStation(previousStation)) previousStation = "";
        boolean tuned = !freq.isEmpty() && !freq.equals(previousFreq);
        if (traceFm && root != null) {
            FmTrace.recordUi(this, pkg + " " + freq + " " + fmNodes.toString());
        }
        boolean packageChanged = !pkg.equals(pref.getString("pkg", ""));
        boolean newStation = tuned || packageChanged;
        boolean oem = !SourceRouter.isNavRadioPackage(pkg);

        // The station name and the changing RDS line are separate fields.
        // The visible radio view is preferred over event-only labels: events
        // often begin with the currently changing RDS text.
        List<String> labels = new ArrayList<>();
        for (String item : screenLabels) {
            // NavRadio's numbered preset list is not the current RDS line.
            if (!labels.isEmpty() && item.trim().matches("[0-9]{1,2}")) break;
            if (SourceRouter.validStation(item) && !item.equalsIgnoreCase("NavRadio+")
                    && !item.equalsIgnoreCase("NavRadio")) addRadioLabel(labels, true, item);
        }
        String station = "";
        if (!newStation && !previousStation.isEmpty()) {
            for (String item : labels)
                if (SourceRouter.sameRadioLabel(item, previousStation)) { station = previousStation; break; }
        }
        if (station.isEmpty() && !newStation && !previousStation.isEmpty() && labels.size() <= 1)
            station = previousStation;
        if (station.isEmpty() && !labels.isEmpty()) station = labels.get(0);
        String rds = "";
        for (String item : labels) {
            if (!SourceRouter.sameRadioLabel(item, station)) { rds = item; break; }
        }
        String blocked = pref.getString("oem_blocked_station", "");
        if (oem) {
            // Do not take station identity from event text or a secondary preset.
            // Wait for the current visible radio's label after tuning.
            blocked = packageChanged ? "" : tuned && !previousStation.isEmpty() ? previousStation : blocked;
            String first = labels.isEmpty() || root == null ? "" : labels.get(0);
            station = OemFmPolicy.station(first, previousStation, blocked, newStation);
            if (!station.isEmpty() && !first.isEmpty() && !SourceRouter.sameRadioLabel(first, blocked))
                blocked = "";
            rds = ""; // OEM station name has priority; NavRadio rotation stays unchanged.
        }
        String navBlockedStation = "";
        String navBlockedRds = "";
        if (navRadio && !packageChanged) {
            navBlockedStation = pref.getString("nav_blocked_station", "");
            navBlockedRds = pref.getString("nav_blocked_rds", "");
            if (tuned) {
                // A retune can update the frequency before either text field.
                if (!previousStation.isEmpty()) navBlockedStation = previousStation;
                String previousRds = pref.getString("rds", "");
                if (!previousRds.isEmpty()) navBlockedRds = previousRds;
            }
            if (SourceRouter.sameRadioLabel(station, navBlockedStation)
                    || SourceRouter.sameRadioLabel(station, navBlockedRds)) {
                station = "";
            }
            if (station.isEmpty() || SourceRouter.sameRadioLabel(rds, navBlockedStation)
                    || SourceRouter.sameRadioLabel(rds, navBlockedRds)) {
                rds = "";
            }
        }
        String resolvedStation = station;
        boolean stationChanged = !previousStation.isEmpty() && !resolvedStation.isEmpty()
                && !SourceRouter.sameRadioLabel(previousStation, resolvedStation);
        rds = SourceRouter.cleanRds(rds);
        if (SourceRouter.sameRadioLabel(rds, resolvedStation)) rds = "";

        // KMP 1.3.40: passive FM diagnostic only. These are UI observations,
        // not proof that the tuner/MCU exports the underlying RDS flags.
        // Never infer STEREO, TP, TA or PTY from station name or RDS text.
        StringBuilder fmIndicators = new StringBuilder();
        for (String item : strings) {
            String normalized = item.trim().toUpperCase(java.util.Locale.ROOT);
            if (normalized.matches("(?i)^(STEREO|MONO|ST|TP|TA|AF|LOC|PTY|PTY[ :]+[A-Z0-9 _-]{1,30})$")) {
                if (fmIndicators.length() > 0) fmIndicators.append(" | ");
                fmIndicators.append(item.trim());
            }
        }
        getSharedPreferences("krupas_fm_diagnostics", MODE_PRIVATE).edit()
                .putString("pkg", pkg)
                .putString("ui_indicators", fmIndicators.toString())
                .putString("ui_nodes", strings.toString())
                .putLong("seen", now)
                .apply();
        // Source-line status is separate from raw diagnostics. Only a current
        // visible radio tree with a frequency can update the status lease.
        if (root != null && !freq.isEmpty()) {
            String audio = "";
            if (SourceRouter.isNavRadioPackage(pkg)) {
                audio = navSt.observe(android.os.SystemClock.elapsedRealtime(), pkg, freq,
                        root.isVisibleToUser() && queue.isEmpty(), navControls.toString(),
                        !navControls.isEmpty(), navStVisible, fmStatus.confirmedAudioMode());
                if (traceFm) FmTrace.recordQf(this, "NAV_UI " + pkg + " " + freq + " ST_VISIBLE=" + navStVisible
                        + " anchors=" + navControls + " audio=" + audio);
            }
            getSharedPreferences("krupas_fm_diagnostics", MODE_PRIVATE).edit()
                    .putString("status_pkg", pkg).putString("status_freq", freq)
                    .putString("status_text", fmStatus.text())
                    .putString("status_audio", audio)
                    .putLong("status_seen", now).apply();
        } else if (newStation) {
            getSharedPreferences("krupas_fm_diagnostics", MODE_PRIVATE).edit()
                    .remove("status_pkg").remove("status_freq").remove("status_text").remove("status_audio").remove("status_seen").apply();
        }

        android.content.SharedPreferences.Editor e = pref.edit()
                .putString("pkg", pkg)
                .putString("nodes", strings.toString())
                .putBoolean("visible", true)
                .putString("station", resolvedStation)
                .putString("oem_blocked_station", oem ? blocked : "")
                .putString("nav_blocked_station", navBlockedStation)
                .putString("nav_blocked_rds", navBlockedRds);
        if (newStation || stationChanged || oem) {
            // Require a fresh unambiguous observation after changing station.
            e.remove("rds").remove("rds_seen");
        }
        if (!oem && !rds.isEmpty() && root != null && (!freq.isEmpty() || (!newStation && !previousFreq.isEmpty()))) {
            e.putString("rds", rds).putLong("rds_seen", now);
        }
        // Empty samples do not erase text or extend its freshness.
        if (!freq.isEmpty()) e.putString("freq", freq);
        else if (packageChanged) e.remove("freq");
        if (!freq.isEmpty() || !station.isEmpty() ||
                (!previousFreq.isEmpty() || !previousStation.isEmpty()) && root != null) {
            e.putLong("seen", now);
        }
        e.apply();
    }

    // A separate, read-only phone UI path for K706 builds that hide HFP broadcasts.
    private void scanPhoneWindows(AccessibilityEvent event) {
        long uptime=android.os.SystemClock.elapsedRealtime();
        if(event!=null && uptime-lastPhoneScan<150 &&
                event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                event.getEventType()!=AccessibilityEvent.TYPE_WINDOWS_CHANGED)return;
        if(event!=null && uptime-lastPhoneScan<600 &&
                event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                event.getEventType()!=AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
                !PhoneUiDetector.isCandidate(String.valueOf(event.getPackageName())))return;
        lastPhoneScan=uptime;
        PhoneUiDetector.Result detected=null;
        PhoneUiDetector.Result phoneWindowHint=null;
        PhoneUiDetector.Result explicitEnd=null;
        // Caller names are accepted only from positively detected call windows.
        String activeCallerName="";
        String activeCallerNumber="";
        int inspectedWindows=0;
        int floatingPanels=0;
        CallWindowLease.INSTANCE.beginScan();
        StringBuilder seenPackages=new StringBuilder();
        try {
            List<AccessibilityWindowInfo> windows=getWindows();
            if(windows!=null)for(AccessibilityWindowInfo window:windows) {
                if(window==null)continue;
                AccessibilityNodeInfo root=window.getRoot();
                if(root==null || root.getPackageName()==null)continue;
                String pkg=root.getPackageName().toString();
                if(pkg.startsWith("pl.krupapiotr."))continue;
                inspectedWindows++;
                if(seenPackages.length()<160) seenPackages.append(pkg).append(" ");
                // Scan even unrecognized OEM package names. The detector requires
                // strong call-window markers for these unknown packages.
                boolean floatingPanel=looksLikeK706PhonePanel(window,pkg,root);
                if(floatingPanel)floatingPanels++;
                String title=(android.os.Build.VERSION.SDK_INT>=24 && window.getTitle()!=null)
                        ? window.getTitle().toString() : "";
                PhoneUiDetector.Result result=readPhoneWindow(pkg,root,null,title,floatingPanel);
                // Geometry alone may describe an unrelated SystemUI dialog.
                // Bind only a positively identified live call; renew the same window ID.
                CallWindowLease.INSTANCE.observe(android.os.SystemClock.elapsedRealtime(),
                        pkg+":"+window.getId(),result.active,floatingPanel);
                if(result.ended && PhoneUiDetector.isCandidate(pkg)) {
                    explicitEnd=result;
                    CallWindowLease.INSTANCE.clear();
                }
                if(result.active && !result.callerName.isEmpty()) {
                    String candidateNumber=PhoneUiDetector.firstNumber(result.display);
                    if(activeCallerName.isEmpty() ||
                            (activeCallerNumber.isEmpty() && !candidateNumber.isEmpty())) {
                        activeCallerName=result.callerName;
                        activeCallerNumber=candidateNumber;
                    }
                }
                if(result.phoneWindow && (phoneWindowHint==null ||
                        (phoneWindowHint.callerHint.isEmpty() && !result.callerHint.isEmpty())))
                    phoneWindowHint=result;
                // Do not stop on the first active SystemUI window: the vendor
                // phone window inspected later can contain the actual caller number.
                if(result.active) {
                    if(detected==null || !detected.active ||
                            (PhoneUiDetector.firstNumber(detected.display).isEmpty() &&
                             !PhoneUiDetector.firstNumber(result.display).isEmpty()))
                        detected=result;
                } else if(detected==null || (!detected.active && PhoneUiDetector.isCandidate(pkg))) {
                    detected=result;
                }
            }
        } catch(Exception ex) {
            getSharedPreferences("krupas_phone_ui",MODE_PRIVATE).edit()
                    .putString("status","ODCZYT OKIEN: "+ex.getClass().getSimpleName()).apply();
        }
        if(event!=null && event.getPackageName()!=null) {
            String pkg=event.getPackageName().toString();
            if(!pkg.startsWith("pl.krupapiotr.") && (detected==null||!detected.active||
                    PhoneUiDetector.firstNumber(detected.display).isEmpty())) {
                AccessibilityNodeInfo root=getRootInActiveWindow();
                if(root!=null && root.getPackageName()!=null &&
                        !pkg.equals(root.getPackageName().toString()))root=null;
                // Source and its parent belong to the emitting window. Only use
                // the active root as fallback when no source is exposed.
                if(event.getSource()!=null)root=null;
                PhoneUiDetector.Result result=readPhoneWindow(pkg,root,event,"",false);
                if(result.ended && PhoneUiDetector.isCandidate(pkg))explicitEnd=result;
                if(result.active && !result.callerName.isEmpty() && activeCallerName.isEmpty()) {
                    activeCallerName=result.callerName;
                    activeCallerNumber=PhoneUiDetector.firstNumber(result.display);
                }
                if(result.phoneWindow && (phoneWindowHint==null ||
                        (phoneWindowHint.callerHint.isEmpty() && !result.callerHint.isEmpty())))
                    phoneWindowHint=result;
                if(detected==null || (result.active && (!detected.active ||
                        (PhoneUiDetector.firstNumber(detected.display).isEmpty() &&
                         !PhoneUiDetector.firstNumber(result.display).isEmpty()))))
                    detected=result;
            }
        }
        // Some ROMs expose the vendor active root but omit it from getWindows().
        if((detected==null || !detected.active) && event==null) {
            AccessibilityNodeInfo root=getRootInActiveWindow();
            if(root!=null && root.getPackageName()!=null) {
                String pkg=root.getPackageName().toString();
                if(PhoneUiDetector.isCandidate(pkg)) {
                    PhoneUiDetector.Result result=readPhoneWindow(pkg,root,null,"",false);
                    if(result.active) {
                        detected=result;
                        phoneWindowHint=result;
                    } else if(result.ended)explicitEnd=result;
                }
            }
        }
        if(explicitEnd!=null && (detected==null || !detected.active)) {
            detected=explicitEnd;
            CallWindowLease.INSTANCE.clear();
        }
        getSharedPreferences("krupas_phone_ui",MODE_PRIVATE).edit()
                .putString("windows","okna="+inspectedWindows+
                        " / paneleBT="+floatingPanels+
                        " / pakiety="+seenPackages.toString().trim())
                .apply();
        // Sparse BT UI can give caller hints even without end-call labels.
        // Audio policy independently confirms if a real voice call is active.
        android.content.SharedPreferences.Editor phoneHints=
                getSharedPreferences("krupas_phone_ui",MODE_PRIVATE).edit();
        if(phoneWindowHint!=null&&!phoneWindowHint.callerHint.isEmpty())
            phoneHints.putLong("caller_positive_seen",System.currentTimeMillis());
        phoneHints.putBoolean("phone_window",phoneWindowHint!=null)
                .putLong("window_seen",System.currentTimeMillis())
                .putString("caller_hint",phoneWindowHint==null?"":phoneWindowHint.callerHint)
                .apply();
        if(detected!=null) {
            android.content.SharedPreferences.Editor edit=getSharedPreferences("krupas_phone_ui",MODE_PRIVATE)
                    .edit().putBoolean("active",detected.active)
                    .putString("pkg",detected.pkg)
                    .putString("status",detected.diagnostic)
                    .putString("phase",detected.phase)
                    .putLong("seen",System.currentTimeMillis());
            if(detected.active){
                edit.putString("last_positive_status",detected.diagnostic);
                edit.putString("positive_phase",detected.phase);
                edit.putString("display",detected.display);
                edit.putLong("active_positive_seen",System.currentTimeMillis());
                String name=detected.callerName;
                if(name.isEmpty() && !activeCallerName.isEmpty()) {
                    String selectedNumber=PhoneUiDetector.firstNumber(detected.display);
                    if(selectedNumber.isEmpty() || activeCallerNumber.isEmpty() ||
                            selectedNumber.replaceAll("[^0-9]","").equals(
                                    activeCallerNumber.replaceAll("[^0-9]","")))
                        name=activeCallerName;
                }
                if(!name.isEmpty()) {
                    edit.putString("caller_name",name)
                            .putLong("caller_name_seen",System.currentTimeMillis());
                } else if(!CallDisplayPolicy.CONNECTED.equals(detected.phase)) {
                    // A new dialing/ringing phase must not inherit an old name.
                    edit.remove("caller_name").remove("caller_name_seen");
                }
            }else if(detected.ended) {
                edit.remove("display").remove("caller_name").remove("caller_name_seen")
                        .remove("positive_phase").remove("active_positive_seen");
                edit.putLong("ended_seen",System.currentTimeMillis());
            }
            edit.apply();
        } else {
            getSharedPreferences("krupas_phone_ui",MODE_PRIVATE).edit()
                    .putBoolean("active",false).remove("phase")
                    .putString("status","BRAK OKNA ROZMOWY / okna="+inspectedWindows+
                            " / pakiety="+seenPackages.toString().trim())
                    .putLong("seen",System.currentTimeMillis()).apply();
        }
        // Preserve the last confirmed sample across a brief window loss, but
        // remove identity data from preferences once the grace has expired.
        android.content.SharedPreferences prefs=getSharedPreferences("krupas_phone_ui",MODE_PRIVATE);
        long positive=prefs.getLong("active_positive_seen",0);
        long now=System.currentTimeMillis();
        if(positive<=0 || now<positive || now-positive>4000L)
            prefs.edit().remove("display").remove("positive_phase").remove("caller_name")
                    .remove("caller_name_seen").apply();
        // Phone status is independent from media-session status.
    }

    // Geometry is checked against the K706 floating three-control call panel,
    // not the full-screen SystemUI or its narrow status bar.
    private boolean looksLikeK706PhonePanel(AccessibilityWindowInfo window,
            String pkg,AccessibilityNodeInfo root) {
        if(window==null || root==null || !"com.android.systemui".equalsIgnoreCase(pkg))return false;
        Rect b=new Rect();
        window.getBoundsInScreen(b);
        DisplayMetrics dm=getResources().getDisplayMetrics();
        int w=dm.widthPixels,h=dm.heightPixels;
        if(w<300 || h<200 || b.isEmpty())return false;
        if(b.width()<w/4 || b.width()>w*85/100 ||
                b.height()<h/9 || b.height()>h*65/100 ||
                b.top<h/18 || b.bottom>h*90/100)return false;
        int controls=0,visited=0;
        ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();
        queue.add(root);
        while(!queue.isEmpty() && visited++<160) {
            AccessibilityNodeInfo node=queue.removeFirst();
            if(node.isClickable() && node.isEnabled() && node.isVisibleToUser())controls++;
            for(int i=0;i<node.getChildCount();i++) {
                AccessibilityNodeInfo child=node.getChild(i);
                if(child!=null)queue.add(child);
            }
        }
        // Three buttons match the K706 dialpad, hangup and speaker controls.
        return controls>=3;
    }

    private PhoneUiDetector.Result readPhoneWindow(String pkg,
            AccessibilityNodeInfo root,AccessibilityEvent event,
            String title,boolean floatingPanel) {
        List<String> labels=new ArrayList<>();
        List<String> visibleSignals=new ArrayList<>();
        if(title!=null && !title.isEmpty())addUnique(labels,title);
        if(event!=null) {
            if(event.getText()!=null)for(CharSequence s:event.getText())
                if(s!=null)addUnique(labels,s.toString());
            if(event.getContentDescription()!=null)
                addUnique(labels,event.getContentDescription().toString());
        }
        ArrayDeque<AccessibilityNodeInfo> nodes=new ArrayDeque<>();
        // The event's source is often the phone popup itself while the active
        // window root points at the underlying media app.
        if(event!=null) {
            AccessibilityNodeInfo source=event.getSource();
            if(source!=null) {
                nodes.add(source);
                AccessibilityNodeInfo parent=source.getParent();
                if(parent!=null)nodes.add(parent);
            }
        }
        if(root!=null)nodes.add(root);
        int inspected=0;
        while(!nodes.isEmpty() && inspected++<280) {
            AccessibilityNodeInfo n=nodes.removeFirst();
            if(n.isVisibleToUser() && pkg.contentEquals(String.valueOf(n.getPackageName())) &&
                    ("com.qf.bluetooth".equals(pkg)||"com.android.systemui".equals(pkg))){
                if(n.getText()!=null)addUnique(visibleSignals,n.getText().toString());
                if(n.getContentDescription()!=null)addUnique(visibleSignals,n.getContentDescription().toString());
                if(n.getViewIdResourceName()!=null)addUnique(visibleSignals,n.getViewIdResourceName());
            }
            if(n.isVisibleToUser() && pkg.contentEquals(String.valueOf(n.getPackageName()))) {
                if(n.getText()!=null)addUnique(labels,n.getText().toString());
                if(n.getContentDescription()!=null)
                    addUnique(labels,n.getContentDescription().toString());
                if(n.getViewIdResourceName()!=null)addUnique(labels,n.getViewIdResourceName());
            }
            for(int i=0;i<n.getChildCount();i++) {
                AccessibilityNodeInfo c=n.getChild(i);
                if(c!=null)nodes.add(c);
            }
        }
        PhoneUiDetector.Result result=PhoneUiDetector.detect(pkg,labels,floatingPanel);
        if(result.active || result.ended || (PhoneUiDetector.isCandidate(pkg) &&
                !result.callerHint.isEmpty())) {
            // Diagnostics are boolean markers and package name; never a phone number.
            getSharedPreferences("krupas_phone_ui",MODE_PRIVATE).edit()
                    .putString("last_candidate_status",result.diagnostic).apply();
        }
        QfCallSignal.INSTANCE.observe(android.os.SystemClock.elapsedRealtime(),pkg,
                visibleSignals,result.active,result.ended);
        return result;
    }

    private static void addRadioLabel(List<String> out, boolean radio, String text) {
        if(!radio){addUnique(out,text);return;}
        String s=SourceRouter.preserveRadioSpacing(text);
        if(!s.isEmpty() && !out.contains(s) && out.size()<80)out.add(s);
    }

    private static void addUnique(List<String> out, String text) {
        String s = SourceRouter.clean(text);
        if (!s.isEmpty() && !out.contains(s) && out.size() < 80) out.add(s);
    }

    @Override public void onInterrupt() {
        AccessHealth.event(this, "ACCESSIBILITY_INTERRUPTED");
    }
    @Override public boolean onUnbind(android.content.Intent intent) {
        connected = false;
        serviceConnected = false;
        QfCallSignal.INSTANCE.clear();
        CallWindowLease.INSTANCE.clear();
        handler.removeCallbacks(sampler);
        unregisterWakeHook();
        AccessHealth.event(this, "ACCESSIBILITY_UNBOUND");
        return super.onUnbind(intent);
    }
    @Override public void onDestroy() {
        connected = false;
        serviceConnected = false;
        QfCallSignal.INSTANCE.clear();
        CallWindowLease.INSTANCE.clear();
        handler.removeCallbacks(sampler);
        unregisterWakeHook();
        AccessHealth.event(this, "ACCESSIBILITY_DESTROYED");
        super.onDestroy();
    }
}


