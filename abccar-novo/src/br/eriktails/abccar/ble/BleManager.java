package br.eriktails.abccar.ble;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Protocol;

/**
 * Gerenciador único de BLE do aplicativo: busca, conexão GATT, ativação de notificações
 * e fila serializada de escritas.
 */
public final class BleManager {

    public interface Listener {
        void onStateChanged(ConnectionState state, String message);

        default void onScanResults(List<BleDevice> devices) {
        }

        default void onScanFinished(List<BleDevice> devices) {
        }

        default void onNotification(byte[] value) {
        }

        default void onWriteResult(boolean success) {
        }

        default void onCharacteristicRead(java.util.UUID serviceUuid, java.util.UUID characteristicUuid,
                                          byte[] value, int status) {
        }

        default void onReadFinished() {
        }
    }

    private static final long SCAN_TIMEOUT_MS = 5000L;
    private static final long TARGET_SCAN_TIMEOUT_MS = 5000L;
    private static final long CONNECT_TIMEOUT_MS = 8000L;
    private static final long WRITE_TIMEOUT_MS = 2500L;
    private static final long READ_TIMEOUT_MS = 2500L;

    private static final String MSG_DISCONNECTED = "Desconectado.";
    private static final String MSG_SCANNING = "Buscando dispositivos Bluetooth...";
    private static final String MSG_SEARCHING_TARGET = "Procurando dispositivo...";
    private static final String MSG_CONNECTING = "Conectando ao dispositivo...";
    private static final String MSG_DISCOVERING = "Descobrindo serviços do dispositivo...";
    private static final String MSG_READY = "Conectado.";
    private static final String MSG_BLUETOOTH_OFF = "Bluetooth desativado. Ative o Bluetooth para continuar.";
    private static final String MSG_BLUETOOTH_UNAVAILABLE = "Bluetooth não disponível neste dispositivo.";
    private static final String MSG_SCANNER_UNAVAILABLE = "Scanner Bluetooth indisponível. Verifique se o Bluetooth está ativado.";
    private static final String MSG_PERMISSION = "Sem permissão para usar o Bluetooth. Conceda as permissões necessárias ao aplicativo.";
    private static final String MSG_SCAN_PERMISSION = "Permissão necessária para buscar dispositivos Bluetooth. Conceda as permissões do aplicativo.";
    private static final String MSG_SCAN_START_FAILED = "Não foi possível iniciar a busca por dispositivos Bluetooth.";
    private static final String MSG_DEVICE_NOT_FOUND = "Dispositivo não encontrado. Verifique se está ligado e por perto.";
    private static final String MSG_CONNECT_FAILED = "Não foi possível conectar ao dispositivo.";
    private static final String MSG_CONNECT_TIMEOUT = "Tempo esgotado ao conectar ao dispositivo.";
    private static final String MSG_DISCOVERY_FAILED = "Falha ao descobrir os serviços do dispositivo.";
    private static final String MSG_CHARACTERISTIC_MISSING = "Dispositivo sem característica de comunicação compatível.";
    private static final String MSG_DESCRIPTOR_MISSING = "Dispositivo sem descritor de notificações compatível.";
    private static final String MSG_NOTIFICATION_FAILED = "Falha ao ativar notificações do dispositivo.";
    private static final String MSG_GATT_CONFIG_FAILED = "Falha ao configurar a conexão com o dispositivo.";
    private static final String MSG_CONNECTION_CLOSED = "Conexão encerrada.";
    private static final String MSG_CONNECT_133 = "Falha temporária de conexão Bluetooth (status 133). Feche o app oficial e tente novamente.";
    private static final int MAX_CONNECT_RETRIES = 2;
    private static final long CONNECT_RETRY_DELAY_MS = 800L;

    private static volatile BleManager instance;

    private final Context appContext;
    private final Handler mainHandler;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile ConnectionState state = ConnectionState.DISCONNECTED;
    private volatile String stateMessage = MSG_DISCONNECTED;

    // Busca
    private BluetoothLeScanner scanner;
    private ScanCallback scanCallback;
    private boolean scanning;
    private boolean targetScanning;
    private String targetAddress;
    private LinkedHashMap<String, BleDevice> scanResults = new LinkedHashMap<>();

    // GATT
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic characteristic;
    private int connectionGeneration;
    private String currentAddress;
    private int connectRetryCount;

    // Fila de escrita
    private final ArrayDeque<byte[]> writeQueue = new ArrayDeque<>();
    private boolean writeInFlight;

    // Fila de leitura (diagnóstico passivo de características GATT)
    private final ArrayDeque<BluetoothGattCharacteristic> readQueue = new ArrayDeque<>();
    private BluetoothGattCharacteristic currentRead;

    // Últimas notificações recebidas na conexão atual (para não perder notificações
    // que chegam entre o descriptor write e o início do OnboardingSession).
    private final List<byte[]> notificationBuffer = new ArrayList<>();
    private static final int NOTIFICATION_BUFFER_MAX = 16;
    private static final long DISCOVERY_TIMEOUT_MS = 10000L;

