package br.eriktails.abccar.relay;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.core.Diag;

/**
 * Central on-demand policy for the phone relay:
 * - BLE connection/reconnection is allowed only while the Android app is in the
 *   foreground OR while the watch app/tile holds a renewed, expiring lease.
 * - When the last demand ends (activity stopped, session ended, lease expired)
 *   retries/timers are cancelled and the service/connection stops promptly.
 */
public final class RelaySessionManager {

    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final RelayDemandTracker DEMANDS = new RelayDemandTracker();

    private static Context appContext;
    private static int startedActivities;
    private static boolean appForeground;
    private static boolean serviceUnavailable;
    private static boolean expiryScheduled;

    private static final Runnable EXPIRY_RUNNABLE = new Runnable() {
        @Override
        public void run() {
            synchronized (LOCK) {
                expiryScheduled = false;
                if (appContext == null) return;
                long now = SystemClock.elapsedRealtime();
                boolean changed = DEMANDS.prune(now);
                if (changed) {
                    Diag.i(appContext, "SESSION", "demanda do rel\u00f3gio expirou");
                }
                if (DEMANDS.hasAny(now)) {
                    scheduleExpiryLocked(now);
                } else {
                    finishNoWatchDemandLocked();
                }
            }
        }
    };

    private RelaySessionManager() {
    }

