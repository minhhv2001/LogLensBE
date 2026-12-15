package com.loglens.util;

/**
 * Immutable spike snapshot inside the existing unique notification key; no JSON in the note text.
 */
public final class SpikeAlertKey {
    private SpikeAlertKey() {
    }

    public static final class Info {
        public final long logId, at, count;
        public final int windowSeconds;

        Info(long logId, long at, long count, int windowSeconds) {
            this.logId = logId;
            this.at = at;
            this.count = count;
            this.windowSeconds = windowSeconds;
        }
    }

    public static String of(long logId, long at, long count, int seconds) {
        return "spike:" + logId + ":" + at + ":" + count + ":" + seconds;
    }

    public static Info parse(String key) {
        if (key == null || !key.startsWith("spike:")) return null;
        try {
            String[] p = key.split(":", -1);
            if (p.length != 5) return null;
            long id = Long.parseLong(p[1]), at = Long.parseLong(p[2]), count = Long.parseLong(p[3]);
            int seconds = Integer.parseInt(p[4]);
            return id > 0 && at > 0 && count >= 2 && seconds > 0 && seconds <= 86400 ? new Info(id, at, count,
                    seconds) : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }
}
