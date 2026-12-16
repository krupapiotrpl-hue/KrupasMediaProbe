package pl.krupapiotr.mediaprobe;

import org.junit.Test;
import static org.junit.Assert.*;

public class FmIndicatorPolicyTest {
    @Test public void navAudioRequiresExplicitAndCurrentState() {
        FmIndicatorPolicy f=new FmIndicatorPolicy();
        f.observe("ST",false,false,false);
        assertEquals("",f.confirmedAudioMode());
        f.observe("ST",true,false,false);
        assertEquals("",f.confirmedAudioMode());
        f.observe("ST",true,true,false);
        assertEquals("STEREO",f.confirmedAudioMode());
        f.observe("MONO",true,true,false);
        assertEquals("",f.confirmedAudioMode());
        String pkg="com.navimods.radio";
        assertEquals("STEREO",FmIndicatorPolicy.currentNavAudio(2000,1000,true,pkg,"102.2",pkg,"102.2","STEREO"));
        assertEquals("",FmIndicatorPolicy.currentNavAudio(2000,1000,true,pkg,"101.1",pkg,"102.2","STEREO"));
        assertEquals("",FmIndicatorPolicy.currentNavAudio(7000,1000,true,pkg,"102.2",pkg,"102.2","STEREO"));
        assertEquals("STEREO",FmIndicatorPolicy.currentNavAudio(2000,1000,false,pkg,"102.2",pkg,"102.2","STEREO"));
        assertEquals("STEREO",FmIndicatorPolicy.currentNavAudio(70000,1000,false,pkg,"102.2",pkg,"102.2","STEREO"));
        assertEquals("",FmIndicatorPolicy.currentNavAudio(122000,1000,false,pkg,"102.2",pkg,"102.2","STEREO"));
        assertEquals("",FmIndicatorPolicy.currentNavAudio(2000,1000,false,pkg,"101.1",pkg,"102.2","STEREO"));
        assertEquals("",FmIndicatorPolicy.currentNavAudio(2000,1000,true,"com.oem.radio","102.2","com.oem.radio","102.2","STEREO"));
        assertEquals("DX POP STEREO",FmIndicatorPolicy.appendAudio("DX POP","STEREO",17));
        assertEquals("DX POP MONO",FmIndicatorPolicy.appendAudio("DX POP","MONO",17));
        assertEquals("STEREO",FmIndicatorPolicy.appendAudio("","STEREO",17));
        assertEquals("AF TA LOC STEREO",FmIndicatorPolicy.appendAudio("AF TA LOC RELIGION","STEREO",17));
        assertEquals("AF TA LOC MONO",FmIndicatorPolicy.appendAudio("AF TA LOC RELIGION","MONO",17));
        assertEquals("DX POP",FmIndicatorPolicy.appendAudio("DX POP","",17));
        assertEquals("AF TA LOC RELIGION STEREO",FmIndicatorPolicy.appendAudio("AF TA LOC RELIGION","STEREO",179));
        assertEquals("AF TA LOC RELIGION MONO",FmIndicatorPolicy.appendAudio("AF TA LOC RELIGION","MONO",179));
    }
    @Test public void visibleTextIsUnconfirmed() {
        FmIndicatorPolicy f=new FmIndicatorPolicy();
        for(String x : new String[]{"ST","TA","AF","LOC"}) f.observe(x,false,false,false);
        assertEquals("ST? TA? AF? LOC?", f.text());
    }
    @Test public void checkedAndUncheckedAreDistinguished() {
        FmIndicatorPolicy f=new FmIndicatorPolicy();
        f.observe("ST",false,false,true);
        f.observe("TA",false,false,false);
        f.observe("TA",true,false,false);
        f.observe("AF",true,true,false);
        assertEquals("ST AF",f.text());
    }
    @Test public void oldOrDifferentStationStatusIsRejected() {
        assertEquals("ST?", FmIndicatorPolicy.current(2000,1000,"radio","107.0","radio","107.0","ST?"));
        assertEquals("", FmIndicatorPolicy.current(2000,1000,"radio","106.1","radio","107.0","ST?"));
        assertEquals("", FmIndicatorPolicy.current(50000,1000,"radio","107.0","radio","107.0","ST?"));
    }
    @Test public void audioModesAndPayloadLength() {
        FmIndicatorPolicy f=new FmIndicatorPolicy();
        f.observe("ST",false,false,false);
        f.observe("MONO",true,true,false);
        for(String x:new String[]{"TA","TP","AF","LOC","PTY"})f.observe(x,false,false,false);
        assertTrue(f.text().startsWith("MONO"));
        assertTrue(f.text().length()<=17);
        assertFalse(f.text().contains("ST?"));
    }
}
