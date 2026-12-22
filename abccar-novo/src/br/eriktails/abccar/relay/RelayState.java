package br.eriktails.abccar.relay;

import android.content.Context;

import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;

/** Snapshot of the phone-to-module connection, sent to the watch as status text. */
public final class RelayState {

    public static final String UNKNOWN = "UNKNOWN";
    public static final String READY = "READY";
    public static final String CONNECTING = "CONNECTING";
    public static final String DISCONNECTED = "DISCONNECTED";
    public static final String ERROR = "ERROR";
    public static final String BLUETOOTH_OFF = "BLUETOOTH_OFF";
    public static final String NO_PERMISSION = "NO_PERMISSION";

    private RelayState() {
    }

    public static String current(Context context) {
        if (context == null) return UNKNOWN;
        try {
            BleManager ble = BleManager.getInstance(context);
            if (!ble.hasRequiredPermissions(context)) return NO_PERMISSION;
            if (!ble.isBluetoothEnabled()) return BLUETOOTH_OFF;
            ConnectionState state = ble.getState();
            switch (state) {
                case READY:
                    return READY;
                case CONNECTING:
                case DISCOVERING:
                case SCANNING:
                    return CONNECTING;
                case ERROR:
                    return ERROR;
                case BLUETOOTH_OFF:
                    return BLUETOOTH_OFF;
                case DISCONNECTED:
                default:
                    return DISCONNECTED;
            }
        } catch (RuntimeException e) {
            return DISCONNECTED;
        }
    }
}
