package br.eriktails.abccar.relay;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Prefs;
import br.eriktails.abccar.core.Protocol;

/**
 * Forwards a watch click to the BLE connection already held by the phone.
 * It never scans, connects, or sends anything unless a watch click explicitly
 * arrived and the phone is already READY; otherwise it just reports an error.
 */
public final class RelayCommandExecutor {

    private static final long FULL_DOWN_REPEAT_INTERVAL_MS = 200L;
    private static final int FULL_DOWN_MAX_WRITES = 11;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private static boolean busy;
    private static Runnable burstRunnable;

    private RelayCommandExecutor() {
    }

    public static void execute(final Context context, final String nodeId, final String requestId,
                               final Command command) {
        if (context == null) return;
        final Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        HANDLER.post(() -> start(app, nodeId, requestId, command));
    }

    private static void start(Context app, String nodeId, String requestId, Command command) {
        if (!RelayProtocol.isSupportedCommand(command)) {
            reply(app, nodeId, requestId, false, "Comando inválido.");
            return;
        }
        Prefs prefs = Prefs.get(app);
        BleManager ble = BleManager.getInstance(app);

        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) {
            reply(app, nodeId, requestId, false, "Configure o ABC Car+ no celular.");
            return;
        }
        if (!ble.hasRequiredPermissions(app)) {
            reply(app, nodeId, requestId, false, "Permita o Bluetooth no ABC Car+ do celular.");
            return;
        }
        if (!ble.isBluetoothEnabled()) {
            reply(app, nodeId, requestId, false, "Bluetooth do celular desligado.");
            return;
        }
        if (!ble.isReady()) {
            reply(app, nodeId, requestId, false, "Celular desconectado do módulo.");
            return;
        }
        if (busy) {
            reply(app, nodeId, requestId, false, "Aguarde o comando anterior terminar.");
            return;
        }

        if (command == Command.FULL_DOWN) {
            startFullDownBurst(app, nodeId, requestId, command, prefs, ble);
            return;
        }

        boolean ok = writeFrame(app, prefs, ble, command);
        Diag.i(app, "WATCH", "comando=" + command.name() + " ok=" + ok);
        if (!ok) {
            reply(app, nodeId, requestId, false, "Falha ao enviar comando.");
            return;
        }
        if (command.isMemoryCommand()) {
            prefs.setLastMemorySelected((int) command.value());
        }
        reply(app, nodeId, requestId, true, "");
    }

    private static void startFullDownBurst(final Context app, final String nodeId, final String requestId,
                                           final Command command, final Prefs prefs, final BleManager ble) {
        if (!writeFrame(app, prefs, ble, command)) {
            Diag.i(app, "WATCH", "comando=" + command.name() + " ok=false");
            reply(app, nodeId, requestId, false, "Falha ao enviar comando.");
            return;
        }
        busy = true;
        final int[] writes = {1};
        Diag.i(app, "WATCH", "descida total iniciada em rajada (11 envios/200ms)");
        burstRunnable = new Runnable() {
            @Override
            public void run() {
                if (!busy || burstRunnable != this) return;
                if (!ble.isReady()) {
                    finishBurst(app, nodeId, requestId, false,
                            "Conexão com o módulo caiu durante a descida total.");
                    return;
                }
                if (!writeFrame(app, prefs, ble, command)) {
                    finishBurst(app, nodeId, requestId, false, "Falha ao enviar comando.");
                    return;
                }
                writes[0]++;
                if (writes[0] >= FULL_DOWN_MAX_WRITES) {
                    finishBurst(app, nodeId, requestId, true, "");
                    return;
                }
                HANDLER.postDelayed(this, FULL_DOWN_REPEAT_INTERVAL_MS);
            }
        };
        HANDLER.postDelayed(burstRunnable, FULL_DOWN_REPEAT_INTERVAL_MS);
    }

    private static void finishBurst(Context app, String nodeId, String requestId, boolean ok, String message) {
        if (burstRunnable != null) {
            HANDLER.removeCallbacks(burstRunnable);
            burstRunnable = null;
        }
        busy = false;
        Diag.i(app, "WATCH", "descida total " + (ok ? "enviada (11/11)" : "interrompida"));
        reply(app, nodeId, requestId, ok, message);
    }

    private static boolean writeFrame(Context app, Prefs prefs, BleManager ble, Command command) {
        if (command == null || !ble.isReady()) return false;
        try {
            return ble.write(Protocol.commandFrame(prefs.getDeviceIdentifier(), command));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void reply(Context app, String nodeId, String requestId, boolean ok, String message) {
        RelayMessenger.sendResult(app, nodeId, requestId, ok, message);
    }
}
