package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class FmMcuStateTest {
    private static byte[] b(int... data){byte[] a=new byte[data.length];for(int i=0;i<a.length;i++)a[i]=(byte)data[i];return a;}
    @Test public void flagsFromObservedFrames(){
        FmMcuState s=new FmMcuState();
        assertEquals("",s.suffix("107.0"));
        s.accept(b(0xB3,0x0D));assertEquals("AF",s.suffix("107.0"));
        s.accept(b(0xB3,0x0E));assertEquals("TA",s.suffix("107.0"));
        s.accept(b(0xB3,0x0F));assertEquals("AF TA",s.suffix("107.0"));
        s.accept(b(0xB3,0x0C));assertEquals("",s.suffix("107.0"));
        s.accept(b(0xB3,0x0D,0x45));assertEquals("",s.suffix("107.0"));
    }
    @Test public void ptyTracksTunedFrequency(){
        FmMcuState s=new FmMcuState();
        s.accept(b(0xB1,2,6,0x2A,8));s.accept(b(0xB5,0,13));
        assertEquals("LIGHT",s.suffix("107.6"));
        assertEquals("",s.suffix("107.0"));
        s.accept(b(0xB4,0));assertEquals("",s.suffix("107.6"));
        s.accept(b(0xB5,0,13));s.accept(b(0xB1,2,5,0x29,0xCC));
        assertEquals("",s.suffix("107.0"));
    }
    @Test public void cachedPtyOnlyAfterRdsReturns(){
        FmMcuState s=new FmMcuState();
        s.accept(b(0xB1,2,6,0x2A,8));s.accept(b(0xB5,0,13));
        s.accept(b(0xB1,2,5,0x29,0xCC));
        s.accept(b(0xB1,2,6,0x2A,8));
        assertEquals("",s.suffix("107.6"));
        s.accept(b(0xB4,5));assertEquals("LIGHT",s.suffix("107.6"));
        s.accept(b(0xB4,0));assertEquals("",s.suffix("107.6"));
    }
    @Test public void locBitAndNoFalseStereoOrTp(){
        FmMcuState s=new FmMcuState();
        s.accept(b(0xB0,0x60));s.accept(b(0xB4,5));
        assertEquals("LOC",s.suffix("107.0"));
        s.accept(b(0xB0,0x50));assertEquals("DX",s.suffix("107.0"));
        s.accept(b(0xB0,0x70));assertEquals("LOC",s.suffix("107.0"));
    }
}
