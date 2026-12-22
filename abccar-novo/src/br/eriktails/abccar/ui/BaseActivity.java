package br.eriktails.abccar.ui;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;

import br.eriktails.abccar.AbcCarApp;
import br.eriktails.abccar.core.Prefs;

public abstract class BaseActivity extends Activity {
    protected Prefs prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applyTheme(this);
        prefs = Prefs.get(this);
    }

    protected void setScreen(View root) {
        setContentView(root);
        Ui.applyInsets(this, root);
    }

    protected void vibrate() {
        if (!prefs.isVibrateOnClick()) return;
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                long ms = prefs.isPulseEnabled() ? 22 : 40;
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    v.vibrate(ms);
                }
            }
        } catch (Exception ignored) {}
    }

    protected void toast(String msg) {
        Ui.toast(this, msg);
    }

    protected String appVersionName() {
        return AbcCarApp.versionName(this);
    }
}
