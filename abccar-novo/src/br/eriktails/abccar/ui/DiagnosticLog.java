package br.eriktails.abccar.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the real local diagnostics log written by {@code core.Diag} into
 * event rows for the redesigned Diagnostics screen. Pure Java so it can be
 * verified by offline tests without Android or BLE.
 *
 * <p>Sensitive values (Bluetooth addresses and identifier fields) are redacted
 * before any event text is exposed to the UI, clipboard or share intent.</p>
 */
public final class DiagnosticLog {

    public enum Category { CONNECTION, COMMAND, ERROR, OTHER }

    public static final String FILTER_ALL = "todos";
    public static final String FILTER_CONNECTION = "conexao";
    public static final String FILTER_COMMAND = "comando";
    public static final String FILTER_ERROR = "erro";

    public static final class Event {
        public final String key;
        public final String date;
        public final String time;
        public final String level;
        public final String scope;
        public final String message;
        public final String detail;
        public final Category category;

        Event(String key, String date, String time, String level, String scope,
              String message, String detail, Category category) {
            this.key = key;
            this.date = date;
            this.time = time;
            this.level = level;
            this.scope = scope;
            this.message = message;
            this.detail = detail;
            this.category = category;
        }
    }

    private static final Pattern ENTRY = Pattern.compile(
            "^(\\d{4}-\\d{2}-\\d{2})[ T](\\d{2}:\\d{2}:\\d{2})(?:\\.(\\d{1,3}))?\\s+([A-Za-z])/([^:]+):\\s?(.*)$");
    private static final Pattern MAC = Pattern.compile(
            "(?i)(?<![0-9a-f])(?:[0-9a-f]{2}:){5}[0-9a-f]{2}(?![0-9a-f])");
    private static final Pattern IDENTIFIER = Pattern.compile(
            "(?i)((?:device_)?identifier\\s*[=:]\\s*)([^\\s,;]+)");

    private DiagnosticLog() {
    }

    /** Masks Bluetooth addresses and identifier fields before display/export. */
    public static String redact(String text) {
        if (text == null) return "";
        String out = MAC.matcher(text).replaceAll("[endereço omitido]");
        out = IDENTIFIER.matcher(out).replaceAll("$1[omitido]");
        return out;
    }

    /** Parses log lines in chronological order (the order they appear in the file). */
    public static List<Event> parse(String rawText) {
        List<Event> events = new ArrayList<>();
        if (rawText == null || rawText.isEmpty()) return events;
        String trimmed = rawText.trim();
        if (trimmed.startsWith("(sem registros de diagnóstico")
                || trimmed.startsWith("(sem contexto")
                || trimmed.startsWith("(falha ao ler diagnóstico")) {
            return events;
        }

        String[] lines = rawText.replace("\r", "").split("\n", -1);
        String date = "";
        String time = "";
        String level = "";
        String scope = "";
        String message = "";
        StringBuilder detail = null;

        for (String line : lines) {
            if (line == null) continue;
            Matcher m = ENTRY.matcher(line);
            if (m.matches()) {
                if (detail != null) {
                    events.add(buildEvent(date, time, level, scope, message, detail.toString()));
                }
                date = m.group(1);
                time = m.group(2);
                level = m.group(4);
                scope = m.group(5).trim();
                message = m.group(6) == null ? "" : m.group(6);
                detail = new StringBuilder(line);
            } else if (line.trim().isEmpty()) {
                // Ignore blank separator lines.
            } else if (detail != null) {
                // Stack trace/continuation lines belong to the previous event.
                detail.append('\n').append(line);
            } else {
                // Orphan local line: preserve it as an "other" event without inventing a timestamp.
                date = "";
                time = "";
                level = "I";
                scope = "LOG";
                message = line.trim();
                detail = new StringBuilder(line);
            }
        }
        if (detail != null) {
            events.add(buildEvent(date, time, level, scope, message, detail.toString()));
        }
        return events;
    }

    private static Event buildEvent(String date, String time, String level,
                                    String scope, String message, String rawDetail) {
        String safeMessage = redact(message);
        String safeDetail = redact(rawDetail);
        Category category = categorize(level, scope, message);
        String key = date + "|" + time + "|" + scope + "|" + safeDetail.hashCode();
        return new Event(key, date, time, level, scope, safeMessage, safeDetail, category);
    }

    private static Category categorize(String level, String scope, String message) {
        String lv = level == null ? "" : level.trim().toUpperCase(Locale.ROOT);
        String sc = scope == null ? "" : scope.trim().toUpperCase(Locale.ROOT);
        String msg = message == null ? "" : message.toLowerCase(Locale.ROOT);

        if (lv.equals("E") || lv.equals("W") || containsAny(msg,
                "erro", "falha", "falhou", "negad", "perdid", "timeout", "sem resposta",
                "inválid", "invalid", "abortad", "rejeitad", "recusad", "exceção", "excecao",
                "exception", "estado=error", "state=error")) {
            return Category.ERROR;
        }
        if (sc.equals("CMD") || sc.equals("WATCH") || sc.equals("WIDGET") || sc.equals("VOICE")) {
            return Category.COMMAND;
        }
        if (sc.equals("BLE") || sc.equals("GATT") || sc.equals("MAIN") || sc.equals("RELAY")
                || sc.equals("SCAN") || sc.equals("SYNC") || sc.equals("DISCOVER")) {
            return Category.CONNECTION;
        }
        if (sc.equals("SETTINGS") && containsAny(msg,
                "comunica", "conect", "bluetooth", "permiss", "sincron")) {
            return Category.CONNECTION;
        }
        return Category.OTHER;
    }

    private static boolean containsAny(String text, String... needles) {
        for (String needle : needles) {
            if (text.contains(needle)) return true;
        }
        return false;
    }

    /** Returns events matching the UI filter id (todos/conexao/comando/erro). */
    public static List<Event> filter(List<Event> events, String filterId) {
        List<Event> out = new ArrayList<>();
        if (events == null) return out;
        Category wanted = null;
        if (FILTER_CONNECTION.equals(filterId)) wanted = Category.CONNECTION;
        else if (FILTER_COMMAND.equals(filterId)) wanted = Category.COMMAND;
        else if (FILTER_ERROR.equals(filterId)) wanted = Category.ERROR;
        for (Event event : events) {
            if (event == null) continue;
            if (wanted == null || event.category == wanted) out.add(event);
        }
        return out;
    }
}
