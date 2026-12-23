package br.eriktails.abccar;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.relay.RelaySessionManager;

public class AbcCarApp extends Application {
    private static AbcCarApp instance;
    private BleManager ble;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ble = BleManager.getInstance(this);
        RelaySessionManager.init(this);
        registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
                RelaySessionManager.onActivityStarted(activity);
            }

            @Override
            public void onActivityResumed(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
                RelaySessionManager.onActivityStopped(activity);
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                Diag.e(this, "CRASH", "exce\u00e7\u00e3o n\u00e3o tratada em " + thread.getName(), error);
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