    private static void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            MAIN.post(action);
        }
    }

    private static void initLocked(Context context) {
        if (appContext == null && context != null) {
            Context app = context.getApplicationContext();
            appContext = app != null ? app : context;
        }
    }

    public static void init(Context context) {
        synchronized (LOCK) {
            initLocked(context);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Android app foreground lifecycle
    // ---------------------------------------------------------------------------------------------

    public static void onActivityStarted(Context context) {
        init(context);
        runOnMain(() -> {
            synchronized (LOCK) {
                if (appContext == null) return;
                startedActivities++;
                if (startedActivities == 1) {
                    appForeground = true;
                    long now = SystemClock.elapsedRealtime();
                    if (DEMANDS.hasAny(now)) {
                        serviceUnavailable = false;
                        ensureServiceLocked(true);
                    } else if (RelayService.isRunning()) {
                        // Foreground app owns the connection; no watch session needs the service.
                        RelayService.stopWithoutDisconnect(appContext);
                    }
                }
            }
        });
    }

    public static void onActivityStopped(Context context) {
        init(context);
        runOnMain(() -> {
            synchronized (LOCK) {
                if (appContext == null) return;
                if (startedActivities > 0) startedActivities--;
                if (startedActivities > 0) return;
                appForeground = false;
                long now = SystemClock.elapsedRealtime();
                if (DEMANDS.hasAny(now)) {
                    ensureServiceLocked(false);
                } else {
                    finishNoWatchDemandLocked();
                }
            }
        });
    }

    public static boolean isAppForeground() {
        synchronized (LOCK) {
            return appForeground;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Watch app / tile lease lifecycle
    // ---------------------------------------------------------------------------------------------

    /** Handles START/RENEW/END sent by the watch over the Data Layer. */
    public static void onWatchSession(Context context, String nodeId, String clientId,
                                      String action, long leaseMs) {
        init(context);
        runOnMain(() -> {
            synchronized (LOCK) {
                if (appContext == null || nodeId == null || nodeId.trim().isEmpty()) return;
                String act = action == null ? "" : action.trim().toUpperCase(java.util.Locale.US);
                long now = SystemClock.elapsedRealtime();
                if (RelayProtocol.SESSION_END.equals(act)) {
                    boolean removed = DEMANDS.end(nodeId, clientId, now);
                    if (removed) {
                        Diag.i(appContext, "SESSION", "fim da sessao do relogio");
                        scheduleExpiryLocked(now);
                        if (!DEMANDS.hasAny(now)) {
                            finishNoWatchDemandLocked();
                        }
                    }
                    return;
                }
                if (!RelayProtocol.SESSION_START.equals(act) && !RelayProtocol.SESSION_RENEW.equals(act)) {
                    return;
                }
                if (RelayService.isSuppressingReconnect()) {
                    // Explicit disconnect on the phone must not be undone by the watch.
                    RelayMessenger.sendStatusToNode(appContext, nodeId, RelayState.DISCONNECTED, false);
                    return;
                }
                boolean existed = DEMANDS.contains(nodeId, clientId, now);
                if (!DEMANDS.addOrRenew(nodeId, clientId, leaseMs, now)) return;
                scheduleExpiryLocked(now);
                boolean fresh = RelayProtocol.SESSION_START.equals(act) || !existed;
                if (fresh) {
                    serviceUnavailable = false;
                    RelayMessenger.clearStatusDedup(nodeId);
                    ensureServiceLocked(true);
                } else if (!RelayService.isRunning() && !serviceUnavailable) {
                    ensureServiceLocked(false);
                }
            }
        });
    }

    public static boolean hasWatchDemand() {
        synchronized (LOCK) {
            return DEMANDS.hasAny(SystemClock.elapsedRealtime());
        }
    }

    public static boolean hasDemandForNode(String nodeId) {
        synchronized (LOCK) {
            return DEMANDS.hasDemandForNode(nodeId, SystemClock.elapsedRealtime());
        }
    }

    /** Called after an explicit user disconnect clears the active demand list. */
    public static void onExplicitDisconnect(Context context) {
        init(context);
        runOnMain(() -> {
            synchronized (LOCK) {
                DEMANDS.clear();
                cancelExpiryLocked();
                serviceUnavailable = false;
                RelayMessenger.clearAllStatusDedup();
            }
        });
    }

    /** Called by RelayService if Android refuses to promote the background service. */
    public static void onServiceStartFailed(Context context) {
        init(context);
        runOnMain(() -> {
            synchronized (LOCK) {
                if (appContext == null) return;
                serviceUnavailable = true;
                Diag.w(appContext, "SESSION", "servico em segundo plano indisponivel nesta sessao");
                RelayMessenger.clearAllStatusDedup();
                RelayMessenger.publishStatus(appContext, RelayState.ERROR);
            }
        });
    }

    /** Called by the home-screen widget when its explicit one-shot command finishes. */
    public static void releaseTransientConnectionIfIdle(Context context) {
        init(context);
        runOnMain(() -> {
            synchronized (LOCK) {
                if (appContext == null) return;
                long now = SystemClock.elapsedRealtime();
                if (!appForeground && !DEMANDS.hasAny(now)) {
                    if (RelayService.isRunning()) {
                        RelayService.stopWithoutDisconnect(appContext);
                    }
                    try {
                        BleManager.getInstance(appContext).disconnect();
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Internal transitions (must be called on the main thread while holding LOCK)
    // ---------------------------------------------------------------------------------------------

    private static void ensureServiceLocked(boolean syncFreshDemand) {
        if (appContext == null) return;
        if (serviceUnavailable) return;
        boolean ok;
        if (RelayService.isRunning()) {
            ok = !syncFreshDemand || RelayService.requestSync(appContext);
        } else {
            ok = RelayService.start(appContext);
        }
        if (!ok) {
            onServiceStartFailed(appContext);
        }
    }

    private static void finishNoWatchDemandLocked() {
        cancelExpiryLocked();
        serviceUnavailable = false;
        RelayMessenger.clearAllStatusDedup();
        if (appContext == null) return;
        if (RelayService.isRunning()) {
            RelayService.stopWithoutDisconnect(appContext);
        }
        if (!appForeground) {
            try {
                BleManager.getInstance(appContext).disconnect();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void scheduleExpiryLocked(long now) {
        MAIN.removeCallbacks(EXPIRY_RUNNABLE);
        expiryScheduled = false;
        long next = DEMANDS.nextExpiry(now);
        if (next == Long.MAX_VALUE) return;
        long delay = Math.max(0L, next - now);
        expiryScheduled = true;
        MAIN.postDelayed(EXPIRY_RUNNABLE, delay);
    }

    private static void cancelExpiryLocked() {
        MAIN.removeCallbacks(EXPIRY_RUNNABLE);
        expiryScheduled = false;
    }
}
