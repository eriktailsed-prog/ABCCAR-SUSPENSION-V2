package br.eriktails.abccar.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

/**
 * Launcher entry point. Routes to {@link DiscoverActivity} when no module has
 * been synchronized yet, otherwise to {@link MainActivity}. Never enables
 * Bluetooth or sends any command by itself.
 */
public class SplashActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        View background = new View(this);
        background.setBackgroundColor(Ui.BG);
        setScreen(background);

        String address = prefs.getDeviceAddress();
        Intent next;
        if (address == null || address.trim().isEmpty()) {
            next = new Intent(this, DiscoverActivity.class);
            next.putExtra(DiscoverActivity.EXTRA_FROM_SPLASH, true);
        } else {
            next = new Intent(this, MainActivity.class);
        }
        startActivity(next);
        finish();
    }
}
