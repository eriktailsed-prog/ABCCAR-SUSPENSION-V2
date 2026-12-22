package br.eriktails.abccar;

import android.app.Application;
import android.content.Context;

import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.core.Diag;

public class AbcCarApp extends Application {
    private static AbcCarApp instance;
    private BleManager ble;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ble = BleManager.getInstance(this);
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                Diag.e(this, "CRASH", "exceção não tratada em " + thread.getName(), error);
            } catch (Throwable ignored) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
        Diag.i(this, "APP", "ABC Car+ " + versionName(this) + " iniciado; aparelho="
                + android.os.Build.MANUFACTURER + " "
                + android.os.Build.MODEL + " android=" + android.os.Build.VERSION.RELEASE
                + " sdk=" + android.os.Build.VERSION.SDK_INT);
    }

    public static AbcCarApp get(Context context) {
        return (AbcCarApp) context.getApplicationContext();
    }

    /** Installed version name from the package manager (single source of truth). */
    public static String versionName(Context context) {
        if (context == null) return "?";
        try {
            String version = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
            return version == null || version.trim().isEmpty() ? "?" : version;
        } catch (Exception e) {
            return "?";
        }
    }

    public BleManager ble() {
        return ble;
    }
}
