package com.mikkytrionze.churchmanagement.member.api;

import java.util.List;

/** Builds the flat JSON detail envelope for queue-view audit rows. */
final class QueueAuditDetail {

    private QueueAuditDetail() {
    }

    static String of(List<String> roles, Long churchId, String state, String from,
            String to, int page, int size, String correlation) {
        StringBuilder flat = new StringBuilder(192);
        flat.append("{\"roles\":[");
        for (int i = 0; i < roles.size(); i++) {
            if (i > 0) {
                flat.append(',');
            }
            flat.append('"').append(escape(roles.get(i))).append('"');
        }
        flat.append("],\"scope\":\"church:").append(churchId).append('"');
        flat.append(",\"state\":").append(text(state));
        flat.append(",\"from\":").append(text(from));
        flat.append(",\"to\":").append(text(to));
        flat.append(",\"page\":").append(page).append(",\"size\":").append(size);
        flat.append(",\"correlationId\":\"").append(escape(correlation)).append("\"}");
        return flat.toString();
    }

    private static String text(String raw) {
        if (raw == null) {
            return "null";
        }
        return "\"" + escape(raw) + "\"";
    }

    private static String escape(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
