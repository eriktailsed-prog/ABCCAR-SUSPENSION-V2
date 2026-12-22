package br.eriktails.abccar.ui;

import br.eriktails.abccar.ble.ConnectionState;

/**
 * Pure-Java mapping of the real BLE state, permission state and Bluetooth
 * switch state to the label/tone displayed by the redesigned screens.
 * It does not read telemetry or invent a connection timer.
 */
public final class ConnectionStatusText {

    public enum Tone { NEUTRAL, SUCCESS, WARN, DANGER }

    public static final class Status {
        public final String label;
        public final Tone tone;

        public Status(String label, Tone tone) {
            this.label = label;
            this.tone = tone;
        }
    }

    private ConnectionStatusText() {
    }

    public static Status from(ConnectionState state, boolean hasPermissions, boolean bluetoothEnabled) {
        ConnectionState current = state == null ? ConnectionState.DISCONNECTED : state;
        if (!hasPermissions) {
            return new Status("Sem permissão", Tone.DANGER);
        }
        if (current != ConnectionState.READY && !bluetoothEnabled) {
            return new Status("Bluetooth desligado", Tone.DANGER);
        }
        switch (current) {
            case READY:
                return new Status("Conectado", Tone.SUCCESS);
            case SCANNING:
                return new Status("Escaneando", Tone.WARN);
            case CONNECTING:
            case DISCOVERING:
                return new Status("Conectando", Tone.WARN);
            case ERROR:
                return new Status("Erro", Tone.DANGER);
            case BLUETOOTH_OFF:
                return new Status("Bluetooth desligado", Tone.DANGER);
            case DISCONNECTED:
            default:
                return new Status("Desconectado", Tone.NEUTRAL);
        }
    }
}
