package br.eriktails.abccar.relay;

import java.nio.charset.StandardCharsets;

import br.eriktails.abccar.core.Command;

/** Small text protocol used over the Wear OS Data Layer (phone side). */
public final class RelayProtocol {

    public static final String PATH_COMMAND = "/abccar/command";
    public static final String PATH_RESULT = "/abccar/result";
    public static final String PATH_STATUS = "/abccar/status";
    public static final String PATH_STATUS_REQUEST = "/abccar/status_request";

    public static final String RESULT_OK = "OK";
    public static final String RESULT_ERROR = "ERR";

    private static final String SEP = "|";
    private static final int MAX_ID_LENGTH = 80;
    private static final int MAX_MESSAGE_LENGTH = 180;

    private RelayProtocol() {
    }

    public static boolean isSupportedCommand(Command command) {
        return command != null && (command.isMemoryCommand() || command == Command.FULL_DOWN);
    }

    public static Command parseSupportedCommand(String name) {
        if (name == null || name.trim().isEmpty()) return null;
        try {
            Command command = Command.valueOf(name.trim());
            return isSupportedCommand(command) ? command : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Encodes {@code requestId|COMMAND}. */
    public static byte[] encodeCommand(String requestId, Command command) {
        String id = sanitizeId(requestId);
        if (id.isEmpty() || !isSupportedCommand(command)) return null;
        return (id + SEP + command.name()).getBytes(StandardCharsets.UTF_8);
    }

    /** Returns {requestId, commandName} or null when malformed/unsupported. */
    public static String[] decodeCommand(byte[] data) {
        if (data == null || data.length == 0 || data.length > 256) return null;
        String text = new String(data, StandardCharsets.UTF_8);
        int sep = text.indexOf('|');
        if (sep <= 0 || sep >= text.length() - 1) return null;
        String id = sanitizeId(text.substring(0, sep));
        String name = text.substring(sep + 1).trim();
        if (id.isEmpty() || name.isEmpty() || parseSupportedCommand(name) == null) return null;
        return new String[]{id, name};
    }

    public static byte[] encodeResult(String requestId, boolean ok, String message) {
        String id = sanitizeId(requestId);
        if (id.isEmpty()) return null;
        String msg = sanitizeMessage(message);
        return (id + SEP + (ok ? RESULT_OK : RESULT_ERROR) + SEP + msg)
                .getBytes(StandardCharsets.UTF_8);
    }

    /** Returns {requestId, OK|ERR, message} or null when malformed. */
    public static String[] decodeResult(byte[] data) {
        if (data == null || data.length == 0 || data.length > 512) return null;
        String text = new String(data, StandardCharsets.UTF_8);
        int first = text.indexOf('|');
        if (first <= 0) return null;
        int second = text.indexOf('|', first + 1);
        if (second < 0) return null;
        String id = sanitizeId(text.substring(0, first));
        String status = text.substring(first + 1, second).trim();
        String msg = text.substring(second + 1).trim();
        if (id.isEmpty()) return null;
        if (!RESULT_OK.equals(status) && !RESULT_ERROR.equals(status)) return null;
        return new String[]{id, status, msg};
    }

    public static byte[] encodeStatus(String stateName) {
        String state = stateName == null ? "UNKNOWN" : stateName.trim().toUpperCase(java.util.Locale.US);
        if (state.isEmpty() || state.length() > 32) state = "UNKNOWN";
        return state.getBytes(StandardCharsets.UTF_8);
    }

    public static String decodeStatus(byte[] data) {
        if (data == null || data.length == 0 || data.length > 64) return null;
        String state = new String(data, StandardCharsets.UTF_8).trim().toUpperCase(java.util.Locale.US);
        if (state.isEmpty()) return null;
        return state;
    }

    private static String sanitizeId(String raw) {
        if (raw == null) return "";
        String id = raw.replace("|", "").trim();
        if (id.length() > MAX_ID_LENGTH) id = id.substring(0, MAX_ID_LENGTH);
        return id;
    }

    private static String sanitizeMessage(String raw) {
        if (raw == null) return "";
        String msg = raw.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        if (msg.length() > MAX_MESSAGE_LENGTH) msg = msg.substring(0, MAX_MESSAGE_LENGTH);
        return msg;
    }
}
