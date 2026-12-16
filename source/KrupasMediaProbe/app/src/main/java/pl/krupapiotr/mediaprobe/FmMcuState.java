package pl.krupapiotr.mediaprobe;

import java.util.Locale;

/** Passive decoder, calibrated against the user's K706 2026-12-16 trace.
 * B3 low bits: AF/TA setting; B5 PTY associated with the latest B1 frequency.
 * B0 and B4 raw fields deliberately not interpreted as stereo/LOC/TP. */
final class FmMcuState {
    private int settings=-1, dial=-1, pty=-1, rawB0=-1, rawB4=-1;
    private static final String[] PTY={"","NEWS","AFFAIRS","INFO","SPORT","EDUC","DRAMA","CULTURE","SCIENCE","VARIED","POP","ROCK","EASY","LIGHT","CLASSIC","OTHER","WEATHER","FINANCE","CHILD","SOCIAL","RELIGION","PHONEIN","TRAVEL","LEISURE","JAZZ","COUNTRY","NATION","OLDIES","FOLK","DOC","TEST","ALARM"};
    private static int u(byte b){return b&255;}
    void accept(byte[] a){
        if(a==null || a.length<2)return;
        switch(u(a[0])){
            case 0xB0: if(a.length==2)rawB0=u(a[1]);break;
            case 0xB1:
                if(a.length>=5){
                    int next=(u(a[3])<<8)|u(a[4]);
                    if(next<8750||next>10800)next=-1;
                    if(next!=dial){pty=-1;rawB4=-1;dial=next;}
                }
                break;
            case 0xB3:
                // Observed 0C/0D/0E; 0F is the combined bit pattern.
                // Unknown high bits are not decoded as known settings.
                if(a.length==2)settings=(u(a[1])&0xFC)==0x0C?u(a[1])&3:-1;
                break;
            case 0xB4:
                if(a.length==2){rawB4=u(a[1]);if(rawB4==0)pty=-1;}
                break;
            case 0xB5:
                if(a.length==3 && dial>=0){
                    int n=(u(a[1])<<8)|u(a[2]);
                    pty=n>=0&&n<=31?n:-1;
                }
                break;
            default: break;
        }
    }
    private boolean matches(String freq){
        try {
            int f=(int)Math.round(Double.parseDouble(freq.replace(',','.'))*100);
            return dial>=8750 && Math.abs(f-dial)<=5;
        }catch(RuntimeException e){return false;}
    }
    String suffix(String freq){
        StringBuilder b=new StringBuilder();
        if(settings>=0){
            if((settings&1)!=0)b.append("AF");
            if((settings&2)!=0){if(b.length()>0)b.append(' ');b.append("TA");}
        }
        if(matches(freq)&&pty>0){
            String token=PTY[pty];
            if(b.length()>0)b.append(' ');
            b.append(token);
        }
        return b.toString();
    }
    String summary(String freq){
        return "AF="+(settings<0?"?":(settings&1)!=0?"ON":"OFF")
            +" / TA="+(settings<0?"?":(settings&2)!=0?"ON":"OFF")
            +" / MCU FREQ="+(dial<0?"?":String.format(Locale.ROOT,"%.2f",dial/100.0))
            +" / PTY="+(!matches(freq)||pty<0?"?":pty+" "+PTY[pty])
            +" / B0="+hex(rawB0)+" / B4="+hex(rawB4)
            +" / ST,LOC,TP=NIEROZSTRZYGNIETE";
    }
    private static String hex(int n){return n<0?"?":String.format(Locale.ROOT,"%02X",n);}
}
