package br.eriktails.abccar.watch;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import br.eriktails.abccar.watch.core.Command;

/** Small Wear OS remote screen: sends memory 1..3 / full down to the phone app. */
public class MainActivity extends Activity {

    private static final int BG = 0xFF0E1420;
    private static final int SURFACE_ALT = 0xFF213148;
    private static final int SURFACE_PRESSED = 0xFF2C4160;
    private static final int TEXT = 0xFFF2F6FC;
    private static final int MUTED = 0xFF9AA8BC;
    private static final int GREEN = 0xFF36D399;
    private static final int AMBER = 0xFFFFB020;
    private static final int DANGER = 0xFFFF5C5C;
    private static final int DANGER_BG = 0xFF4A1F26;
    private static final int DANGER_PRESSED = 0xFF632B35;

    private TextView connectionView;
    private TextView feedbackView;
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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(BG);
        int padH = dp(18);
        root.setPadding(padH, dp(12), padH, dp(12));

        connectionView = new TextView(this);
        connectionView.setText("● Sem conexão");
        connectionView.setTextColor(DANGER);
        connectionView.setTextSize(11f);
        connectionView.setGravity(Gravity.CENTER);
        connectionView.setTypeface(Typeface.DEFAULT_BOLD);
        connectionView.setSingleLine(true);
        root.addView(connectionView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        feedbackView = new TextView(this);
        feedbackView.setText(WatchState.getFeedback(this));
        feedbackView.setTextColor(WatchState.getFeedbackColor(this));
        feedbackView.setTextSize(10.5f);
        feedbackView.setGravity(Gravity.CENTER);
        feedbackView.setSingleLine(true);
        feedbackView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams feedbackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        feedbackLp.topMargin = dp(1);
        feedbackLp.bottomMargin = dp(5);
        root.addView(feedbackView, feedbackLp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        root.addView(row, rowLp);

        row.addView(makeButton("1", Command.MEMORY_ONE, 22f, TEXT, SURFACE_ALT, SURFACE_PRESSED, 0));
        row.addView(makeButton("2", Command.MEMORY_TWO, 22f, TEXT, SURFACE_ALT, SURFACE_PRESSED, 5));
        row.addView(makeButton("3", Command.MEMORY_THREE, 22f, TEXT, SURFACE_ALT, SURFACE_PRESSED, 5));

        LinearLayout.LayoutParams gapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
        root.addView(new View(this), gapLp);

        TextView down = makeButton("Descer tudo", Command.FULL_DOWN, 13.5f, DANGER, DANGER_BG, DANGER_PRESSED, 0);
        LinearLayout.LayoutParams downLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        root.addView(down, downLp);

        setContentView(root);
        updateStatusUi();
    }

    private TextView makeButton(final String label, final Command command, float textSize,
                                int textColor, int fill, int pressed, int startMarginDp) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextSize(textSize);
        button.setTextColor(textColor);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setGravity(Gravity.CENTER);
        button.setAllCaps(false);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(buttonBackground(fill, pressed, 14f));
        button.setContentDescription(WatchConfig.label(command));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.setMarginStart(dp(startMarginDp));
        button.setLayoutParams(lp);
        button.setOnClickListener(v -> trigger(command));
        return button;
    }

    private StateListDrawable buttonBackground(int fill, int pressed, float radiusDp) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, rounded(pressed, radiusDp));
        states.addState(new int[]{}, rounded(fill, radiusDp));
        return states;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void trigger(Command command) {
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
        if (feedbackView == null) return;
        feedbackView.setText(text);
        feedbackView.setTextColor(color);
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
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatusUi();
        WatchRelayClient.requestStatus(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (stateReceiverRegistered) {
            try {
                unregisterReceiver(stateReceiver);
            } catch (RuntimeException ignored) {
            }
            stateReceiverRegistered = false;
        }
    }

    private void updateStatusUi() {
        if (connectionView == null) return;
        connectionView.setText(WatchState.stateLabel(this));
        connectionView.setTextColor(WatchState.stateColor(this));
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
