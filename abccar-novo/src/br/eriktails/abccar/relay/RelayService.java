package br.eriktails.abccar.relay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Prefs;
import br.eriktails.abccar.ui.MainActivity;

/**
 * Foreground relay service used ONLY while the watch app or tile holds an
 * on-demand session. It reconnects with bounded exponential backoff, sends
 * only deduplicated status changes and stops promptly when the last lease ends.
 * It never writes movement commands.
 */
public class RelayService extends Service implements BleManager.Listener {

    public static final String ACTION_DISCONNECT = "br.eriktails.abccar.relay.ACTION_DISCONNECT";
    private static final String CHANNEL_ID = "abccar_relay";
    private static final int NOTIFICATION_ID = 4201;

    private static volatile boolean running;
    private static volatile boolean suppressAutoReconnect;
    private static volatile RelayService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RelayRetryPolicy retryPolicy = new RelayRetryPolicy();
    private BleManager ble;
    private Prefs prefs;
    private Runnable reconnectRunnable;
    private int retryAttempt;
    private boolean retriesExhausted;
    private boolean foregroundStarted;
    private boolean serviceStartFailed;
    private String lastNotificationText;

    public static boolean isRunning() {
        return running;
    }

    /** True after the user explicitly disconnected; nothing may auto-reconnect then. */
    public static boolean isSuppressingReconnect() {
        return suppressAutoReconnect;
    }

    /** Called when the user explicitly returns to the app or presses reconnect. */
    public static void clearSuppressReconnect() {
        suppressAutoReconnect = false;
    }

