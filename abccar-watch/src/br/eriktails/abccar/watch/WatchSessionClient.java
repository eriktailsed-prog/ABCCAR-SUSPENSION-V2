package br.eriktails.abccar.watch;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import br.eriktails.abccar.watch.core.Diag;

/**
 * Holds the watch-side on-demand lease. Only visible clients (the app activity
 * or the visible tile) acquire a lease and renew it while visible; leaving the
 * last client sends END immediately and stops all timers.
 */
public final class WatchSessionClient {

    public static final String CLIENT_APP = "app";
    public static final String CLIENT_TILE = "tile";

    public static final long LEASE_MS = 20000L;
    public static final long RENEW_INTERVAL_MS = 8000L;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static final Set<String> ACTIVE_CLIENTS = new HashSet<>();
    private static Context appContext;

    private static final Runnable RENEW_RUNNABLE = new Runnable() {
        @Override
        public void run() {
            synchronized (WatchSessionClient.class) {
                if (appContext == null || ACTIVE_CLIENTS.isEmpty()) return;
                for (String clientId : new ArrayList<>(ACTIVE_CLIENTS)) {
                    WatchRelayClient.sendSession(appContext, WatchRelayProtocol.SESSION_RENEW,
                            clientId, LEASE_MS);
                }
                HANDLER.postDelayed(this, RENEW_INTERVAL_MS);
            }
        }
    };

    private WatchSessionClient() {
    }

    private static Context resolveApp(Context context) {
        if (context == null) return null;
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    public static synchronized void acquire(Context context, String clientId) {
        if (clientId == null || clientId.trim().isEmpty()) return;
        Context app = resolveApp(context);
        if (app == null) return;
        appContext = app;
        boolean added = ACTIVE_CLIENTS.add(clientId);
        if (!added) return;
        if (ACTIVE_CLIENTS.size() == 1) {
            WatchState.setRelayState(app, WatchState.STATE_CONNECTING);
            broadcastStateChanged(app);
            HANDLER.removeCallbacks(RENEW_RUNNABLE);
            HANDLER.postDelayed(RENEW_RUNNABLE, RENEW_INTERVAL_MS);
        }
        WatchRelayClient.sendSession(app, WatchRelayProtocol.SESSION_START, clientId, LEASE_MS);
    }

    public static synchronized void release(Context context, String clientId) {
        if (clientId == null) return;
        Context app = resolveApp(context);
        if (app == null) app = appContext;
        if (app == null) return;
        appContext = app;
        boolean removed = ACTIVE_CLIENTS.remove(clientId);
        if (!removed) return;
        WatchRelayClient.sendSession(app, WatchRelayProtocol.SESSION_END, clientId, 0L);
        if (ACTIVE_CLIENTS.isEmpty()) {
            HANDLER.removeCallbacks(RENEW_RUNNABLE);
            WatchState.setRelayState(app, WatchState.STATE_IDLE);
            broadcastStateChanged(app);
        }
    }

    public static synchronized boolean isActive(Context context, String clientId) {
        return clientId != null && ACTIVE_CLIENTS.contains(clientId);
    }

    public static synchronized boolean hasActiveSession() {
        return !ACTIVE_CLIENTS.isEmpty();
    }

    private static void broadcastStateChanged(Context app) {
        try {
            Intent changed = new Intent(WatchRelayListenerService.ACTION_STATE_CHANGED);
            changed.setPackage(app.getPackageName());
            app.sendBroadcast(changed);
        } catch (RuntimeException e) {
            Diag.w(app, "WATCH", "falha ao notificar estado local: " + e.getClass().getSimpleName());
        }
    }
}
