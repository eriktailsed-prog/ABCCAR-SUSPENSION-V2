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
 * Foreground service that keeps the BLE connection to the module alive while
 * the phone app is in the background, so the watch can use the phone as a relay.
 * It only connects/reconnects GATT; it never sends movement commands by itself.
 */
public class RelayService extends Service implements BleManager.Listener {

    public static final String ACTION_DISCONNECT = "br.eriktails.abccar.relay.ACTION_DISCONNECT";
    private static final String CHANNEL_ID = "abccar_relay";
    private static final int NOTIFICATION_ID = 4201;
    private static final long RECONNECT_DELAY_MS = 3000L;

    private static volatile boolean running;
    private static volatile boolean suppressAutoReconnect;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BleManager ble;
    private Prefs prefs;
    private Runnable reconnectRunnable;
    private boolean foregroundStarted;

    public static boolean isRunning() {
        return running;
    }

    /** True after the user explicitly disconnected; MainActivity must not auto-reconnect then. */
    public static boolean isSuppressingReconnect() {
        return suppressAutoReconnect;
    }

    public static void start(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        suppressAutoReconnect = false;
        try {
            Intent intent = new Intent(app, RelayService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent);
            } else {
                app.startService(intent);
            }
        } catch (RuntimeException e) {
            Diag.w(app, "RELAY", "não foi possível iniciar serviço: " + e.getClass().getSimpleName());
        }
    }

    /** Stops the relay service and disconnects BLE without scheduling auto-reconnect. */
    public static void stopAndDisconnect(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        suppressAutoReconnect = true;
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
        running = true;
        ble = BleManager.getInstance(this);
        prefs = Prefs.get(this);
        ble.addListener(this);
        createNotificationChannel();
        Diag.i(this, "RELAY", "serviço de retransmissão criado");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_DISCONNECT.equals(intent.getAction())) {
            suppressAutoReconnect = true;
            cancelReconnect();
            if (ble != null) ble.disconnect();
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }
        ensureForeground();
        ensureConnected();
        RelayMessenger.broadcastStatus(this);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        cancelReconnect();
        running = false;
        foregroundStarted = false;
        if (ble != null) {
            ble.removeListener(this);
        }
        Diag.i(this, "RELAY", "serviço de retransmissão encerrado");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Connection maintenance (never writes commands)
    // ---------------------------------------------------------------------------------------------

    private void ensureConnected() {
        if (ble == null || prefs == null) return;
        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) {
            updateNotification();
            return;
        }
        if (!ble.hasRequiredPermissions(this) || !ble.isBluetoothEnabled()) {
            updateNotification();
            scheduleReconnect();
            return;
        }
        ConnectionState state = ble.getState();
        if (state != ConnectionState.READY
                && state != ConnectionState.CONNECTING
                && state != ConnectionState.DISCOVERING
                && state != ConnectionState.SCANNING) {
            Diag.i(this, "RELAY", "mantendo conexão em segundo plano; conectando ao módulo salvo");
            try {
                ble.connect(this, address.trim());
            } catch (RuntimeException e) {
                Diag.w(this, "RELAY", "falha ao conectar em segundo plano: " + e.getClass().getSimpleName());
            }
            updateNotification();
        }
    }

    private void scheduleReconnect() {
        if (suppressAutoReconnect || reconnectRunnable != null) return;
        if (prefs == null) return;
        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) return;
        reconnectRunnable = new Runnable() {
            @Override
            public void run() {
                reconnectRunnable = null;
                if (suppressAutoReconnect) return;
                ensureConnected();
                ConnectionState state = ble != null ? ble.getState() : ConnectionState.DISCONNECTED;
                if (state != ConnectionState.READY
                        && state != ConnectionState.CONNECTING
                        && state != ConnectionState.DISCOVERING
                        && state != ConnectionState.SCANNING) {
                    scheduleReconnect();
                }
            }
        };
        handler.postDelayed(reconnectRunnable, RECONNECT_DELAY_MS);
    }

    private void cancelReconnect() {
        if (reconnectRunnable != null) {
            handler.removeCallbacks(reconnectRunnable);
            reconnectRunnable = null;
        }
    }

    @Override
    public void onStateChanged(ConnectionState state, String message) {
        handler.post(() -> {
            if (state == null) return;
            if (state == ConnectionState.READY) {
                cancelReconnect();
            } else if (state == ConnectionState.ERROR
                    || state == ConnectionState.DISCONNECTED
                    || state == ConnectionState.BLUETOOTH_OFF) {
                if (!suppressAutoReconnect) {
                    scheduleReconnect();
                }
            } else if (state == ConnectionState.CONNECTING
                    || state == ConnectionState.DISCOVERING
                    || state == ConnectionState.SCANNING) {
                cancelReconnect();
            }
            updateNotification();
            RelayMessenger.broadcastStatus(this);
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
                CHANNEL_ID, "Conexão em segundo plano", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Mantém a conexão com o módulo ABC Car para o relógio");
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private void ensureForeground() {
        Notification notification = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            foregroundStarted = true;
        } catch (RuntimeException e) {
            Diag.w(this, "RELAY", "falha ao iniciar foreground: " + e.getClass().getSimpleName());
        }
    }

    private void updateNotification() {
        if (!foregroundStarted) return;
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
    }

    private String statusText() {
        ConnectionState state = ble != null ? ble.getState() : ConnectionState.DISCONNECTED;
        if (state == ConnectionState.READY) {
            return "Conectado ao módulo • pronto para o relógio";
        }
        if (state == ConnectionState.CONNECTING
                || state == ConnectionState.DISCOVERING
                || state == ConnectionState.SCANNING) {
            return "Reconectando ao módulo…";
        }
        if (ble != null && !ble.hasRequiredPermissions(this)) {
            return "Permissão de Bluetooth necessária";
        }
        if (ble != null && !ble.isBluetoothEnabled()) {
            return "Bluetooth desligado";
        }
        return "Desconectado do módulo";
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
                .setContentTitle("ABC Car+ em segundo plano")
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
