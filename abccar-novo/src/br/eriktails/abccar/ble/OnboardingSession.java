package br.eriktails.abccar.ble;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Prefs;
import br.eriktails.abccar.core.Protocol;

/**
 * Handshake de sincronização/onboarding com o módulo.
 *
 * Fluxo: aguarda SYNCHRONIZE_ACCEPT -> envia SYNCHRONIZE -> aguarda SYNCHRONIZE_SUCCESS ->
 * consulta recursos (GET_FEATURES) -> coleta recursos até GET_FEATURES_STOP (ou timeout legado).
 */
public final class OnboardingSession {

    public interface Callback {
        void onProgress(String message);

        void onSyncComplete(int controlType, boolean needsCalibration);

        void onFailed(String reason);
    }

    private static final long HANDSHAKE_TIMEOUT_MS = 6000L;
    private static final long FEATURES_TIMEOUT_MS = 5000L;

    private static final int CONTROL_TYPE_COLOR = 1;
    private static final int CONTROL_TYPE_LIGHT_AND_SENSOR = 2;
    private static final int CONTROL_TYPE_SENSOR = 3;
    private static final int CONTROL_TYPE_OLD = 4;
    private static final int CONTROL_TYPE_UNKNOWN = -1;

    private static final String MSG_WAITING_SYNC = "Aguardando sincronização...";
    private static final String MSG_SYNCING = "Sincronizando...";
    private static final String MSG_QUERYING_FEATURES = "Consultando recursos do módulo...";
    private static final String MSG_SYNC_TIMEOUT = "Tempo esgotado na sincronização";
    private static final String MSG_SYNC_REFUSED = "O módulo recusou a sincronização";
    private static final String MSG_CONNECTION_LOST = "Conexão perdida durante a sincronização";
    private static final String MSG_NOT_READY = "Dispositivo não está pronto para a sincronização";
    private static final String MSG_NO_IDENTIFIER = "Não foi possível obter o identificador do dispositivo";

    private final Context appContext;
    private final BleManager ble;
    private final Callback callback;
    private final Handler mainHandler;

    private final BleManager.Listener bleListener = new BleManager.Listener() {
        @Override
        public void onStateChanged(ConnectionState state, String message) {
            if (state == ConnectionState.DISCONNECTED
                    || state == ConnectionState.ERROR
                    || state == ConnectionState.BLUETOOTH_OFF) {
                fail(MSG_CONNECTION_LOST);
            }
        }

        @Override
        public void onNotification(byte[] value) {
            handleNotification(value);
        }
    };

