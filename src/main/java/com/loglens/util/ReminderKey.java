package com.loglens.util;

/**
 * Frozen reminder stage and age using the existing notification deduplication key.
 */
public final class ReminderKey {
    private ReminderKey() {
    }

    public static final class Info {
        public final long logId, at, since;
        public final String reason;

        Info(long logId, long at, String reason, long since) {
            this.logId = logId;
            this.at = at;
            this.reason = reason;
            this.since = since;
        }
    }

    public static String of(long id, long at, String reason, long since) {
        return "reminder:" + id + ":" + at + ":" + reason + ":" + since;
    }

    public static String stagePattern(long id, String reason, long since) {
        if (id <= 0 || since <= 0 || !("UNCLAIMED".equals(reason) || "IN_PROGRESS".equals(reason)))
            throw new IllegalArgumentException("Invalid reminder stage");
        return "reminder:" + id + ":%:" + reason + ":" + since;
    }

    public static Info parse(String key) {
        if (key == null || !key.startsWith("reminder:")) return null;
        try {
            String[] p = key.split(":", -1);
            if (p.length != 5) return null;
            long id = Long.parseLong(p[1]), at = Long.parseLong(p[2]), since = Long.parseLong(p[4]);
            return id > 0 && since > 0 && at >= since &&
                    ("UNCLAIMED".equals(p[3]) || "IN_PROGRESS".equals(p[3])) ? new Info(id, at, p[3], since) : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    public static String prefix(Info info) {
        return info == null ? "" : "UNCLAIMED".equals(info.reason) ? "Nhắc nhận xử lý · " : "Nhắc hoàn thành · ";
    }
}
