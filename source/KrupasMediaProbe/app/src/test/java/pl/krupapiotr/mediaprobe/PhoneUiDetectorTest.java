package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class PhoneUiDetectorTest {
    @Test public void activeHfpShowsNumberWithoutLeakingToDiagnostics() {
        PhoneUiDetector.Result r=PhoneUiDetector.detect("com.syu.bt",
                Arrays.asList("Jan","+48 501 234 567","00:31","End call"));
        assertTrue(r.active);assertEquals("+48 501 234 567",r.display);
        assertFalse(r.diagnostic.contains("501 234 567"));
    }
    @Test public void extractsContactNameOnlyFromActiveCallWindow() {
        PhoneUiDetector.Result active=PhoneUiDetector.detect("com.syu.bt",
                Arrays.asList("Jan Kowalski","+48 501 234 567","00:31","End call"));
        assertTrue(active.active);
        assertEquals("Jan Kowalski",active.callerName);
        assertEquals("+48 501 234 567",active.display);
        assertFalse(active.diagnostic.contains("Jan Kowalski"));
        PhoneUiDetector.Result idle=PhoneUiDetector.detect("com.syu.bt",
                Arrays.asList("Jan Kowalski","+48 501 234 567"));
        assertFalse(idle.active);
        assertEquals("",idle.callerName);
    }

    @Test public void numberPriorityAcrossCallObservers() {
        assertEquals("+48 501 234 567", PhoneUiDetector.firstNumber(
                "ROZMOWA", "Polaczenie", "Telefon: +48 501 234 567"));
        assertEquals("501234567", PhoneUiDetector.firstNumber(
                "ROZMOWA", "501234567", "510111222"));
        assertEquals("", PhoneUiDetector.firstNumber(
                "ROZMOWA", "00:31", "Numer prywatny"));
    }

    @Test public void outgoingOemCallWithoutAccessibleHangup() {
        PhoneUiDetector.Result r=PhoneUiDetector.detect("com.qf.bluetooth",
                Arrays.asList("Wybieranie: +48 501 234 567","Anna Kowalska"));
        assertTrue(r.active);
        assertEquals(CallDisplayPolicy.DIALING,r.phase);
        assertEquals("+48 501 234 567",r.display);
        assertEquals("Anna Kowalska",r.callerName);
        assertFalse(r.diagnostic.contains("501 234 567"));
        assertFalse(PhoneUiDetector.detect("com.android.dialer",
                Arrays.asList("Wybieranie","Kontakty")).active);
    }

    @Test public void embeddedNumberWithoutFakeViewId() {
        assertEquals("+48 501 234 567",
                PhoneUiDetector.firstNumber("Wybieranie: +48 501 234 567"));
        assertEquals("",PhoneUiDetector.firstNumber("com.qf.bluetooth:id/tel_501234567"));
        assertEquals("",PhoneUiDetector.firstNumber("11:38"));
    }
    @Test public void incomingWithoutNumber() {
        PhoneUiDetector.Result r=PhoneUiDetector.detect("com.tw.bt",
                Arrays.asList("Incoming call","Answer call","Reject call"));
        assertTrue(r.active);assertEquals("ROZMOWA",r.display);
    }
    @Test public void doesNotConfuseDialerWithConversation() {
        assertFalse(PhoneUiDetector.detect("com.android.dialer",
                Arrays.asList("Contacts","Call history","00:13")).active);
        assertFalse(PhoneUiDetector.detect("com.google.android.youtube",
                Arrays.asList("End call","00:31")).active);
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("End call")).active);
        assertTrue(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("End call","00:31")).active);
    }
    @Test public void unknownVendorPackageNeedsStrongCallEvidence() {
        PhoneUiDetector.Result yes=PhoneUiDetector.detect("com.vendor.proprietary",
                Arrays.asList("End call","+48 501 234 567","00:31"));
        assertTrue(yes.active);assertEquals("+48 501 234 567",yes.display);
        assertFalse(yes.diagnostic.contains("501 234 567"));
        assertFalse(PhoneUiDetector.detect("com.vendor.proprietary",
                Arrays.asList("End call")).active);
        assertFalse(PhoneUiDetector.detect("com.vendor.proprietary",
                Arrays.asList("00:31","+48 501 234 567")).active);
        assertFalse(PhoneUiDetector.detect("pl.krupapiotr.mediaprobe",
                Arrays.asList("End call","+48 501 234 567","00:31")).active);
    }
    @Test public void k706SystemUiCallMarkersAndPanel() {
        assertTrue(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("Piotr K","wybiera...")).active);
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("Piotr K","SystemUI","15:49"),true).active);
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("Piotr K","SystemUI","15:49"),false).active);
        assertFalse(PhoneUiDetector.detect("com.google.android.youtube",
                Arrays.asList("Playing video","15:49"),true).active);
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("połączenie zakończone","15:49"),true).active);
    }

    @Test public void polishLabel() {
        assertTrue(PhoneUiDetector.detect("com.wits.ksw.bt",
                Arrays.asList("Zakończ połączenie","01:20")).active);
    }
    @Test public void k706PolaczenieAndNumberWithoutHangupLabel() {
        for(String pkg:Arrays.asList("com.qf.bluetooth","com.android.systemui")){
            PhoneUiDetector.Result r=PhoneUiDetector.detect(pkg,
                    Arrays.asList("Połączenie","+48 501 234 567","com.qf.bluetooth:id/ic_phone"),true);
            assertTrue(r.active);
            assertEquals("+48 501 234 567",r.display);
            assertFalse(r.diagnostic.contains("501 234 567"));
        }
    }
    @Test public void noFalseCallsFromGeometryClockOrBluetoothPairing() {
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("Bluetooth połączony","15:49"),true).active);
        assertFalse(PhoneUiDetector.detect("com.qf.bluetooth",
                Arrays.asList("Kontakty","501234567"),true).active);
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("Połączenie","15:49"),true).active);
        assertFalse(PhoneUiDetector.detect("com.openai.chatgpt",
                Arrays.asList("Połączenie","501234567"),false).active);
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("Połączenie zakończone","501234567","Połączenie"),true).active);
    }
    @Test public void qfResourceIdsProvideCorroboration() {
        assertTrue(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("501234567","com.android.systemui:id/iv_call_icon"),true).active);
        assertFalse(PhoneUiDetector.detect("com.android.systemui",
                Arrays.asList("501234567","com.android.systemui:id/iv_call_icon"),false).active);
    }
    @Test public void actualPositiveSignalSurvivesBriefWindowLossButNotHangup() {
        assertTrue(PhoneUiDetector.freshPositive(4999,1000,0));
        assertFalse(PhoneUiDetector.freshPositive(5001,1000,0));
        assertFalse(PhoneUiDetector.freshPositive(2000,1000,1500));
        assertFalse(PhoneUiDetector.freshPositive(2000,0,0));
        assertTrue(PhoneUiDetector.freshPositive(3000,2900,1500));
    }
}