    private final Runnable handshakeTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            handleHandshakeTimeout();
        }
    };

    private final Runnable featuresTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            handleFeaturesTimeout();
        }
    };

    private boolean started;
    private boolean cancelled;
    private boolean finished;
    private boolean accepted;
    private boolean featuresRequested;
    private boolean syncDelivered;
    private boolean finalDelivered;

    private final Set<Byte> features = new LinkedHashSet<>();
    private byte[] deviceId;
    private int controlType = CONTROL_TYPE_UNKNOWN;

    public OnboardingSession(Context context, BleManager ble, Callback callback) {
        Context app = context != null ? context.getApplicationContext() : null;
        this.appContext = app != null ? app : context;
        this.ble = ble;
        this.callback = callback;
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public synchronized void start() {
        if (started || cancelled || finished) {
            return;
        }
        started = true;
        if (ble == null || !ble.isReady()) {
            fail(MSG_NOT_READY);
            return;
        }
        if (deviceId == null) {
            try {
                Prefs prefs = Prefs.get(appContext);
                deviceId = prefs != null ? prefs.getDeviceIdentifier() : null;
            } catch (RuntimeException e) {
                deviceId = null;
            }
        }
        if (deviceId == null || deviceId.length == 0) {
            fail(MSG_NO_IDENTIFIER);
            return;
        }
        accepted = false;
        featuresRequested = false;
        syncDelivered = false;
        finalDelivered = false;
        features.clear();
        controlType = CONTROL_TYPE_UNKNOWN;

        ble.addListener(bleListener);
        notifyProgress(MSG_WAITING_SYNC);
        mainHandler.removeCallbacks(handshakeTimeoutRunnable);
        mainHandler.removeCallbacks(featuresTimeoutRunnable);
        mainHandler.postDelayed(handshakeTimeoutRunnable, HANDSHAKE_TIMEOUT_MS);

        // Replay das notificações recebidas antes de a sessão registrar o listener
        // (ex.: o módulo envia o aceite logo após o descriptor write ser concluído).
        List<byte[]> buffered = ble.getBufferedNotifications();
        Diag.i(appContext, "SYNC", "sessão iniciada; notificações em buffer=" + buffered.size());
        for (byte[] pending : buffered) {
            if (cancelled || finished || syncDelivered || finalDelivered) break;
            handleNotification(pending);
        }
    }

    public synchronized void sendCalibrationAndComplete() {
        if (cancelled || finished || finalDelivered) {
            return;
        }
        cancelTimeoutsLocked();
        unregisterListenerLocked();
        if (deviceId == null) {
            try {
                Prefs prefs = Prefs.get(appContext);
                deviceId = prefs != null ? prefs.getDeviceIdentifier() : null;
            } catch (RuntimeException e) {
                deviceId = null;
            }
        }
        boolean written = false;
        if (ble != null && deviceId != null && deviceId.length > 0) {
            written = ble.write(Protocol.commandFrame(deviceId, Command.CALIBRATE));
        }
        int finalType = controlType >= 0 ? controlType : CONTROL_TYPE_OLD;
        Diag.i(appContext, "SYNC", "calibração enviada=" + written + " tipo=" + finalType);
        controlType = finalType;
        syncDelivered = true;
        finalDelivered = true;
        if (callback != null) {
            callback.onSyncComplete(finalType, false);
        }
    }

    public synchronized void cancel() {
        if (cancelled) {
            return;
        }
        cancelled = true;
        cancelTimeoutsLocked();
        unregisterListenerLocked();
    }

    // ---------------------------------------------------------------------------------------------
    // Handshake
    // ---------------------------------------------------------------------------------------------

    private synchronized void handleNotification(byte[] value) {
        if (value == null || value.length == 0) {
            return;
        }
        if (cancelled || finished || syncDelivered || finalDelivered) {
            return;
        }
        final byte first = value[0];
        Diag.i(appContext, "SYNC", "notificação len=" + value.length
                + " first=0x" + String.format(Locale.US, "%02X", first & 0xFF)
                + " accepted=" + accepted + " featuresRequested=" + featuresRequested);

        if (first == 0) {
            fail(MSG_SYNC_REFUSED);
            return;
        }
        if (first == Command.SYNCHRONIZE_ACCEPT.value() && !accepted) {
            accepted = true;
            mainHandler.removeCallbacks(handshakeTimeoutRunnable);
            mainHandler.postDelayed(handshakeTimeoutRunnable, HANDSHAKE_TIMEOUT_MS);
            notifyProgress(MSG_SYNCING);
            boolean written = ble.write(Protocol.commandFrame(deviceId, Command.SYNCHRONIZE));
            Diag.i(appContext, "SYNC", "aceite recebido; SYNCHRONIZE enfileirado=" + written);
            return;
        }
        if (first == Command.SYNCHRONIZE_SUCCESS.value() && !featuresRequested) {
            featuresRequested = true;
            mainHandler.removeCallbacks(handshakeTimeoutRunnable);
            notifyProgress(MSG_QUERYING_FEATURES);
            boolean written = ble.write(Protocol.featureQueryFrame(deviceId));
            Diag.i(appContext, "SYNC", "sincronização concluída; GET_FEATURES enfileirado=" + written);
            mainHandler.removeCallbacks(featuresTimeoutRunnable);
            mainHandler.postDelayed(featuresTimeoutRunnable, FEATURES_TIMEOUT_MS);
        }
        if (!featuresRequested) {
            return;
        }
        for (byte b : value) {
            if (b == Command.COLOR_INSTALLED.value() || b == Command.SENSOR_INSTALLED.value()) {
                features.add(b);
            } else if (b == Command.GET_FEATURES_STOP.value()) {
                finishFeatures();
                return;
            } else if (b == (byte) 0xFF) {
                finishLegacy();
                return;
            }
        }
    }

    private synchronized void handleHandshakeTimeout() {
        if (cancelled || finished || syncDelivered || finalDelivered || featuresRequested) {
            return;
        }
        fail(MSG_SYNC_TIMEOUT);
    }

    private synchronized void handleFeaturesTimeout() {
        if (cancelled || finished || syncDelivered || finalDelivered) {
            return;
        }
        finishLegacy();
    }

    private void finishFeatures() {
        if (cancelled || finished || syncDelivered || finalDelivered) {
            return;
        }
        cancelTimeoutsLocked();
        unregisterListenerLocked();

        int type;
        boolean needsCalibration;
        if (features.size() >= 2) {
            type = CONTROL_TYPE_LIGHT_AND_SENSOR;
            needsCalibration = false;
        } else if (features.isEmpty()) {
            type = CONTROL_TYPE_UNKNOWN;
            needsCalibration = true;
        } else {
            byte only = features.iterator().next();
            if (only == Command.SENSOR_INSTALLED.value()) {
                type = CONTROL_TYPE_SENSOR;
            } else {
                type = CONTROL_TYPE_COLOR;
            }
            needsCalibration = false;
        }
        controlType = type;
        syncDelivered = true;
        Diag.i(appContext, "SYNC", "recursos=" + features.size() + " tipo=" + type + " precisaCalibrar=" + needsCalibration);
        if (callback != null) {
            callback.onSyncComplete(type, needsCalibration);
        }
    }

    private void finishLegacy() {
        if (cancelled || finished || syncDelivered || finalDelivered) {
            return;
        }
        cancelTimeoutsLocked();
        unregisterListenerLocked();
        controlType = CONTROL_TYPE_OLD;
        syncDelivered = true;
        Diag.i(appContext, "SYNC", "modo legado/controle antigo detectado (tipo=4)");
        if (callback != null) {
            callback.onSyncComplete(CONTROL_TYPE_OLD, true);
        }
    }

    private void fail(String reason) {
        if (cancelled || finished || syncDelivered || finalDelivered) {
            return;
        }
        Diag.e(appContext, "SYNC", "falha: " + reason, null);
        finished = true;
        cancelTimeoutsLocked();
        unregisterListenerLocked();
        if (callback != null) {
            callback.onFailed(reason);
        }
    }

    private void notifyProgress(String message) {
        if (callback != null) {
            callback.onProgress(message);
        }
    }

    private void cancelTimeoutsLocked() {
        mainHandler.removeCallbacks(handshakeTimeoutRunnable);
        mainHandler.removeCallbacks(featuresTimeoutRunnable);
    }

    private void unregisterListenerLocked() {
        if (ble != null) {
            ble.removeListener(bleListener);
        }
    }
}
