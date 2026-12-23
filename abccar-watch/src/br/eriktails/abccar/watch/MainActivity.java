package br.eriktails.abccar.watch;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import br.eriktails.abccar.watch.core.Command;

/** Small Wear OS remote screen: sends memory 1..3 / full down to the phone app. */
public class MainActivity extends Activity {

    private static final int GREEN = 0xFF36D399;
    private static final int AMBER = 0xFFFFB020;
    private static final int DANGER = 0xFFFF5C5C;

    private WatchFaceView faceView;
    private boolean stateReceiverRegistered;
    private int feedbackToken;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateStatusUi();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        faceView = new WatchFaceView(this, command -> trigger(command));
        setContentView(faceView);
        updateStatusUi();
        setFeedback(WatchState.getFeedback(this), WatchState.getFeedbackColor(this));
    }

    private void trigger(Command command) {
        String relayState = WatchState.getRelayState(this);
        if (!WatchSessionClient.isActive(this, WatchSessionClient.CLIENT_APP)
                || !WatchState.STATE_READY.equals(relayState)) {
            // Never send/queue a movement command before the phone confirms READY.
            String message = WatchState.STATE_CONNECTING.equals(relayState)
                    ? "Conectando… aguarde" : "Sem conexão com o celular";
            int color = WatchState.STATE_CONNECTING.equals(relayState) ? AMBER : DANGER;
            setFeedback(message, color);
            return;
        }
        final int token = ++feedbackToken;
        String label = WatchConfig.label(command);
        final String sending = command == Command.FULL_DOWN
                ? "Enviando descida total…" : "Enviando " + label + "…";
        final String sent = command == Command.FULL_DOWN
                ? "✓ Descida total enviada" : "✓ " + label + " enviada";
        setFeedback(sending, AMBER);
        WatchCommandRunner.run(this, command, command == Command.FULL_DOWN, new WatchCommandRunner.Callback() {
            @Override
            public void onSent() {
                runOnUi(() -> {
                    if (token != feedbackToken) return;
                    setFeedback(sent, GREEN);
                    showToast(sent);
                });
            }

            @Override
            public void onFailed(String message) {
                runOnUi(() -> {
                    if (token != feedbackToken) return;
                    String msg = message != null && !message.isEmpty() ? message : "Falha ao enviar";
                    setFeedback(msg, DANGER);
                    showToast(msg);
                });
            }
        });
    }

    private void setFeedback(String text, int color) {
        if (faceView == null) return;
        faceView.setFeedback(text, color);
    }

    private void showToast(String message) {
        try {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!stateReceiverRegistered) {
            registerReceiver(stateReceiver,
                    new IntentFilter(WatchRelayListenerService.ACTION_STATE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED);
            stateReceiverRegistered = true;
        }
        WatchSessionClient.acquire(getApplicationContext(), WatchSessionClient.CLIENT_APP);
        updateStatusUi();
        setFeedback(WatchState.getFeedback(this), WatchState.getFeedbackColor(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatusUi();
    }

    @Override
    protected void onStop() {
        super.onStop();
        WatchSessionClient.release(getApplicationContext(), WatchSessionClient.CLIENT_APP);
        if (stateReceiverRegistered) {
            try {
                unregisterReceiver(stateReceiver);
            } catch (RuntimeException ignored) {
            }
            stateReceiverRegistered = false;
        }
    }

    @Override
    protected void onDestroy() {
        WatchSessionClient.release(getApplicationContext(), WatchSessionClient.CLIENT_APP);
        super.onDestroy();
    }

    private void updateStatusUi() {
        if (faceView == null) return;
        faceView.setConnection(WatchState.stateLabel(this), WatchState.stateColor(this));
    }

    private void runOnUi(Runnable action) {
        if (isFinishing() || isDestroyed()) return;
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            action.run();
        } else {
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) action.run();
            });
        }
    }
}
