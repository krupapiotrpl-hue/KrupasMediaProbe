package pl.krupapiotr.mediaprobe;

/** A new wake epoch must not mistake old saved UI samples for fresh observations. */
final class StartupFreshness {
    private long wall;
    private long elapsed = -1L;
    boolean begin(long nowWall, long nowElapsed) {
        if (elapsed >= 0 && nowElapsed >= elapsed && nowElapsed-elapsed < 2000L) return false;
        wall=nowWall; elapsed=nowElapsed; return true;
    }
    long sinceWall(){return wall;}
    boolean accepts(long stamp, long nowWall){
        return stamp>0 && stamp>=wall && stamp<=nowWall;
    }
    static String radioLabel(String mediaPkg,String uiPkg,boolean visible,String ui,String snapshot){
        boolean same=mediaPkg.equals(uiPkg);
        // An empty visible NavRadio label can be intentional during a retune.
        // Session metadata has no frequency and can still describe the old station.
        if (same && visible && (!ui.isEmpty() || SourceRouter.isNavRadioPackage(uiPkg))) return ui;
        if(!snapshot.isEmpty())return snapshot;
        return same ? ui : "";
    }
    String status(long now,String source,String title,String state,boolean ui,boolean ble){
        return "wiek="+Math.max(0L,now-wall)+"ms / "+source+" / "+state+
            " / "+(title.isEmpty()?"BRAK TYTULU":"TYTUL="+title)+
            " / UI po starcie="+ui+" / BLE="+ble+
            " / snapshot nie potwierdza sam aktualnosci RDS ani odbioru przez ESP";
    }
}