    private final Runnable scanTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            handleScanTimeout();
        }
    };

    private final Runnable targetScanTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            handleTargetScanTimeout();
        }
    };

    private final Runnable connectTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            handleConnectTimeout();
        }
    };

    private final Runnable connectRetryRunnable = new Runnable() {
        @Override
        public void run() {
            retryConnect();
        }
    };

    private final Runnable writeTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            handleWriteTimeout();
        }
    };

    private final Runnable readTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            handleReadTimeout();
        }
    };

    private BleManager(Context context) {
        Context app = context.getApplicationContext();
        this.appContext = app != null ? app : context;
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static BleManager getInstance(Context context) {
        if (instance == null) {
            synchronized (BleManager.class) {
                if (instance == null) {
                    if (context == null) {
                        throw new IllegalArgumentException("Context obrigatório");
                    }
                    instance = new BleManager(context);
                }
            }
        }
        return instance;
    }

    // ---------------------------------------------------------------------------------------------
    // Listeners e estado
    // ---------------------------------------------------------------------------------------------

    public void addListener(Listener l) {
        if (l != null) {
            listeners.addIfAbsent(l);
        }
    }

    public void removeListener(Listener l) {
        if (l != null) {
            listeners.remove(l);
        }
    }

    public ConnectionState getState() {
        return state;
    }

    public String getStateMessage() {
        return stateMessage;
    }

    public boolean isReady() {
        return state == ConnectionState.READY;
    }

    public String getConnectedAddress() {
        synchronized (this) {
            return gatt != null ? currentAddress : null;
        }
    }

    public void clearError() {
        synchronized (this) {
            if (state == ConnectionState.ERROR) {
                setState(ConnectionState.DISCONNECTED, "");
            }
        }
    }

    /** Cópia das notificações recebidas desde o início da conexão atual (mais recente por último). */
    public List<byte[]> getBufferedNotifications() {
        synchronized (this) {
            List<byte[]> copy = new ArrayList<>(notificationBuffer.size());
            for (byte[] b : notificationBuffer) copy.add(b.clone());
            return copy;
        }
    }

    private void setState(ConnectionState newState, String message) {
        final ConnectionState st = newState;
        final String msg = message != null ? message : "";
        Diag.i(appContext, "BLE", "estado=" + st + (msg.isEmpty() ? "" : " (" + msg + ")"));
        state = st;
        stateMessage = msg;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    if (!listeners.contains(l)) {
                        continue;
                    }
                    try {
                        l.onStateChanged(st, msg);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    private void emitScanResults(List<BleDevice> devices) {
        final List<BleDevice> payload = new ArrayList<>(devices);
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    if (!listeners.contains(l)) {
                        continue;
                    }
                    try {
                        l.onScanResults(payload);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    private void emitScanFinished(List<BleDevice> devices) {
        final List<BleDevice> payload = new ArrayList<>(devices);
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    if (!listeners.contains(l)) {
                        continue;
                    }
                    try {
                        l.onScanFinished(payload);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    private void emitNotification(final byte[] value) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    if (!listeners.contains(l)) {
                        continue;
                    }
                    try {
                        l.onNotification(value);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    private void emitWriteResult(final boolean success) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    if (!listeners.contains(l)) {
                        continue;
                    }
                    try {
                        l.onWriteResult(success);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    private void emitReadResult(final UUID serviceUuid, final UUID characteristicUuid,
                                final byte[] value, final int status) {
        final byte[] copy = value != null ? value.clone() : null;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    if (!listeners.contains(l)) {
                        continue;
                    }
                    try {
                        l.onCharacteristicRead(serviceUuid, characteristicUuid, copy, status);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    private void emitReadFinished() {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    if (!listeners.contains(l)) {
                        continue;
                    }
                    try {
                        l.onReadFinished();
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Permissões e rádio
    // ---------------------------------------------------------------------------------------------

    public boolean isBluetoothEnabled() {
        try {
            BluetoothAdapter adapter = getAdapter();
            return adapter != null && adapter.isEnabled() && adapter.getState() == BluetoothAdapter.STATE_ON;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    public boolean hasRequiredPermissions(Context c) {
        Context ctx = resolveContext(c);
        if (ctx == null) {
            return false;
        }
        try {
            boolean granted;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                granted = ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                        && ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
            } else {
                granted = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        && ctx.checkSelfPermission(Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED;
            }
            return granted;
        } catch (RuntimeException e) {
            Diag.e(appContext, "BLE", "erro ao verificar permissões", e);
            return false;
        }
    }

    private Context resolveContext(Context c) {
        if (c != null) {
            return c;
        }
        return appContext;
    }

    private BluetoothAdapter getAdapter() {
        BluetoothManager manager = (BluetoothManager) appContext.getSystemService(Context.BLUETOOTH_SERVICE);
        return manager != null ? manager.getAdapter() : null;
    }

    private boolean checkRadioLocked() {
        try {
            BluetoothAdapter adapter = getAdapter();
            if (adapter == null) {
                setState(ConnectionState.BLUETOOTH_OFF, MSG_BLUETOOTH_UNAVAILABLE);
                return false;
            }
            if (!adapter.isEnabled() || adapter.getState() != BluetoothAdapter.STATE_ON) {
                Diag.w(appContext, "BLE", "rádio Bluetooth desligado/indisponível state=" + adapter.getState());
                setState(ConnectionState.BLUETOOTH_OFF, MSG_BLUETOOTH_OFF);
                return false;
            }
            return true;
        } catch (RuntimeException e) {
            setState(ConnectionState.ERROR, MSG_PERMISSION);
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Busca
    // ---------------------------------------------------------------------------------------------

    public void startScan(Context c) {
        Context ctx = resolveContext(c);
        synchronized (this) {
            if (state == ConnectionState.CONNECTING
                    || state == ConnectionState.DISCOVERING
                    || state == ConnectionState.READY) {
                return;
            }
            if (!hasRequiredPermissions(ctx)) {
                stopScanCallbackLocked();
                setState(ConnectionState.ERROR, MSG_SCAN_PERMISSION);
                return;
            }
            if (!checkRadioLocked()) {
                stopScanCallbackLocked();
                return;
            }
            BluetoothLeScanner leScanner;
            try {
                BluetoothAdapter adapter = getAdapter();
                leScanner = adapter != null ? adapter.getBluetoothLeScanner() : null;
            } catch (RuntimeException e) {
                stopScanCallbackLocked();
                setState(ConnectionState.ERROR, MSG_PERMISSION);
                return;
            }
            if (leScanner == null) {
                stopScanCallbackLocked();
                setState(ConnectionState.BLUETOOTH_OFF, MSG_SCANNER_UNAVAILABLE);
                return;
            }

            stopScanCallbackLocked();
            scanResults = new LinkedHashMap<>();
            scanner = leScanner;
            scanning = true;
            targetScanning = false;

            ScanCallback cb = new ScanCallback() {
                @Override
                public void onScanResult(int callbackType, ScanResult result) {
                    if (result != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                handlePublicScanResult(result);
                            }
                        });
                    }
                }

                @Override
                public void onBatchScanResults(List<ScanResult> results) {
                    if (results == null) {
                        return;
                    }
                    for (final ScanResult r : results) {
                        if (r != null) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    handlePublicScanResult(r);
                                }
                            });
                        }
                    }
                }

                @Override
                public void onScanFailed(int errorCode) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            handleScanFailed();
                        }
                    });
                }
            };
            scanCallback = cb;
            setState(ConnectionState.SCANNING, MSG_SCANNING);
            Diag.i(appContext, "SCAN", "startScan público solicitado (sem filtro de serviço)");
            try {
                leScanner.startScan(null, new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
            } catch (RuntimeException e) {
                scanCallback = null;
                scanner = null;
                scanning = false;
                setState(ConnectionState.ERROR, e instanceof SecurityException ? MSG_PERMISSION : MSG_SCAN_START_FAILED);
                return;
            }
            mainHandler.removeCallbacks(scanTimeoutRunnable);
            mainHandler.postDelayed(scanTimeoutRunnable, SCAN_TIMEOUT_MS);
        }
    }

    public void stopScan() {
        List<BleDevice> snapshot;
        synchronized (this) {
            snapshot = finishPublicScanLocked("Busca interrompida.");
        }
        if (snapshot != null) {
            emitScanFinished(snapshot);
        }
    }

    private List<BleDevice> finishPublicScanLocked(String disconnectedMessage) {
        if (!scanning) {
            return null;
        }
        List<BleDevice> snapshot = new ArrayList<>(scanResults.values());
        mainHandler.removeCallbacks(scanTimeoutRunnable);
        ScanCallback cb = scanCallback;
        BluetoothLeScanner s = scanner;
        scanCallback = null;
        scanner = null;
        scanning = false;
        if (cb != null && s != null) {
            try {
                s.stopScan(cb);
            } catch (RuntimeException ignored) {
            }
        }
        if (state == ConnectionState.SCANNING) {
            setState(ConnectionState.DISCONNECTED, disconnectedMessage);
        }
        return snapshot;
    }

    private void stopScanCallbackLocked() {
        mainHandler.removeCallbacks(scanTimeoutRunnable);
        mainHandler.removeCallbacks(targetScanTimeoutRunnable);
        ScanCallback cb = scanCallback;
        BluetoothLeScanner s = scanner;
        scanCallback = null;
        scanner = null;
        scanning = false;
        targetScanning = false;
        if (cb != null && s != null) {
            try {
                s.stopScan(cb);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void handlePublicScanResult(ScanResult result) {
        BluetoothDevice device = result.getDevice();
        if (device == null) {
            return;
        }
        String address;
        try {
            address = device.getAddress();
        } catch (RuntimeException e) {
            return;
        }
        if (address == null || address.isEmpty()) {
            return;
        }
        String name;
        try {
            name = device.getName();
        } catch (RuntimeException e) {
            name = null;
        }
        if (name == null || name.trim().isEmpty()) {
            name = address;
        }
        BleDevice updated = new BleDevice(name, address, result.getRssi());
        List<BleDevice> snapshot;
        synchronized (this) {
            if (!scanning) {
                return;
            }
            if (!scanResults.containsKey(address)) {
                Diag.i(appContext, "SCAN", "dispositivo encontrado name=" + name + " addr=" + address + " rssi=" + result.getRssi());
            }
            scanResults.put(address, updated);
            snapshot = new ArrayList<>(scanResults.values());
        }
        emitScanResults(snapshot);
    }

    private void handleScanTimeout() {
        List<BleDevice> snapshot;
        synchronized (this) {
            snapshot = finishPublicScanLocked("Busca concluída.");
        }
        if (snapshot != null) {
            emitScanFinished(snapshot);
        }
    }

    private void handleScanFailed() {
        List<BleDevice> snapshot;
        synchronized (this) {
            if (!scanning) {
                return;
            }
            Diag.e(appContext, "SCAN", "onScanFailed", null);
            snapshot = new ArrayList<>(scanResults.values());
            mainHandler.removeCallbacks(scanTimeoutRunnable);
            ScanCallback cb = scanCallback;
            scanCallback = null;
            scanner = null;
            scanning = false;
            if (cb != null) {
                try {
                    BluetoothLeScanner s = getScannerQuietly();
                    if (s != null) {
                        s.stopScan(cb);
                    }
                } catch (RuntimeException ignored) {
                }
            }
            setState(ConnectionState.ERROR, MSG_SCAN_START_FAILED);
        }
        emitScanFinished(snapshot);
    }

    private BluetoothLeScanner getScannerQuietly() {
        try {
            BluetoothAdapter adapter = getAdapter();
            return adapter != null ? adapter.getBluetoothLeScanner() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Conexão
    // ---------------------------------------------------------------------------------------------

    public void connect(Context c, String address) {
        Context ctx = resolveContext(c);
        Diag.i(appContext, "BLE", "connect() chamado para addr=" + address);
        if (address == null || address.trim().isEmpty()) {
            setState(ConnectionState.ERROR, "Endereço do dispositivo inválido.");
            return;
        }
        if (!hasRequiredPermissions(ctx)) {
            setState(ConnectionState.ERROR, MSG_PERMISSION);
            return;
        }
        synchronized (this) {
            if (!checkRadioLocked()) {
                return;
            }
            prepareForConnectLocked();
            currentAddress = address;
            BluetoothDevice target = findConnectedDeviceLocked(address);
            if (target != null) {
                armConnectTimeoutLocked();
                startGattConnectionLocked(target);
            } else {
                startTargetScanLocked(address);
            }
        }
    }

    public void connectToDevice(Context c, BleDevice device) {
        Context ctx = resolveContext(c);
        Diag.i(appContext, "BLE", "connectToDevice() name=" + (device != null ? device.name : "null")
                + " addr=" + (device != null ? device.address : "null"));
        if (device == null || device.address == null || device.address.trim().isEmpty()) {
            setState(ConnectionState.ERROR, "Dispositivo inválido.");
            return;
        }
        if (!hasRequiredPermissions(ctx)) {
            setState(ConnectionState.ERROR, MSG_PERMISSION);
            return;
        }
        synchronized (this) {
            if (!checkRadioLocked()) {
                return;
            }
            prepareForConnectLocked();
            BluetoothDevice remote = null;
            try {
                BluetoothAdapter adapter = getAdapter();
                if (adapter == null) {
                    setState(ConnectionState.BLUETOOTH_OFF, MSG_BLUETOOTH_UNAVAILABLE);
                    return;
                }
                remote = adapter.getRemoteDevice(device.address);
            } catch (IllegalArgumentException e) {
                setState(ConnectionState.ERROR, "Endereço do dispositivo inválido.");
            } catch (RuntimeException e) {
                setState(ConnectionState.ERROR, MSG_PERMISSION);
            }
            if (remote == null) {
                return;
            }
            currentAddress = device.address;
            armConnectTimeoutLocked();
            startGattConnectionLocked(remote);
        }
    }

    private void prepareForConnectLocked() {
        stopScanCallbackLocked();
        mainHandler.removeCallbacks(connectTimeoutRunnable);
        mainHandler.removeCallbacks(connectRetryRunnable);
        connectRetryCount = 0;
        dropWriteQueueLocked();
        closeCurrentGattLocked(true);
        notificationBuffer.clear();
    }

    private void retryConnect() {
        synchronized (this) {
            if (state != ConnectionState.CONNECTING || currentAddress == null
                    || currentAddress.trim().isEmpty()) {
                return;
            }
            Diag.i(appContext, "GATT", "executando reconexão automática addr=" + currentAddress
                    + " tentativa=" + (connectRetryCount + 1));
            try {
                BluetoothAdapter adapter = getAdapter();
                if (adapter == null) {
                    failActiveGattLocked(MSG_BLUETOOTH_UNAVAILABLE);
                    return;
                }
                BluetoothDevice remote = adapter.getRemoteDevice(currentAddress);
                armConnectTimeoutLocked();
                startGattConnectionLocked(remote);
            } catch (RuntimeException e) {
                Diag.e(appContext, "GATT", "falha ao iniciar reconexão automática", e);
                failActiveGattLocked(MSG_CONNECT_FAILED);
            }
        }
    }

    private void armConnectTimeoutLocked() {
        mainHandler.removeCallbacks(connectTimeoutRunnable);
        mainHandler.postDelayed(connectTimeoutRunnable, CONNECT_TIMEOUT_MS);
    }

    private BluetoothDevice findConnectedDeviceLocked(String address) {
        try {
            BluetoothManager manager = (BluetoothManager) appContext.getSystemService(Context.BLUETOOTH_SERVICE);
            if (manager == null) {
                return null;
            }
            List<BluetoothDevice> connected = manager.getConnectedDevices(BluetoothGatt.GATT);
            if (connected == null) {
                return null;
            }
            for (BluetoothDevice d : connected) {
                if (d != null && address.equalsIgnoreCase(d.getAddress())) {
                    return d;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private void startTargetScanLocked(final String address) {
        BluetoothLeScanner leScanner;
        try {
            BluetoothAdapter adapter = getAdapter();
            leScanner = adapter != null ? adapter.getBluetoothLeScanner() : null;
        } catch (RuntimeException e) {
            setState(ConnectionState.ERROR, MSG_PERMISSION);
            return;
        }
        if (leScanner == null) {
            setState(ConnectionState.BLUETOOTH_OFF, MSG_SCANNER_UNAVAILABLE);
            return;
        }
        targetAddress = address;
        scanner = leScanner;
        targetScanning = true;
        scanning = false;
        Diag.i(appContext, "BLE", "scan direcionado iniciado para addr=" + address);

        ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                if (result != null) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            handleTargetScanResult(result);
                        }
                    });
                }
            }

            @Override
            public void onBatchScanResults(List<ScanResult> results) {
                if (results == null) {
                    return;
                }
                for (final ScanResult r : results) {
                    if (r != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                handleTargetScanResult(r);
                            }
                        });
                    }
                }
            }

            @Override
            public void onScanFailed(int errorCode) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleTargetScanFailed();
                    }
                });
            }
        };
        scanCallback = cb;
        setState(ConnectionState.CONNECTING, MSG_SEARCHING_TARGET);
        try {
            leScanner.startScan(null, new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
        } catch (RuntimeException e) {
            scanCallback = null;
            scanner = null;
            targetScanning = false;
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            setState(ConnectionState.ERROR, e instanceof SecurityException ? MSG_PERMISSION : MSG_DEVICE_NOT_FOUND);
            return;
        }
        mainHandler.removeCallbacks(targetScanTimeoutRunnable);
        mainHandler.postDelayed(targetScanTimeoutRunnable, TARGET_SCAN_TIMEOUT_MS);
        armConnectTimeoutLocked();
    }

    private void handleTargetScanResult(ScanResult result) {
        BluetoothDevice device = result.getDevice();
        if (device == null) {
            return;
        }
        String address;
        try {
            address = device.getAddress();
        } catch (RuntimeException e) {
            return;
        }
        if (address == null) {
            return;
        }
        synchronized (this) {
            if (!targetScanning || targetAddress == null || !targetAddress.equalsIgnoreCase(address)) {
                return;
            }
            Diag.i(appContext, "BLE", "dispositivo alvo encontrado no scan addr=" + address);
            stopScanCallbackLocked();
            startGattConnectionLocked(device);
        }
    }

    private void handleTargetScanTimeout() {
        synchronized (this) {
            if (!targetScanning) {
                return;
            }
            stopScanCallbackLocked();
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            currentAddress = null;
            setState(ConnectionState.ERROR, MSG_DEVICE_NOT_FOUND);
        }
    }

    private void handleTargetScanFailed() {
        synchronized (this) {
            if (!targetScanning) {
                return;
            }
            stopScanCallbackLocked();
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            currentAddress = null;
            setState(ConnectionState.ERROR, MSG_DEVICE_NOT_FOUND);
        }
    }

    @SuppressWarnings("deprecation")
    private void startGattConnectionLocked(BluetoothDevice device) {
        final int gen = connectionGeneration;
        Diag.i(appContext, "GATT", "connectGatt(autoConnect=false) addr=" + device.getAddress()
                + " bondState=" + device.getBondState());
        setState(ConnectionState.CONNECTING, MSG_CONNECTING);
        BluetoothGattCallback callback = new BluetoothGattCallback() {
            @Override
            public void onConnectionStateChange(final BluetoothGatt g, final int status, final int newState) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleConnectionStateChange(gen, g, status, newState);
                    }
                });
            }

            @Override
            public void onServicesDiscovered(final BluetoothGatt g, final int status) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleServicesDiscovered(gen, g, status);
                    }
                });
            }

            @Override
            public void onDescriptorWrite(final BluetoothGatt g, BluetoothGattDescriptor descriptor, final int status) {
                final UUID uuid = descriptor != null ? descriptor.getUuid() : null;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleDescriptorWrite(gen, g, uuid, status);
                    }
                });
            }

            @Override
            public void onCharacteristicWrite(final BluetoothGatt g, BluetoothGattCharacteristic ch, final int status) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleCharacteristicWrite(gen, g, status);
                    }
                });
            }

            @Override
            public void onCharacteristicRead(final BluetoothGatt g, BluetoothGattCharacteristic ch, final byte[] value, int status) {
                final byte[] copy = value != null ? value.clone() : null;
                final UUID uuid = ch != null ? ch.getUuid() : null;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleCharacteristicRead(gen, g, uuid, copy, status);
                    }
                });
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onCharacteristicRead(final BluetoothGatt g, BluetoothGattCharacteristic ch, int status) {
                if (ch == null) {
                    return;
                }
                byte[] value = ch.getValue();
                final byte[] copy = value != null ? value.clone() : null;
                final UUID uuid = ch.getUuid();
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleCharacteristicRead(gen, g, uuid, copy, status);
                    }
                });
            }

            @Override
            public void onCharacteristicChanged(final BluetoothGatt g, BluetoothGattCharacteristic ch, final byte[] value) {
                if (ch == null || value == null) {
                    return;
                }
                final byte[] copy = value.clone();
                final UUID uuid = ch.getUuid();
                Diag.i(appContext, "GATT", "callback 3-arg uuid=" + uuid + " len=" + copy.length
                        + " sdk=" + Build.VERSION.SDK_INT);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleCharacteristicChanged(gen, uuid, copy);
                    }
                });
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onCharacteristicChanged(final BluetoothGatt g, BluetoothGattCharacteristic ch) {
                if (ch == null) {
                    return;
                }
                byte[] value = ch.getValue();
                if (value == null) {
                    return;
                }
                final byte[] copy = value.clone();
                final UUID uuid = ch.getUuid();
                // Em API >= 33 o Android normalmente usa o callback de 3 argumentos, mas
                // alguns fabricantes ainda podem chamar o legado; aceitamos os dois.
                Diag.i(appContext, "GATT", "callback 2-arg uuid=" + uuid + " len=" + copy.length
                        + " sdk=" + Build.VERSION.SDK_INT);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleCharacteristicChanged(gen, uuid, copy);
                    }
                });
            }
        };

        BluetoothGatt g;
        try {
            g = device.connectGatt(appContext, false, callback);
        } catch (RuntimeException e) {
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            setState(ConnectionState.ERROR, e instanceof SecurityException ? MSG_PERMISSION : MSG_CONNECT_FAILED);
            return;
        }
        if (g == null) {
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            setState(ConnectionState.ERROR, MSG_CONNECT_FAILED);
            return;
        }
        gatt = g;
        characteristic = null;
    }

    private boolean isCurrentGattLocked(int gen, BluetoothGatt g) {
        if (gen != connectionGeneration || g == null) {
            return false;
        }
        if (gatt == null) {
            gatt = g;
        }
        return gatt == g;
    }

    private void handleConnectionStateChange(int gen, BluetoothGatt g, int status, int newState) {
        synchronized (this) {
            Diag.i(appContext, "GATT", "onConnectionStateChange status=" + status + " newState=" + newState);
            if (!isCurrentGattLocked(gen, g)) {
                Diag.w(appContext, "GATT", "callback de GATT antigo ignorado");
                return;
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                if (status == 133 && state == ConnectionState.CONNECTING
                        && connectRetryCount < MAX_CONNECT_RETRIES
                        && currentAddress != null && !currentAddress.trim().isEmpty()) {
                    connectRetryCount++;
                    Diag.w(appContext, "GATT", "status 133 durante conexão; retry "
                            + connectRetryCount + "/" + MAX_CONNECT_RETRIES
                            + " em " + CONNECT_RETRY_DELAY_MS + "ms");
                    closeCurrentGattLocked(false);
                    setState(ConnectionState.CONNECTING,
                            "Conexão instável; tentando novamente (" + (connectRetryCount + 1) + "/"
                                    + (MAX_CONNECT_RETRIES + 1) + ")…");
                    mainHandler.removeCallbacks(connectRetryRunnable);
                    mainHandler.postDelayed(connectRetryRunnable, CONNECT_RETRY_DELAY_MS);
                    return;
                }
                Diag.e(appContext, "GATT", "erro de conexão status=" + status, null);
                failActiveGattLocked(status == 133 ? MSG_CONNECT_133 : MSG_CONNECT_FAILED);
                return;
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectRetryCount = 0;
                mainHandler.removeCallbacks(connectTimeoutRunnable);
                mainHandler.removeCallbacks(connectRetryRunnable);
                mainHandler.postDelayed(connectTimeoutRunnable, DISCOVERY_TIMEOUT_MS);
                setState(ConnectionState.DISCOVERING, MSG_DISCOVERING);
                boolean started;
                try {
                    started = g.discoverServices();
                } catch (RuntimeException e) {
                    Diag.e(appContext, "GATT", "discoverServices lançou exceção", e);
                    started = false;
                }
                Diag.i(appContext, "GATT", "discoverServices started=" + started);
                if (!started) {
                    failActiveGattLocked(MSG_DISCOVERY_FAILED);
                }
                return;
            }
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                mainHandler.removeCallbacks(connectTimeoutRunnable);
                dropWriteQueueLocked();
                closeCurrentGattLocked(false);
                setState(ConnectionState.DISCONNECTED, MSG_CONNECTION_CLOSED);
            }
        }
    }

    private void handleServicesDiscovered(int gen, BluetoothGatt g, int status) {
        synchronized (this) {
            Diag.i(appContext, "GATT", "onServicesDiscovered status=" + status);
            if (!isCurrentGattLocked(gen, g)) {
                return;
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                failActiveGattLocked(MSG_DISCOVERY_FAILED);
                return;
            }
            BluetoothGattCharacteristic found = null;
            String foundServiceUuid = null;
            int serviceCount = 0;
            List<String> serviceUuids = new ArrayList<>();
            StringBuilder table = new StringBuilder();
            try {
                List<BluetoothGattService> services = g.getServices();
                if (services != null) {
                    serviceCount = services.size();
                    for (BluetoothGattService service : services) {
                        if (service == null) {
                            continue;
                        }
                        serviceUuids.add(String.valueOf(service.getUuid()));
                        table.append(service.getUuid()).append(" [");
                        List<BluetoothGattCharacteristic> chars = service.getCharacteristics();
                        if (chars != null) {
                            for (BluetoothGattCharacteristic c : chars) {
                                if (c == null) continue;
                                table.append(c.getUuid()).append("(0x")
                                        .append(Integer.toHexString(c.getProperties())).append(") ");
                            }
                        }
                        table.append("] ");
                        BluetoothGattCharacteristic ch = service.getCharacteristic(Protocol.CHARACTERISTIC_UUID);
                        if (ch != null && found == null) {
                            found = ch;
                            foundServiceUuid = String.valueOf(service.getUuid());
                        }
                    }
                }
            } catch (RuntimeException e) {
                Diag.e(appContext, "GATT", "erro ao listar serviços", e);
            }
            Diag.i(appContext, "GATT", "serviços=" + serviceCount + " uuids=" + serviceUuids
                    + " tabela_gatt=" + table);
            Diag.i(appContext, "GATT", "característica_encontrada=" + (found != null)
                    + " serviço=" + foundServiceUuid
                    + (found != null ? " properties=0x" + Integer.toHexString(found.getProperties()) : ""));
            if (found == null) {
                failActiveGattLocked(MSG_CHARACTERISTIC_MISSING);
                return;
            }
            characteristic = found;
            try {
                boolean notificationEnabled = g.setCharacteristicNotification(found, true);
                Diag.i(appContext, "GATT", "setCharacteristicNotification=" + notificationEnabled);
                if (!notificationEnabled) {
                    characteristic = null;
                    failActiveGattLocked(MSG_NOTIFICATION_FAILED);
                    return;
                }
                BluetoothGattDescriptor descriptor = found.getDescriptor(Protocol.CCCD_UUID);
                if (descriptor == null) {
                    characteristic = null;
                    failActiveGattLocked(MSG_DESCRIPTOR_MISSING);
                    return;
                }
                boolean started;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    int result = g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    Diag.i(appContext, "GATT", "writeDescriptor(API33+) result=" + result);
                    started = result == BluetoothStatusCodes.SUCCESS;
                } else {
                    descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    started = g.writeDescriptor(descriptor);
                    Diag.i(appContext, "GATT", "writeDescriptor started=" + started);
                }
                if (!started) {
                    characteristic = null;
                    failActiveGattLocked(MSG_NOTIFICATION_FAILED);
                }
            } catch (RuntimeException e) {
                Diag.e(appContext, "GATT", "falha ao configurar notificações", e);
                characteristic = null;
                failActiveGattLocked(MSG_GATT_CONFIG_FAILED);
            }
        }
    }

    private void handleDescriptorWrite(int gen, BluetoothGatt g, UUID descriptorUuid, int status) {
        synchronized (this) {
            Diag.i(appContext, "GATT", "onDescriptorWrite uuid=" + descriptorUuid + " status=" + status);
            if (!isCurrentGattLocked(gen, g)) {
                return;
            }
            if (descriptorUuid == null || !Protocol.CCCD_UUID.equals(descriptorUuid)) {
                return;
            }
            if (status == BluetoothGatt.GATT_SUCCESS) {
                mainHandler.removeCallbacks(connectTimeoutRunnable);
                if (state != ConnectionState.READY) {
                    setState(ConnectionState.READY, MSG_READY);
                }
            } else {
                failActiveGattLocked(MSG_NOTIFICATION_FAILED);
            }
        }
    }

    private void handleCharacteristicChanged(int gen, UUID uuid, byte[] value) {
        String firstHex = value != null && value.length > 0
                ? String.format(java.util.Locale.US, "%02X", value[0] & 0xFF) : "--";
        boolean deliver;
        synchronized (this) {
            Diag.i(appContext, "GATT", "onCharacteristicChanged callback uuid=" + uuid
                    + " len=" + (value != null ? value.length : -1) + " first=" + firstHex
                    + " gen=" + gen + "/" + connectionGeneration);
            deliver = gen == connectionGeneration && value != null;
            if (deliver && uuid != null && !Protocol.CHARACTERISTIC_UUID.equals(uuid)) {
                deliver = false;
                Diag.w(appContext, "GATT", "notificação descartada: UUID diferente do esperado ("
                        + uuid + ", esperado=" + Protocol.CHARACTERISTIC_UUID + ")");
            }
            if (deliver) {
                if (notificationBuffer.size() >= NOTIFICATION_BUFFER_MAX) {
                    notificationBuffer.remove(0);
                }
                notificationBuffer.add(value.clone());
                // Alguns stacks entregam a primeira notificação antes do callback do CCCD.
                // Se isso ocorrer, a característica já está operacional: promove para READY.
                if (state == ConnectionState.DISCOVERING && characteristic != null) {
                    mainHandler.removeCallbacks(connectTimeoutRunnable);
                    Diag.i(appContext, "GATT", "notificação recebida durante DISCOVERING; promovendo para READY");
                    setState(ConnectionState.READY, MSG_READY);
                }
            }
        }
        if (deliver) {
            Diag.i(appContext, "BLE", "notificação recebida len=" + value.length + " first=" + firstHex);
            emitNotification(value);
        }
    }

    private void failActiveGattLocked(String message) {
        mainHandler.removeCallbacks(connectTimeoutRunnable);
        mainHandler.removeCallbacks(connectRetryRunnable);
        dropWriteQueueLocked();
        closeCurrentGattLocked(false);
        setState(ConnectionState.ERROR, message);
    }

    private void closeCurrentGattLocked(boolean disconnectFirst) {
        connectionGeneration++;
        clearReadQueueLocked();
        BluetoothGatt g = gatt;
        BluetoothGattCharacteristic ch = characteristic;
        gatt = null;
        characteristic = null;
        if (g != null) {
            if (disconnectFirst) {
                try {
                    if (ch != null) {
                        g.setCharacteristicNotification(ch, false);
                    }
                } catch (RuntimeException ignored) {
                }
                try {
                    g.disconnect();
                } catch (RuntimeException ignored) {
                }
            }
            try {
                g.close();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void handleConnectTimeout() {
        synchronized (this) {
            if (state != ConnectionState.CONNECTING && state != ConnectionState.DISCOVERING) {
                return;
            }
            Diag.e(appContext, "BLE", "timeout durante estado " + state, null);
            stopScanCallbackLocked();
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            mainHandler.removeCallbacks(connectRetryRunnable);
            dropWriteQueueLocked();
            closeCurrentGattLocked(false);
            setState(ConnectionState.ERROR, MSG_CONNECT_TIMEOUT);
        }
    }

    public void disconnect() {
        List<BleDevice> scanSnapshot = null;
        synchronized (this) {
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            mainHandler.removeCallbacks(connectRetryRunnable);
            boolean wasPublicScanning = scanning;
            if (wasPublicScanning) {
                scanSnapshot = new ArrayList<>(scanResults.values());
            }
            stopScanCallbackLocked();
            dropWriteQueueLocked();
            closeCurrentGattLocked(true);
            setState(ConnectionState.DISCONNECTED, MSG_DISCONNECTED);
        }
        if (scanSnapshot != null) {
            emitScanFinished(scanSnapshot);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Escrita serializada
    // ---------------------------------------------------------------------------------------------

    public boolean write(byte[] frame) {
        if (frame == null || frame.length == 0) {
            return false;
        }
        synchronized (this) {
            if (state != ConnectionState.READY || gatt == null || characteristic == null) {
                return false;
            }
            if (currentRead != null || !readQueue.isEmpty()) {
                return false;
            }
            writeQueue.addLast(frame.clone());
            if (!writeInFlight) {
                pumpWritesLocked();
            }
            return true;
        }
    }

    @SuppressWarnings("deprecation")
    private void pumpWritesLocked() {
        while (!writeInFlight) {
            byte[] frame = writeQueue.pollFirst();
            if (frame == null) {
                return;
            }
            if (state != ConnectionState.READY || gatt == null || characteristic == null) {
                emitWriteResult(false);
                continue;
            }
            writeInFlight = true;
            boolean started;
            try {
                BluetoothGattCharacteristic ch = characteristic;
                int props = ch.getProperties();
                boolean noResponseOnly = (props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                        && (props & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0;
                int writeType = noResponseOnly
                        ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                        : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    int result = gatt.writeCharacteristic(ch, frame, writeType);
                    started = result == BluetoothStatusCodes.SUCCESS;
                    Diag.i(appContext, "GATT", "write len=" + frame.length + " api33 result=" + result);
                } else {
                    ch.setWriteType(writeType);
                    ch.setValue(frame);
                    started = gatt.writeCharacteristic(ch);
                    Diag.i(appContext, "GATT", "write len=" + frame.length + " started=" + started);
                }
            } catch (RuntimeException e) {
                Diag.e(appContext, "GATT", "exceção ao escrever característica", e);
                started = false;
            }
            if (!started) {
                writeInFlight = false;
                emitWriteResult(false);
                continue;
            }
            mainHandler.removeCallbacks(writeTimeoutRunnable);
            mainHandler.postDelayed(writeTimeoutRunnable, WRITE_TIMEOUT_MS);
            return;
        }
    }

    private void handleCharacteristicWrite(int gen, BluetoothGatt g, int status) {
        synchronized (this) {
            Diag.i(appContext, "GATT", "onCharacteristicWrite status=" + status);
            if (gen != connectionGeneration) {
                return;
            }
            if (gatt != null && g != gatt) {
                return;
            }
            if (!writeInFlight) {
                return;
            }
            mainHandler.removeCallbacks(writeTimeoutRunnable);
            writeInFlight = false;
            emitWriteResult(status == BluetoothGatt.GATT_SUCCESS);
            pumpWritesLocked();
        }
    }

    private void handleWriteTimeout() {
        synchronized (this) {
            if (!writeInFlight) {
                return;
            }
            Diag.w(appContext, "GATT", "timeout de escrita GATT");
            writeInFlight = false;
            emitWriteResult(false);
            pumpWritesLocked();
        }
    }

    private void dropWriteQueueLocked() {
        mainHandler.removeCallbacks(writeTimeoutRunnable);
        int dropped = writeQueue.size() + (writeInFlight ? 1 : 0);
        writeQueue.clear();
        writeInFlight = false;
        for (int i = 0; i < dropped; i++) {
            emitWriteResult(false);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Leitura passiva de características GATT (diagnóstico; nunca escreve no módulo)
    // ---------------------------------------------------------------------------------------------

    public boolean isReadingCharacteristics() {
        synchronized (this) {
            return currentRead != null || !readQueue.isEmpty();
        }
    }

    /**
     * Reads every characteristic in the discovered GATT table that advertises
     * PROPERTY_READ, one at a time. This is read-only and does not send any
     * control command; it exists to identify device info and vendor values.
     */
    public boolean readReadableCharacteristics() {
        synchronized (this) {
            if (state != ConnectionState.READY || gatt == null || characteristic == null) {
                return false;
            }
            if (writeInFlight || !writeQueue.isEmpty() || currentRead != null) {
                return false;
            }
            readQueue.clear();
            int count = 0;
            try {
                List<BluetoothGattService> services = gatt.getServices();
                if (services != null) {
                    for (BluetoothGattService service : services) {
                        if (service == null) continue;
                        List<BluetoothGattCharacteristic> chars = service.getCharacteristics();
                        if (chars == null) continue;
                        for (BluetoothGattCharacteristic ch : chars) {
                            if (ch == null) continue;
                            if ((ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                                readQueue.add(ch);
                                count++;
                            }
                        }
                    }
                }
            } catch (RuntimeException e) {
                Diag.e(appContext, "GATT", "erro ao montar fila de leitura", e);
            }
            if (readQueue.isEmpty()) {
                Diag.i(appContext, "GATT", "nenhuma característica legível encontrada");
                emitReadFinished();
                return false;
            }
            Diag.i(appContext, "GATT", "leitura de características iniciada count=" + count);
            pumpReadsLocked();
            return true;
        }
    }

    @SuppressWarnings("deprecation")
    private void pumpReadsLocked() {
        while (currentRead == null && !readQueue.isEmpty()) {
            if (state != ConnectionState.READY || gatt == null) {
                readQueue.clear();
                break;
            }
            BluetoothGattCharacteristic ch = readQueue.pollFirst();
            if (ch == null) break;
            currentRead = ch;
            mainHandler.removeCallbacks(readTimeoutRunnable);
            mainHandler.postDelayed(readTimeoutRunnable, READ_TIMEOUT_MS);
            boolean started;
            try {
                started = gatt.readCharacteristic(ch);
            } catch (RuntimeException e) {
                Diag.e(appContext, "GATT", "exceção ao ler característica " + ch.getUuid(), e);
                started = false;
            }
            Diag.i(appContext, "GATT", "readCharacteristic uuid=" + ch.getUuid() + " started=" + started);
            if (!started) {
                mainHandler.removeCallbacks(readTimeoutRunnable);
                currentRead = null;
                emitReadResult(ch.getService() != null ? ch.getService().getUuid() : null,
                        ch.getUuid(), null, -1);
                continue;
            }
            return;
        }
        if (currentRead == null && readQueue.isEmpty()) {
            emitReadFinished();
        }
    }

    private void handleCharacteristicRead(int gen, BluetoothGatt g, UUID uuid, byte[] value, int status) {
        synchronized (this) {
            if (gen != connectionGeneration) {
                return;
            }
            if (gatt != null && g != gatt) {
                return;
            }
            if (currentRead == null) {
                return;
            }
            BluetoothGattCharacteristic done = currentRead;
            if (uuid != null && done.getUuid() != null && !done.getUuid().equals(uuid)) {
                Diag.w(appContext, "GATT", "leitura ignorada: uuid callback=" + uuid + " esperado=" + done.getUuid());
                return;
            }
            mainHandler.removeCallbacks(readTimeoutRunnable);
            currentRead = null;
            UUID serviceUuid = done.getService() != null ? done.getService().getUuid() : null;
            Diag.i(appContext, "GATT", "onCharacteristicRead uuid=" + done.getUuid()
                    + " status=" + status + " len=" + (value != null ? value.length : -1));
            emitReadResult(serviceUuid, done.getUuid(), value, status);
            pumpReadsLocked();
        }
    }

    private void handleReadTimeout() {
        synchronized (this) {
            if (currentRead == null) {
                return;
            }
            BluetoothGattCharacteristic done = currentRead;
            currentRead = null;
            Diag.w(appContext, "GATT", "timeout de leitura GATT uuid=" + done.getUuid());
            UUID serviceUuid = done.getService() != null ? done.getService().getUuid() : null;
            emitReadResult(serviceUuid, done.getUuid(), null, -2);
            pumpReadsLocked();
        }
    }

    private void clearReadQueueLocked() {
        mainHandler.removeCallbacks(readTimeoutRunnable);
        readQueue.clear();
        currentRead = null;
    }

    /** Human-readable GATT table (services, characteristics, properties, descriptors and permissions). */
    public String describeGattServices() {
        synchronized (this) {
            if (gatt == null) return "(sem conexão GATT)";
            StringBuilder sb = new StringBuilder();
            try {
                List<BluetoothGattService> services = gatt.getServices();
                if (services == null || services.isEmpty()) return "(nenhum serviço descoberto)";
                for (BluetoothGattService service : services) {
                    if (service == null) continue;
                    sb.append("Serviço ").append(service.getUuid()).append(" type=0x")
                            .append(Integer.toHexString(service.getType())).append('\n');
                    List<BluetoothGattCharacteristic> chars = service.getCharacteristics();
                    if (chars != null) {
                        for (BluetoothGattCharacteristic ch : chars) {
                            if (ch == null) continue;
                            sb.append("  Característica ").append(ch.getUuid())
                                    .append(" props=0x").append(Integer.toHexString(ch.getProperties()))
                                    .append(" perms=0x").append(Integer.toHexString(ch.getPermissions()))
                                    .append('\n');
                            List<BluetoothGattDescriptor> descriptors = ch.getDescriptors();
                            if (descriptors != null) {
                                for (BluetoothGattDescriptor d : descriptors) {
                                    if (d == null) continue;
                                    sb.append("    Descritor ").append(d.getUuid())
                                            .append(" perms=0x").append(Integer.toHexString(d.getPermissions()))
                                            .append('\n');
                                }
                            }
                        }
                    }
                }
            } catch (RuntimeException e) {
                sb.append("(erro ao descrever GATT: ").append(e.getClass().getSimpleName()).append(")\n");
            }
            return sb.toString();
        }
    }
}
