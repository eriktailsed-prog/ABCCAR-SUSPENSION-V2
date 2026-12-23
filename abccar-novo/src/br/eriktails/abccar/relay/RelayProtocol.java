package br.eriktails.abccar.relay;

import java.nio.charset.StandardCharsets;

import br.eriktails.abccar.core.Command;

/** Small text protocol used over the Wear OS Data Layer (phone side). */
public final class RelayProtocol {

    public static final String PATH_COMMAND = "/abccar/command";
    public static final String PATH_RESULT = "/abccar/result";
    public static final String PATH_STATUS = "/abccar/status";
    public static final String PATH_STATUS_REQUEST = "/abccar/status_request";
    public static final String PATH_SESSION = "/abccar/session";

    public static final String RESULT_OK = "OK";
    public static final String RESULT_ERROR = "ERR";

    public static final String SESSION_START = "START";
    public static final String SESSION_RENEW = "RENEW";
    public static final String SESSION_END = "END";

    private static final String SEP = "|";
    private static final int MAX_ID_LENGTH = 80;
    private static final int MAX_MESSAGE_LENGTH = 180;
    private static final int MAX_CLIENT_LENGTH = 40;
    private static final int MAX_SESSION_PAYLOAD = 128;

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

    /** Encodes {@code START|clientId|leaseMs}, {@code RENEW|clientId|leaseMs} or {@code END|clientId|0}. */
    public static byte[] encodeSession(String action, String clientId, long leaseMs) {
        String act = sanitizeSessionAction(action);
        String client = sanitizeClientId(clientId);
        if (act == null || client.isEmpty()) return null;
        long lease = SESSION_END.equals(act) ? 0L : Math.max(0L, leaseMs);
        if (!SESSION_END.equals(act) && lease <= 0L) return null;
        return (act + SEP + client + SEP + lease).getBytes(StandardCharsets.UTF_8);
    }

    /** Returns {action, clientId, leaseMs} or null when malformed. */
    public static String[] decodeSession(byte[] data) {
        if (data == null || data.length == 0 || data.length > MAX_SESSION_PAYLOAD) return null;
        String text = new String(data, StandardCharsets.UTF_8).trim();
        int first = text.indexOf('|');
        if (first <= 0) return null;
        int second = text.indexOf('|', first + 1);
        if (second <= first + 1 || second >= text.length() - 1) return null;
        String action = sanitizeSessionAction(text.substring(0, first));
        String client = sanitizeClientId(text.substring(first + 1, second));
        String leaseText = text.substring(second + 1).trim();
        if (action == null || client.isEmpty() || leaseText.isEmpty()) return null;
        long lease;
        try {
            lease = Long.parseLong(leaseText);
        } catch (NumberFormatException e) {
            return null;
        }
        if (lease < 0L) return null;
        if (!SESSION_END.equals(action) && lease <= 0L) return null;
        return new String[]{action, client, String.valueOf(lease)};
    }

    private static String sanitizeSessionAction(String raw) {
        if (raw == null) return null;
        String action = raw.trim().toUpperCase(java.util.Locale.US);
        if (SESSION_START.equals(action) || SESSION_RENEW.equals(action) || SESSION_END.equals(action)) {
            return action;
        }
        return null;
    }

    private static String sanitizeClientId(String raw) {
        if (raw == null) return "";
        String id = raw.replace("|", "").trim();
        if (id.length() > MAX_CLIENT_LENGTH) id = id.substring(0, MAX_CLIENT_LENGTH);
        return id;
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
