package pl.krupapiotr.mediaprobe;

/** Keeps the last valid FM RDS text for the active station and prioritizes it. */
final class StationRdsRotator {
    private static final long RDS_MS = 10000L;
    private static final long CYCLE_MS = 20000L;
    private long startedAt = -1L;
    private String stationKey = "";
    private String stationName = "";
    private String lastRds = "";

    String select(long now, String key, String station, String rds) {
        final String name = station == null ? "" : station.trim();
        final String text = rds == null ? "" : rds.trim();
        final String keyNow = key == null ? "" : key;
        if (!keyNow.equals(stationKey)
                || (!name.isEmpty() && !stationName.isEmpty()
                    && !name.equalsIgnoreCase(stationName))
                || (startedAt >= 0L && now < startedAt)) {
            reset();
        }
        stationKey = keyNow;
        if (!name.isEmpty()) stationName = name;
        if (!text.isEmpty() && !text.equalsIgnoreCase(stationName)) {
            lastRds = text;
            if (startedAt < 0L) startedAt = now;
        }
        if (lastRds.isEmpty() || lastRds.equalsIgnoreCase(stationName)) return stationName;
        if (stationName.isEmpty()) return lastRds;
        return (now - startedAt) % CYCLE_MS < RDS_MS ? lastRds : stationName;
    }

    void expireRds() {
        lastRds = "";
        startedAt = -1L;
    }

    void reset() {
        startedAt = -1L;
        stationKey = "";
        stationName = "";
        lastRds = "";
    }
}
