package br.eriktails.abccar.watch;

import java.nio.charset.StandardCharsets;

import br.eriktails.abccar.watch.core.Command;

/** Text messages exchanged with the phone app over the Wear OS Data Layer. */
public final class WatchRelayProtocol {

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

    private WatchRelayProtocol() {
    }

    public static byte[] encodeCommand(String requestId, Command command) {
        String id = sanitizeId(requestId);
        if (id.isEmpty() || !WatchConfig.isSupportedCommand(command)) return null;
        return (id + SEP + command.name()).getBytes(StandardCharsets.UTF_8);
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

    public static byte[] encodeStatusRequest() {
        return new byte[0];
    }

    public static String decodeStatus(byte[] data) {
        if (data == null || data.length == 0 || data.length > 64) return null;
        String state = new String(data, StandardCharsets.UTF_8).trim().toUpperCase(java.util.Locale.US);
        if (state.isEmpty()) return null;
        return state;
    }

    /** Encodes {@code START|clientId|leaseMs}, {@code RENEW|clientId|leaseMs} or {@code END|clientId|0}. */
    public static byte[] encodeSession(String action, String clientId, long leaseMs) {
        if (action == null || clientId == null) return null;
        String act = action.trim().toUpperCase(java.util.Locale.US);
        if (!SESSION_START.equals(act) && !SESSION_RENEW.equals(act) && !SESSION_END.equals(act)) {
            return null;
        }
        String client = sanitizeClientId(clientId);
        if (client.isEmpty()) return null;
        long lease = SESSION_END.equals(act) ? 0L : Math.max(0L, leaseMs);
        if (!SESSION_END.equals(act) && lease <= 0L) return null;
        return (act + SEP + client + SEP + lease).getBytes(StandardCharsets.UTF_8);
    }

    private static String sanitizeClientId(String raw) {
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
}
