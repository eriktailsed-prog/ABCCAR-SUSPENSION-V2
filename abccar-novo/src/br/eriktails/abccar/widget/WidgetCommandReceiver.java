package br.eriktails.abccar.widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.widget.Toast;

import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Prefs;
import br.eriktails.abccar.core.Protocol;
import br.eriktails.abccar.relay.RelaySessionManager;

/**
 * Executes one widget command in the background. If the module is not
 * connected yet, performs a directed BLE connection using the saved address
 * and sends the command as soon as the GATT channel is ready.
 */
public class WidgetCommandReceiver extends BroadcastReceiver {

    public static final String ACTION_COMMAND = "br.eriktails.abccar.widget.ACTION_COMMAND";
    public static final String EXTRA_COMMAND = "command";
    private static final long CONNECT_TIMEOUT_MS = 7000L;
    /** "Descer tudo" no widget: 11 envios (1 imediato + 10 repetições de 200 ms) = ~2 s. */
    private static final long FULL_DOWN_REPEAT_INTERVAL_MS = 200L;
    private static final int FULL_DOWN_MAX_WRITES = 11;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || !ACTION_COMMAND.equals(intent.getAction())) return;
        Command command = parseCommand(intent.getStringExtra(EXTRA_COMMAND));
        if (command == null) return;
        PendingResult pending = goAsync();
        new Runner(context.getApplicationContext(), command, pending).start();
    }

    private static Command parseCommand(String name) {
        if (name == null) return null;
        try {
            Command command = Command.valueOf(name);
            if (command.isMemoryCommand() || command == Command.FULL_DOWN) {
                return command;
            }
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }

    private static final class Runner implements BleManager.Listener {
        private final Context app;
        private final Command command;
        private final BroadcastReceiver.PendingResult pending;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final BleManager ble;
        private final Prefs prefs;

        private final Runnable timeoutRunnable = new Runnable() {
            @Override
            public void run() {
                fail("Tempo esgotado ao conectar ao módulo.");
            }
        };

        private final Runnable fullDownRepeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (finished) return;
                if (fullDownWrites >= FULL_DOWN_MAX_WRITES || !ble.isReady()) {
                    finish();
                    return;
                }
                if (!writeFrame()) {
                    finish();
                    return;
                }
                fullDownWrites++;
                if (fullDownWrites >= FULL_DOWN_MAX_WRITES) {
                    finish();
                    return;
                }
                handler.postDelayed(this, FULL_DOWN_REPEAT_INTERVAL_MS);
            }
        };

        private boolean finished;
        private boolean registered;
        private int fullDownWrites;

        Runner(Context app, Command command, BroadcastReceiver.PendingResult pending) {
            this.app = app;
            this.command = command;
            this.pending = pending;
            this.ble = BleManager.getInstance(app);
            this.prefs = Prefs.get(app);
        }

        void start() {
            String address = prefs.getDeviceAddress();
            if (address == null || address.trim().isEmpty()) {
                fail("Configure o ABC Car+ primeiro.");
                return;
            }
            if (!ble.hasRequiredPermissions(app)) {
                fail("Abra o ABC Car+ e permita o acesso ao Bluetooth.");
                return;
            }
            if (!ble.isBluetoothEnabled()) {
                fail("Bluetooth desligado. Ative para usar o widget.");
                return;
            }
            if (ble.isReady()) {
                send();
                return;
            }
            ble.addListener(this);
            registered = true;
            handler.postDelayed(timeoutRunnable, CONNECT_TIMEOUT_MS);
            Diag.i(app, "WIDGET", "conectando para " + command.name());
            try {
                ble.connect(app, address.trim());
            } catch (RuntimeException e) {
                fail("Não foi possível conectar ao módulo.");
            }
        }

        private boolean writeFrame() {
            if (finished || !ble.isReady()) return false;
            boolean ok;
            try {
                ok = ble.write(Protocol.commandFrame(prefs.getDeviceIdentifier(), command));
            } catch (RuntimeException e) {
                ok = false;
            }
            Diag.i(app, "WIDGET", command.name() + " ok=" + ok);
            return ok;
        }

        private void send() {
            if (finished) return;
            if (command == Command.FULL_DOWN) {
                if (!writeFrame()) {
                    fail("Falha ao enviar comando.");
                    return;
                }
                vibrate();
                fullDownWrites = 1;
                toast("Descida total acionada");
                if (fullDownWrites < FULL_DOWN_MAX_WRITES) {
                    handler.postDelayed(fullDownRepeatRunnable, FULL_DOWN_REPEAT_INTERVAL_MS);
                } else {
                    finish();
                }
                return;
            }
            if (!writeFrame()) {
                fail("Falha ao enviar comando.");
                return;
            }
            vibrate();
            if (command.isMemoryCommand()) {
                prefs.setLastMemorySelected((int) command.value());
            }
            String label;
            switch (command) {
                case MEMORY_ONE:
                    label = "Memória 1 acionada";
                    break;
                case MEMORY_TWO:
                    label = "Memória 2 acionada";
                    break;
                case MEMORY_THREE:
                    label = "Memória 3 acionada";
                    break;
                default:
                    label = "Comando enviado";
                    break;
            }
            toast(label);
            finish();
        }

        @Override
        public void onStateChanged(ConnectionState state, String message) {
            if (finished || state == null) return;
            if (state == ConnectionState.READY) {
                handler.removeCallbacks(timeoutRunnable);
                send();
            } else if (state == ConnectionState.ERROR
                    || state == ConnectionState.BLUETOOTH_OFF
                    || state == ConnectionState.DISCONNECTED) {
                String msg = message != null && !message.trim().isEmpty()
                        ? message.trim() : "Não foi possível conectar ao módulo.";
                fail(msg);
            }
        }

        private void fail(String message) {
            if (finished) return;
            toast(message);
            finish();
        }

        private void toast(String message) {
            try {
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
            } catch (RuntimeException ignored) {
            }
        }

        private void vibrate() {
            if (!prefs.isVibrateOnClick()) return;
            try {
                Vibrator v = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
                if (v == null || !v.hasVibrator()) return;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(40L, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    v.vibrate(40L);
                }
            } catch (RuntimeException ignored) {
            }
        }

        private void finish() {
            if (finished) return;
            finished = true;
            handler.removeCallbacks(timeoutRunnable);
            handler.removeCallbacks(fullDownRepeatRunnable);
            if (registered) {
                ble.removeListener(this);
                registered = false;
            }
            try {
                pending.finish();
            } catch (RuntimeException ignored) {
            }
            RelaySessionManager.releaseTransientConnectionIfIdle(app);
        }
    }
}