    /** Starts the foreground relay service. Does not clear explicit-disconnect suppression. */
    public static boolean start(Context context) {
        if (context == null) return false;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        try {
            Intent intent = new Intent(app, RelayService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent);
            } else {
                app.startService(intent);
            }
            return true;
        } catch (RuntimeException e) {
            Diag.w(app, "RELAY", "n\u00e3o foi poss\u00edvel iniciar servi\u00e7o: " + e.getClass().getSimpleName());
            return false;
        }
    }

    /** Requests an immediate sync/retry-budget reset if the service is already running. */
    public static boolean requestSync(Context context) {
        RelayService svc = instance;
        if (svc != null && running) {
            svc.handler.post(svc::handleSyncRequest);
            return true;
        }
        return start(context);
    }

    /** Stops the service without touching the BLE connection (foreground app owns it). */
    public static void stopWithoutDisconnect(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        RelayService svc = instance;
        if (svc != null) {
            svc.cancelReconnect();
            svc.stopForegroundCompat();
        }
        try {
            app.stopService(new Intent(app, RelayService.class));
        } catch (RuntimeException ignored) {
        }
    }

    /** Stops the relay service, clears watch leases and disconnects BLE without auto-reconnect. */
    public static void stopAndDisconnect(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        suppressAutoReconnect = true;
        RelaySessionManager.onExplicitDisconnect(app);
        RelayService svc = instance;
        if (svc != null) {
            svc.cancelReconnect();
            svc.stopForegroundCompat();
        }
        try {
            app.stopService(new Intent(app, RelayService.class));
        } catch (RuntimeException ignored) {
        }
        try {
            BleManager.getInstance(app).disconnect();
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        running = true;
        ble = BleManager.getInstance(this);
        prefs = Prefs.get(this);
        ble.addListener(this);
        createNotificationChannel();
        Diag.i(this, "RELAY", "servi\u00e7o de retransmiss\u00e3o criado (sob demanda)");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_DISCONNECT.equals(intent.getAction())) {
            suppressAutoReconnect = true;
            RelaySessionManager.onExplicitDisconnect(this);
            cancelReconnect();
            if (ble != null) ble.disconnect();
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!RelaySessionManager.hasWatchDemand() || suppressAutoReconnect || serviceStartFailed) {
            cancelReconnect();
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!ensureForeground()) {
            serviceStartFailed = true;
            RelaySessionManager.onServiceStartFailed(this);
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }
        resetRetryState();
        ensureConnected();
        syncStatus();
        updateNotification();
        return START_NOT_STICKY;
    }

    private void handleSyncRequest() {
        if (!running) return;
        if (!RelaySessionManager.hasWatchDemand() || suppressAutoReconnect || serviceStartFailed) {
            cancelReconnect();
            stopForegroundCompat();
            stopSelf();
            return;
        }
        if (!foregroundStarted && !ensureForeground()) {
            serviceStartFailed = true;
            RelaySessionManager.onServiceStartFailed(this);
            stopForegroundCompat();
            stopSelf();
            return;
        }
        resetRetryState();
        ensureConnected();
        syncStatus();
        updateNotification();
    }

    @Override
    public void onDestroy() {
        cancelReconnect();
        running = false;
        foregroundStarted = false;
        lastNotificationText = null;
        if (ble != null) {
            ble.removeListener(this);
        }
        handler.removeCallbacksAndMessages(null);
        if (instance == this) instance = null;
        Diag.i(this, "RELAY", "servi\u00e7o de retransmiss\u00e3o encerrado");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Connection maintenance (never writes commands)
    // ---------------------------------------------------------------------------------------------

    private void resetRetryState() {
        cancelReconnect();
        retryAttempt = 0;
        retriesExhausted = false;
    }

    private void ensureConnected() {
        if (ble == null || prefs == null) return;
        if (!running || suppressAutoReconnect || serviceStartFailed) return;
        if (!RelaySessionManager.hasWatchDemand()) {
            cancelReconnect();
            return;
        }
        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) {
            updateNotification();
            return;
        }
        if (!ble.hasRequiredPermissions(this)) {
            cancelReconnect();
            return;
        }
        if (!ble.isBluetoothEnabled()) {
            handleConnectionFailure(ConnectionState.BLUETOOTH_OFF);
            return;
        }
        ConnectionState state = ble.getState();
        if (state != ConnectionState.READY
                && state != ConnectionState.CONNECTING
                && state != ConnectionState.DISCOVERING
                && state != ConnectionState.SCANNING) {
            Diag.i(this, "RELAY", "sess\u00e3o ativa: conectando ao m\u00f3dulo salvo");
            try {
                ble.connect(this, address.trim());
            } catch (RuntimeException e) {
                Diag.w(this, "RELAY", "falha ao conectar em sess\u00e3o: " + e.getClass().getSimpleName());
                handleConnectionFailure(ConnectionState.ERROR);
            }
        }
    }

    private void handleConnectionFailure(ConnectionState state) {
        if (!running || suppressAutoReconnect || serviceStartFailed) {
            cancelReconnect();
            return;
        }
        if (!RelaySessionManager.hasWatchDemand()) {
            cancelReconnect();
            return;
        }
        if (ble != null && !ble.hasRequiredPermissions(this)) {
            cancelReconnect();
            return;
        }
        if (reconnectRunnable != null) return;
        long delay = retryPolicy.delayForAttempt(retryAttempt);
        if (delay < 0L) {
            retriesExhausted = true;
            return;
        }
        retryAttempt++;
        Diag.i(this, "RELAY", "nova tentativa " + retryAttempt + "/" + retryPolicy.maxAttempts()
                + " em " + delay + "ms");
        reconnectRunnable = new Runnable() {
            @Override
            public void run() {
                reconnectRunnable = null;
                if (!running || suppressAutoReconnect || serviceStartFailed) return;
                if (!RelaySessionManager.hasWatchDemand()) {
                    cancelReconnect();
                    stopForegroundCompat();
                    stopSelf();
                    return;
                }
                ensureConnected();
                syncStatus();
                updateNotification();
            }
        };
        handler.postDelayed(reconnectRunnable, delay);
    }

    private void cancelReconnect() {
        if (reconnectRunnable != null) {
            handler.removeCallbacks(reconnectRunnable);
            reconnectRunnable = null;
        }
    }

    private void syncStatus() {
        if (!running || ble == null) return;
        if (!RelaySessionManager.hasWatchDemand()) return;
        String raw = RelayState.current(this);
        String effective = RelayStatusCoalescer.effectiveState(
                raw,
                true,
                reconnectRunnable != null,
                retriesExhausted);
        RelayMessenger.publishStatus(this, effective);
    }

    @Override
    public void onStateChanged(ConnectionState state, String message) {
        handler.post(() -> {
            if (!running || state == null) return;
            if (!RelaySessionManager.hasWatchDemand() || suppressAutoReconnect || serviceStartFailed) {
                cancelReconnect();
                return;
            }
            if (state == ConnectionState.READY) {
                cancelReconnect();
                retryAttempt = 0;
                retriesExhausted = false;
            } else if (state == ConnectionState.CONNECTING
                    || state == ConnectionState.DISCOVERING
                    || state == ConnectionState.SCANNING) {
                // A connection is already in flight; no extra retry timer is needed.
                cancelReconnect();
            } else if (state == ConnectionState.ERROR
                    || state == ConnectionState.DISCONNECTED
                    || state == ConnectionState.BLUETOOTH_OFF) {
                handleConnectionFailure(state);
            }
            updateNotification();
            syncStatus();
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Foreground notification
    // ---------------------------------------------------------------------------------------------

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Sess\u00e3o do rel\u00f3gio", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Mant\u00e9m a conex\u00e3o apenas durante uma sess\u00e3o aberta no rel\u00f3gio");
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private boolean ensureForeground() {
        if (foregroundStarted) return true;
        Notification notification = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            foregroundStarted = true;
            lastNotificationText = statusText();
            return true;
        } catch (RuntimeException e) {
            Diag.w(this, "RELAY", "falha ao iniciar foreground: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void updateNotification() {
        if (!foregroundStarted) return;
        String text = statusText();
        if (text.equals(lastNotificationText)) return;
        lastNotificationText = text;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            nm.notify(NOTIFICATION_ID, buildNotification());
        } catch (RuntimeException ignored) {
        }
    }

    private void stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            //noinspection deprecation
            stopForeground(true);
        }
        foregroundStarted = false;
        lastNotificationText = null;
    }

    private String statusText() {
        ConnectionState state = ble != null ? ble.getState() : ConnectionState.DISCONNECTED;
        if (state == ConnectionState.READY) {
            return "Conectado ao m\u00f3dulo \u2014 sess\u00e3o do rel\u00f3gio ativa";
        }
        if (state == ConnectionState.CONNECTING
                || state == ConnectionState.DISCOVERING
                || state == ConnectionState.SCANNING) {
            return "Conectando ao m\u00f3dulo\u2026";
        }
        if (ble != null && !ble.hasRequiredPermissions(this)) {
            return "Permiss\u00e3o de Bluetooth necess\u00e1ria";
        }
        if (ble != null && !ble.isBluetoothEnabled()) {
            return "Bluetooth desligado";
        }
        if (retriesExhausted) {
            return "Falha ao conectar \u2014 abra o app no rel\u00f3gio novamente";
        }
        return "Reconectando ao m\u00f3dulo\u2026";
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent disconnectIntent = new Intent(this, RelayService.class);
        disconnectIntent.setAction(ACTION_DISCONNECT);
        PendingIntent disconnectPi = PendingIntent.getService(this, 1, disconnectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        builder.setSmallIcon(R.drawable.ic_stat_abccar)
                .setContentTitle("ABC Car+ \u2014 sess\u00e3o do rel\u00f3gio")
                .setContentText(statusText())
                .setStyle(new Notification.BigTextStyle().bigText(statusText()))
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ic_stat_abccar),
                        "Desconectar", disconnectPi).build());
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_LOW);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }
}
