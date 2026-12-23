package br.eriktails.abccar.watch;

import android.content.Context;
import android.content.SharedPreferences;

/** Persists the last command feedback and cached phone connection state. */
public final class WatchState {

    private WatchState() {
    }

    public static final int GREEN = 0xFF36D399;
    public static final int AMBER = 0xFFFFB020;
    public static final int DANGER = 0xFFFF5C5C;
    public static final int MUTED = 0xFF9AA8BC;

    public static final String STATE_UNKNOWN = "UNKNOWN";
    public static final String STATE_IDLE = "IDLE";
    public static final String STATE_READY = "READY";
    public static final String STATE_CONNECTING = "CONNECTING";
    public static final String STATE_DISCONNECTED = "DISCONNECTED";
    public static final String STATE_ERROR = "ERROR";
    public static final String STATE_BLUETOOTH_OFF = "BLUETOOTH_OFF";
    public static final String STATE_NO_PERMISSION = "NO_PERMISSION";

    private static final String FILE = "watch_state";
    private static final String KEY_FEEDBACK = "last_feedback";
    private static final String KEY_COLOR = "last_color";
    private static final String KEY_RELAY_STATE = "relay_state";
    private static final String DEFAULT_FEEDBACK = "Último: —";

    private static SharedPreferences prefs(Context context) {
        Context app = context.getApplicationContext();
        return (app != null ? app : context).getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static void setFeedback(Context context, String text, int color) {
        if (context == null) return;
        String value = text != null && !text.trim().isEmpty() ? text.trim() : DEFAULT_FEEDBACK;
        prefs(context).edit()
                .putString(KEY_FEEDBACK, value)
                .putInt(KEY_COLOR, color)
                .apply();
    }

    public static String getFeedback(Context context) {
        if (context == null) return DEFAULT_FEEDBACK;
        return prefs(context).getString(KEY_FEEDBACK, DEFAULT_FEEDBACK);
    }

    public static int getFeedbackColor(Context context) {
        if (context == null) return MUTED;
        return prefs(context).getInt(KEY_COLOR, MUTED);
    }

    public static boolean setRelayState(Context context, String state) {
        if (context == null || state == null) return false;
        String value = state.trim().toUpperCase(java.util.Locale.US);
        if (value.isEmpty() || value.length() > 32) value = STATE_UNKNOWN;
        String previous = getRelayState(context);
        if (value.equals(previous)) return false;
        prefs(context).edit().putString(KEY_RELAY_STATE, value).apply();
        return true;
    }

    public static String getRelayState(Context context) {
        if (context == null) return STATE_UNKNOWN;
        String value = prefs(context).getString(KEY_RELAY_STATE, STATE_UNKNOWN);
        return value == null || value.trim().isEmpty() ? STATE_UNKNOWN : value;
    }

    public static String stateLabel(Context context) {
        return labelFor(getRelayState(context));
    }

    public static String labelFor(String state) {
        switch (state == null ? STATE_UNKNOWN : state) {
            case STATE_READY:
                return "● Conectado";
            case STATE_CONNECTING:
                return "● Conectando…";
            case STATE_NO_PERMISSION:
                return "● Sem permissão";
            case STATE_BLUETOOTH_OFF:
                return "● Bluetooth off";
            case STATE_ERROR:
                return "● Erro";
            case STATE_DISCONNECTED:
                return "● Desconectado";
            case STATE_IDLE:
                return "● Ocioso";
            default:
                return "● Sem conexão";
        }
    }

    public static int stateColor(Context context) {
        return colorFor(getRelayState(context));
    }

    public static int colorFor(String state) {
        switch (state == null ? STATE_UNKNOWN : state) {
            case STATE_READY:
                return GREEN;
            case STATE_CONNECTING:
                return AMBER;
            case STATE_IDLE:
            case STATE_DISCONNECTED:
                return MUTED;
            default:
                return DANGER;
        }
    }
}
