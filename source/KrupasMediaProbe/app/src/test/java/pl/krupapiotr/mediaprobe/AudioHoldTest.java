package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class AudioHoldTest {
 @Test public void holdAndRelease(){
  CallStatusTracker t=new CallStatusTracker();
  assertFalse(t.holdByAudio(true,true,false));
  assertTrue(t.update(1000,true,0));
  assertFalse(t.holdByAudio(true,true,true));
  for(long n=2000;n<=61000;n+=1000)
   assertTrue(t.update(n,t.holdByAudio(n<=30000,n>30000,false),0));
  assertFalse(t.update(62000,t.holdByAudio(true,false,false),62000));
  assertFalse(t.holdByAudio(true,false,false));
 }
 @Test public void lostAudioExpires(){
  CallStatusTracker t=new CallStatusTracker();
  assertTrue(t.update(1000,true,0));
  assertTrue(t.update(5000,t.holdByAudio(true,false,false),0));
  assertFalse(t.update(13000,t.holdByAudio(false,false,false),0));
 }
}
