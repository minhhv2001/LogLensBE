package com.loglens.helper;

/**
 * Small notification captions; never include the exception or AI diagnosis in a banner.
 */
public final class NotificationText {
    private NotificationText() {
    }

    public static String title(String project, String environment, String severity, String analysisStatus) {
        return title(project, environment, severity, analysisStatus, false);
    }

    public static String title(String project, String environment, String severity, String analysisStatus,
            boolean recurring) {
        String level;
        switch (severity == null ? "UNKNOWN" : severity) {
            case "CRITICAL":
                level = "Nghiêm trọng";
                break;
            case "HIGH":
                level = "Cao";
                break;
            case "MEDIUM":
                level = "Trung bình";
                break;
            case "LOW":
                level = "Nhẹ";
                break;
            default:
                level = "DEAD".equals(analysisStatus) ? "Chưa có phân tích AI" : "SUCCEEDED".equals(
                        analysisStatus) ? "Chưa phân loại" : "Chờ phân loại";
        }
        return (recurring ? "Lỗi tái diễn · " : "") + level + " · " +
                (project == null || project.isEmpty() ? "Hệ thống" : project) +
                (environment == null || environment.isEmpty() ? "" : " · " + environment);
    }
}
