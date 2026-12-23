package br.eriktails.abccar.watch;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.util.List;
import java.util.UUID;

import br.eriktails.abccar.watch.core.Command;
import br.eriktails.abccar.watch.core.Diag;

/**
 * Sends a click to the phone app through the Wear OS Data Layer. The phone is
 * the only device that connects/sends to the car module; if it is not already
 * connected and ready, the phone answers with an error and nothing is sent.
 */
public final class WatchCommandRunner {

    public interface Callback {
        void onSent();

        void onFailed(String message);
    }

    private static final long RESPONSE_TIMEOUT_MS = 8000L;

    private final Context app;
    private final Command command;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final String requestId = UUID.randomUUID().toString();

    private MessageClient messageClient;
    private MessageClient.OnMessageReceivedListener listener;
    private boolean finished;

    private final Runnable timeoutRunnable = new Runnable() {
        @Override
        public void run() {
            fail("Tempo esgotado. Verifique o celular.");
        }
    };

    private WatchCommandRunner(Context app, Command command, Callback callback) {
        this.app = app;
        this.command = command;
        this.callback = callback;
    }

    public static void run(Context context, Command command, boolean fullDownBurst, Callback callback) {
        if (context == null || !WatchConfig.isSupportedCommand(command)) {
            if (callback != null) callback.onFailed("Comando inválido.");
            return;
        }
        if (!WatchState.STATE_READY.equals(WatchState.getRelayState(context))) {
            // No command is sent or queued until the phone explicitly confirmed READY.
            if (callback != null) callback.onFailed("Sem conexão");
            return;
        }
        Context app = context.getApplicationContext();
        // fullDownBurst is handled on the phone side (same 11 writes / 200 ms burst);
        // the parameter is kept so existing callers do not need to change.
        new WatchCommandRunner(app != null ? app : context, command, callback).start();
    }

    private void start() {
        vibrate();
        Diag.i(app, "WATCH", "enviando via celular cmd=" + command.name());
        handler.postDelayed(timeoutRunnable, RESPONSE_TIMEOUT_MS);
        try {
            messageClient = Wearable.getMessageClient(app);
        } catch (RuntimeException e) {
            fail("Serviço do Wear OS indisponível.");
            return;
        }
        listener = new MessageClient.OnMessageReceivedListener() {
            @Override
            public void onMessageReceived(MessageEvent event) {
                handleResult(event);
            }
        };
        Task<Void> addTask;
        try {
            addTask = messageClient.addListener(listener);
        } catch (RuntimeException e) {
            fail("Serviço do Wear OS indisponível.");
            return;
        }
        addTask.addOnCompleteListener(task -> {
            if (finished) return;
            if (!task.isSuccessful()) {
                fail("Serviço do Wear OS indisponível.");
                return;
            }
            resolveNodeAndSend();
        });
    }

    private void resolveNodeAndSend() {
        if (finished) return;
        Task<List<Node>> task;
        try {
            task = Wearable.getNodeClient(app).getConnectedNodes();
        } catch (RuntimeException e) {
            fail("Celular não conectado ao relógio.");
            return;
        }
        task.addOnCompleteListener(t -> {
            if (finished) return;
            if (!t.isSuccessful()) {
                fail("Celular não conectado ao relógio.");
                return;
            }
            String nodeId = WatchRelayClient.selectPhoneNode(t.getResult());
            if (nodeId == null) {
                fail("Celular não conectado ao relógio.");
                return;
            }
            sendToPhone(nodeId);
        });
    }

    private void sendToPhone(String nodeId) {
        if (finished) return;
        byte[] data = WatchRelayProtocol.encodeCommand(requestId, command);
        if (data == null) {
            fail("Comando inválido.");
            return;
        }
        Task<Integer> sendTask;
        try {
            sendTask = messageClient.sendMessage(nodeId, WatchRelayProtocol.PATH_COMMAND, data);
        } catch (RuntimeException e) {
            fail("Celular indisponível. Abra o ABC Car+ no celular.");
            return;
        }
        sendTask.addOnCompleteListener(t -> {
            if (finished) return;
            if (!t.isSuccessful()) {
                fail("Celular indisponível. Abra o ABC Car+ no celular.");
            }
        });
    }

    private void handleResult(MessageEvent event) {
        if (finished || event == null) return;
        if (!WatchRelayProtocol.PATH_RESULT.equals(event.getPath())) return;
        String[] result = WatchRelayProtocol.decodeResult(event.getData());
        if (result == null || !requestId.equals(result[0])) return;
        if (WatchRelayProtocol.RESULT_OK.equals(result[1])) {
            succeed();
        } else {
            String msg = result[2] != null && !result[2].isEmpty() ? result[2] : "Falha no celular.";
            fail(msg);
        }
    }

    private void succeed() {
        if (finished) return;
        finished = true;
        cleanup();
        String message = command == Command.FULL_DOWN
                ? "✓ Descida total enviada" : "✓ " + WatchConfig.label(command) + " enviada";
        Diag.i(app, "WATCH", "comando confirmado pelo celular=" + command.name());
        WatchState.setFeedback(app, message, WatchState.GREEN);
        if (callback != null) callback.onSent();
    }

    private void fail(String message) {
        if (finished) return;
        finished = true;
        cleanup();
        String text = message != null && !message.trim().isEmpty() ? message.trim() : "Falha ao enviar";
        Diag.w(app, "WATCH", "falha cmd=" + command.name() + " motivo=" + text);
        WatchState.setFeedback(app, text, WatchState.DANGER);
        if (callback != null) callback.onFailed(text);
    }

    private void cleanup() {
        handler.removeCallbacks(timeoutRunnable);
        if (messageClient != null && listener != null) {
            try {
                messageClient.removeListener(listener);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void vibrate() {
        try {
            Vibrator v = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            long ms = command == Command.FULL_DOWN ? 65L : 35L;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(ms);
            }
        } catch (RuntimeException ignored) {
        }
    }
}
