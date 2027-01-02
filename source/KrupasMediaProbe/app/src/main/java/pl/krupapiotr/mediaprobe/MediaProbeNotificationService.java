package pl.krupapiotr.mediaprobe;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class MediaProbeNotificationService extends NotificationListenerService {
    private static volatile MediaProbeNotificationService connected;
    private long lastBridgeRequest = -30000L;
    private void recoverBridgeFromEvent() {
        if (MediaBridgeService.isRunning()) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastBridgeRequest < 15000L) return;
        lastBridgeRequest = now;
        BootReceiver.startBridge(this, "NOTIFICATION_EVENT");
    }
    static boolean isConnected() { return connected != null; }
    @Override public void onListenerConnected() {
        super.onListenerConnected();
        connected=this;
        AccessHealth.event(this, "NOTIFICATION_CONNECTED");
        BootReceiver.startBridge(this, "NOTIFICATION_LISTENER_CONNECTED");
    }
    @Override public void onListenerDisconnected() {
        connected=null;
        AccessHealth.event(this, "NOTIFICATION_DISCONNECTED");
        AccessHealth.recoverNotificationListener(this);
        super.onListenerDisconnected();
    }
    @Override public void onDestroy() { if(connected==this)connected=null;super.onDestroy(); }

    static final class CallSnapshot {
        final boolean active;
        final String display, pkg, phase, callerName;
        final boolean hasNumber;
        CallSnapshot(boolean active,String display,String pkg,boolean hasNumber,String phase,String callerName) {
            this.active=active; this.display=display; this.pkg=pkg; this.hasNumber=hasNumber;
            this.phase=phase; this.callerName=callerName;
        }
    }

    // Only positive voice-session evidence from the ChatGPT app qualifies.
    // A generic ChatGPT notification or merely opening the app is insufficient.
    static boolean activeGptVoice() {
        MediaProbeNotificationService svc=connected;
        if(svc==null)return false;
        try {
            StatusBarNotification[] active=svc.getActiveNotifications();
            if(active==null)return false;
            for(StatusBarNotification item:active){
                if(item==null || !"com.openai.chatgpt".equals(item.getPackageName()) ||
                        item.getNotification()==null || !item.isOngoing())continue;
                Notification n=item.getNotification();
                if(Notification.CATEGORY_CALL.equals(n.category))return true;
                String label=(text(n.extras,Notification.EXTRA_TITLE)+" "+
                    text(n.extras,Notification.EXTRA_TEXT)+" "+
                    text(n.extras,Notification.EXTRA_BIG_TEXT)).toLowerCase(java.util.Locale.ROOT);
                if(label.contains("voice conversation") || label.contains("voice chat") ||
                    label.contains("voice mode") || label.contains("rozmowa głosowa") ||
                    label.contains("tryb głosowy") || label.contains("czat głosowy"))return true;
            }
        }catch(Exception ignored){}
        return false;
    }

    // Listen to Android/OEM/VoIP active call notifications without interfering with HFP.
    // A Bluetooth-connected state or normal music notification is not a call.
    static CallSnapshot activeCall(android.content.Context context) {
        MediaProbeNotificationService svc=connected;
        if(svc==null)return new CallSnapshot(false,"","",false,"","");
        try {
            StatusBarNotification[] active=svc.getActiveNotifications();
            if(active==null)return new CallSnapshot(false,"","",false,"","");
            CallSnapshot best=new CallSnapshot(false,"","",false,"","");
            for(StatusBarNotification item:active) {
                if(item==null || item.getNotification()==null ||
                        context.getPackageName().equals(item.getPackageName()) ||
                        "com.openai.chatgpt".equals(item.getPackageName()))continue;
                Notification n=item.getNotification();
                String title=text(n.extras,Notification.EXTRA_TITLE);
                String body=text(n.extras,Notification.EXTRA_TEXT);
                String sub=text(n.extras,Notification.EXTRA_SUB_TEXT);
                if(!CallNotificationPolicy.qualifies(n.category,item.isOngoing(),
                        n.fullScreenIntent!=null,title,body))continue;
                String label=CallNotificationPolicy.display(title,body,sub);
                boolean number=!PhoneUiDetector.firstNumber(label).isEmpty();
                String callerName=PhoneUiDetector.firstName(title,body,sub);
                CallSnapshot candidate=new CallSnapshot(true,label,item.getPackageName(),number,
                        CallDisplayPolicy.fromNotification(title,body,sub),callerName);
                if(!best.active || (!callerName.isEmpty() && best.callerName.isEmpty()) ||
                        (number&&!best.hasNumber && best.callerName.isEmpty()))best=candidate;
            }
            return best;
        }catch(Exception e) {
            context.getSharedPreferences("krupas_diag",0).edit()
                    .putString("call_notification_error",e.getClass().getSimpleName()).apply();
            return new CallSnapshot(false,"","",false,"","");
        }
    }

    static MediaBridgeService.MediaResult activeRadio(android.content.Context context) {
        MediaBridgeService.MediaResult out=new MediaBridgeService.MediaResult();
        MediaProbeNotificationService service=connected;
        if(service==null)return out;
        try {
            StatusBarNotification[] notifications=service.getActiveNotifications();
            if(notifications==null)return out;
            for(StatusBarNotification sbn:notifications) {
                Notification n=sbn.getNotification();
                if(!SourceRouter.isRadioPackage(sbn.getPackageName()) || n==null || !sbn.isOngoing())continue;
                out.radio=true;out.pkg=sbn.getPackageName();out.state="RADIO NOTIFICATION";
                out.title=SourceRouter.radioDisplay(text(n.extras,Notification.EXTRA_TITLE),
                    text(n.extras,Notification.EXTRA_TEXT),text(n.extras,Notification.EXTRA_BIG_TEXT),
                    text(n.extras,Notification.EXTRA_SUB_TEXT));
                if(!out.title.isEmpty())return out;
            }
        } catch(Exception e) {
            context.getSharedPreferences("krupas_diag",0).edit().putString("notification_error",e.toString()).apply();
        }
        return out;
    }

    // For versions of DAB-Z that expose metadata only through a foreground notification.
    static MediaBridgeService.MediaResult activeDab(android.content.Context context) {
        MediaBridgeService.MediaResult out = new MediaBridgeService.MediaResult();
        MediaProbeNotificationService service = connected;
        if (service == null) return out;
        try {
            StatusBarNotification[] active = service.getActiveNotifications();
            if (active == null) return out;
            for (StatusBarNotification sbn : active) {
                if (!SourceRouter.isDabPackage(sbn.getPackageName())) continue;
                Notification n = sbn.getNotification();
                if (n == null || !sbn.isOngoing()) continue;
                String title = SourceRouter.dabDisplay(
                        text(n.extras, Notification.EXTRA_TITLE),
                        text(n.extras, Notification.EXTRA_TEXT),
                        text(n.extras, Notification.EXTRA_BIG_TEXT),
                        text(n.extras, Notification.EXTRA_SUB_TEXT));
                if (title.isEmpty()) continue;
                out.dab = true;
                out.pkg = sbn.getPackageName();
                out.title = title;
                out.state = "DAB NOTIFICATION";
                return out;
            }
        } catch (Exception ex) {
            context.getSharedPreferences("krupas_diag",0).edit()
                    .putString("dab_notification_error",ex.toString()).apply();
        }
        return out;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return;
        if (!getPackageName().equals(sbn.getPackageName())) recoverBridgeFromEvent();
        Notification n = sbn.getNotification();
        Bundle e = n.extras;
        String title = text(e, Notification.EXTRA_TITLE);
        String text = text(e, Notification.EXTRA_TEXT);
        String sub = text(e, Notification.EXTRA_SUB_TEXT);
        String info = text(e, Notification.EXTRA_INFO_TEXT);

        // Music players on K706 do not always expose a MediaSession.
        // Save audio notifications as a bounded metadata fallback.
        String pkg=sbn.getPackageName();
        if(pkg!=null && !pkg.equals(getPackageName()) && !SourceRouter.isRadioPackage(pkg)
                && (SourceRouter.isAudioPackage(pkg) || Notification.CATEGORY_TRANSPORT.equals(n.category))) {
            String candidate=SourceRouter.mediaDisplay(title,text);
            String upper=title.toUpperCase(java.util.Locale.ROOT);
            if(!candidate.isEmpty() && !upper.equals("MUSIC") && !upper.equals("MUZYKA")
                    && !upper.equals("USB") && !upper.equals("MP3")) {
                getSharedPreferences("krupas_mp3_notification",MODE_PRIVATE).edit()
                        .putString("pkg",pkg).putString("title",candidate)
                        .putString("notification_key", sbn.getKey())
                        .putLong("seen",System.currentTimeMillis()).apply();
            }
        }
        MediaStateStore.save(
                this,
                "NOTIFICATION",
                sbn.getPackageName(),
                title,
                text,
                sub,
                "posted",
                "info=" + info + "; category=" + n.category
        );
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if(sbn==null)return;
        android.content.SharedPreferences p=getSharedPreferences("krupas_mp3_notification",MODE_PRIVATE);
        String key = p.getString("notification_key", null);
        boolean matches = key != null ? key.equals(sbn.getKey()) : sbn.getPackageName().equals(p.getString("pkg", ""));
        if (matches) {
            p.edit().remove("notification_key").remove("title").remove("seen").apply();
        }
    }

    private static String text(Bundle b, String key) {
        if (b == null) return "";
        CharSequence s = b.getCharSequence(key);
        return s == null ? "" : s.toString();
    }
}


