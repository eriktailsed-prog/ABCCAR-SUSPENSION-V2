package br.eriktails.abccar.relay;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Normalizes connection state transitions before they are sent to the watch
 * and suppresses duplicate/transient status messages. Pure Java for offline tests.
 */
public final class RelayStatusCoalescer {

    public static final String UNKNOWN = "UNKNOWN";
    public static final String READY = "READY";
    public static final String CONNECTING = "CONNECTING";
    public static final String DISCONNECTED = "DISCONNECTED";
    public static final String ERROR = "ERROR";
    public static final String BLUETOOTH_OFF = "BLUETOOTH_OFF";
    public static final String NO_PERMISSION = "NO_PERMISSION";

    private final Map<String, String> lastSentByNode = new HashMap<>();

    public static String normalize(String rawState) {
        if (rawState == null) return UNKNOWN;
        String state = rawState.trim().toUpperCase(Locale.US);
        if (state.isEmpty()) return UNKNOWN;
        if (CONNECTING.equals(state) || "DISCOVERING".equals(state) || "SCANNING".equals(state)) {
            return CONNECTING;
        }
        if (READY.equals(state) || DISCONNECTED.equals(state) || ERROR.equals(state)
                || BLUETOOTH_OFF.equals(state) || NO_PERMISSION.equals(state)) {
            return state;
        }
        return UNKNOWN;
    }

    /**
     * Coalesces transient states of an active demand session. While retries are
     * pending a failure stays CONNECTING instead of flapping ERROR/CONNECTING;
     * only when retries are exhausted does ERROR get emitted.
     */
    public static String effectiveState(String rawState, boolean demandActive,
                                        boolean retryPending, boolean retriesExhausted) {
        String state = normalize(rawState);
        if (!demandActive) return state;
        if (READY.equals(state) || NO_PERMISSION.equals(state) || BLUETOOTH_OFF.equals(state)) {
            return state;
        }
        if (CONNECTING.equals(state)) return CONNECTING;
        if (ERROR.equals(state) || DISCONNECTED.equals(state)) {
            if (retriesExhausted) return ERROR;
            if (retryPending) return CONNECTING;
            return state;
        }
        return state;
    }

    /** Returns true only when this state has not already been sent to the node. */
    public synchronized boolean shouldSend(String nodeId, String state) {
        if (nodeId == null || nodeId.trim().isEmpty() || state == null) return false;
        String normalized = normalize(state);
        String last = lastSentByNode.get(nodeId);
        if (normalized.equals(last)) return false;
        lastSentByNode.put(nodeId, normalized);
        return true;
    }

    /** Forces the next status to be sent to the node (e.g. a new session started). */
    public synchronized void clear(String nodeId) {
        if (nodeId != null) lastSentByNode.remove(nodeId);
    }

    public synchronized void clearAll() {
        lastSentByNode.clear();
    }

    public synchronized String lastSent(String nodeId) {
        return nodeId == null ? null : lastSentByNode.get(nodeId);
    }
}
