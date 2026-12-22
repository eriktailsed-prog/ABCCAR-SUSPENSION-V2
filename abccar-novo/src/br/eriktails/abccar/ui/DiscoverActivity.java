package br.eriktails.abccar.ui;

import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleDevice;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.ble.OnboardingSession;
import br.eriktails.abccar.core.ColorLight;
import br.eriktails.abccar.core.Diag;

/**
 * Synchronizes a new ABC Car control module.
 *
 * <p>Opened from {@link SplashActivity} on first run ({@link #EXTRA_FROM_SPLASH} = true),
 * it walks through a short introduction, scans for BLE modules, connects, runs the
 * {@link OnboardingSession} handshake, optionally asks for calibration and finally stores the
 * detected control type/address before opening {@link MainActivity}. Opened from settings it
 * goes straight to scanning.</p>
 */
public class DiscoverActivity extends BaseActivity {

    /** True when opened from the splash screen as first-run onboarding. */
    public static final String EXTRA_FROM_SPLASH = "from_splash";

    private static final int REQ_PERMISSIONS = 4101;
    private static final int REQ_ENABLE_BT = 4102;
    private static final int CONTROL_TYPE_OLD = 4;

    private enum Phase { INTRO, SCANNER, CONNECTING, CALIBRATION, ERROR, DONE }

    private BleManager ble;
    private boolean fromSplash;
    private boolean autoScanStarted;
    private boolean firstStartDone;

    private LinearLayout body;
    private LinearLayout progressContainer;
    private View syncArt;
    private final TextView[] progressCircles = new TextView[4];
    private final TextView[] progressLabels = new TextView[4];
    private static final String[] STEP_LABELS = {"Início", "Busca", "Conexão", "Calibrar"};

    private Phase phase = Phase.SCANNER;
    private boolean completed;

    // Scanner state
    private boolean scanning;
    private boolean scanFinished;
    private String scanStatus;
    private final Map<String, BleDevice> devicesByAddress = new LinkedHashMap<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean scannerRefreshPending;
    private static final long SCANNER_REFRESH_INTERVAL_MS = 350L;

    // Connection / onboarding state
    private BleDevice selectedDevice;
    private boolean connecting;
    private boolean sessionStarted;
    private OnboardingSession session;
    private int sessionGen;
    private String progressMessage = "Sincronizando...";

    // Error / dialogs state
    private String errorMessage;
    private boolean bluetoothDialogShowing;
    private boolean permissionDialogShowing;
    private boolean awaitingSettings;
    /** Number of queued onScanFinished events that belong to a scan we abandoned. */
    private int ignoredScanFinishes;

    private final BleManager.Listener bleListener = new BleManager.Listener() {
        @Override
        public void onStateChanged(ConnectionState state, String msg) {
            runOnMain(() -> handleState(state, msg));
        }

        @Override
        public void onScanResults(List<BleDevice> devices) {
            runOnMain(() -> handleScanResults(devices));
        }

        @Override
        public void onScanFinished(List<BleDevice> devices) {
            runOnMain(() -> handleScanFinished(devices));
        }
    };

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ble = BleManager.getInstance(this);
        fromSplash = getIntent() != null && getIntent().getBooleanExtra(EXTRA_FROM_SPLASH, false);
        phase = fromSplash ? Phase.INTRO : Phase.SCANNER;
        if (!fromSplash) {
            scanning = true;
            try {
                ble.disconnect();
            } catch (Exception ignored) {
            }
        }
        buildRoot();
        if (fromSplash) {
            showIntro();
        } else {
            showScanner();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        ble.addListener(bleListener);
        if (!firstStartDone) {
            firstStartDone = true;
            if (!fromSplash && !autoScanStarted) {
                autoScanStarted = true;
                if (!completed) beginScanFlow();
            }
        } else {
            resyncAfterStop();
        }
    }

    /**
     * The BLE listener is removed in onStop, so state changes that happened while the screen
     * was in the background were not delivered. Reconcile the UI with BleManager's state.
     */
    private void resyncAfterStop() {
        if (completed) return;
        if (phase == Phase.SCANNER) {
            if (scanning && ble.getState() != ConnectionState.SCANNING) {
                scanning = false;
                scanFinished = true;
                scanStatus = "A busca foi interrompida. Tente novamente.";
                showScanner();
            }
            return;
        }
        if (phase == Phase.CONNECTING && connecting && !sessionStarted && selectedDevice != null) {
            ConnectionState state = ble.getState();
            if (state == ConnectionState.READY) {
                startOnboarding();
            } else if (state == ConnectionState.ERROR) {
                onConnectionLost("Falha na conexão com o controle. Verifique se o módulo está ligado e por perto.");
            } else if (state == ConnectionState.DISCONNECTED) {
                onConnectionLost("A conexão com o controle foi interrompida.");
            } else if (state == ConnectionState.BLUETOOTH_OFF) {
                handleBluetoothOff();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (awaitingSettings) {
            awaitingSettings = false;
            if (completed) return;
            if (ble.hasRequiredPermissions(this)) {
                startScanNow();
            } else if (!isFinishing() && !isDestroyed()) {
                showPermissionDeniedDialog();
            }
        }
    }

    @Override
    protected void onStop() {
        ble.removeListener(bleListener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        boolean wasActive = isActiveConnectionPhase();
        Phase lastPhase = phase;
        mainHandler.removeCallbacksAndMessages(null);
        scannerRefreshPending = false;
        completed = true;
        phase = Phase.DONE;
        cleanupSession();
        if (wasActive) {
            try {
                ble.disconnect();
            } catch (Exception ignored) {
            }
        }
        if (scanning || lastPhase == Phase.SCANNER) {
            try {
                ble.stopScan();
            } catch (Exception ignored) {
            }
        }
        try {
            ble.removeListener(bleListener);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (completed) {
            finish();
            return;
        }
        boolean shouldDisconnect = isActiveConnectionPhase() || phase == Phase.ERROR;
        completed = true;
        phase = Phase.DONE;
        cleanupSession();
        try {
            ble.stopScan();
        } catch (Exception ignored) {
        }
        if (shouldDisconnect) {
            try {
                ble.disconnect();
            } catch (Exception ignored) {
            }
        }
        finish();
    }

    // ------------------------------------------------------------------ root layout

    private void buildRoot() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(SportUi.BG);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(SportUi.BG);
        root.setPadding(0, 0, 0, Ui.dp(this, 20));
        root.addView(SportUi.screenHeader(this, "Sincronizar controle", v -> handleBack()));

        progressContainer = buildProgress();
        root.addView(progressContainer, Ui.lpMatch());
        syncArt = buildSyncArt();
        root.addView(syncArt, Ui.lpMatch());

        body = Ui.column(this);
        int padH = Ui.dp(this, 14);
        body.setPadding(padH, Ui.dp(this, 2), padH, 0);
        root.addView(body, Ui.lpMatch());

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setScreen(scroll);
    }

    private View buildSyncArt() {
        ImageView art = new ImageView(this);
        art.setImageResource(R.drawable.sync_phone_module);
        art.setAdjustViewBounds(true);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setBackgroundColor(0xFF000000);
        art.setContentDescription("Celular e módulo ABCCAR ilustrativos, com símbolo Bluetooth");
        art.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return art;
    }

    private LinearLayout buildProgress() {
        LinearLayout row = Ui.row(this);
        row.setBackgroundColor(SportUi.BG);
        int padH = Ui.dp(this, 6);
        row.setPadding(padH, Ui.dp(this, 8), padH, Ui.dp(this, 6));
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < STEP_LABELS.length; i++) {
            LinearLayout step = Ui.column(this);
            step.setGravity(Gravity.CENTER_HORIZONTAL);
            step.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView circle = Ui.text(this, String.valueOf(i + 1), 14f, SportUi.MUTED, true);
            circle.setGravity(Gravity.CENTER);
            circle.setIncludeFontPadding(false);
            circle.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
            step.addView(circle);

            TextView label = Ui.text(this, STEP_LABELS[i], 11.5f, SportUi.MUTED, true);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(1);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelLp.topMargin = Ui.dp(this, 4);
            step.addView(label, labelLp);

            row.addView(step);
            progressCircles[i] = circle;
            progressLabels[i] = label;
        }
        return row;
    }

    private void updateProgressForPhase() {
        int active = 1;
        boolean show = true;
        switch (phase) {
            case INTRO:
                active = 1;
                break;
            case SCANNER:
                active = 2;
                break;
            case CONNECTING:
                active = 3;
                break;
            case CALIBRATION:
                active = 4;
                break;
            case ERROR:
            case DONE:
            default:
                show = false;
                break;
        }
        if (progressContainer != null) {
            progressContainer.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (syncArt != null) {
            syncArt.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < progressCircles.length; i++) {
            TextView circle = progressCircles[i];
            TextView label = progressLabels[i];
            if (circle == null || label == null) continue;
            boolean current = active == i + 1;
            boolean done = active > i + 1;
            if (current) {
                circle.setBackground(Ui.rounded(this, SportUi.YELLOW, 16f));
                circle.setTextColor(SportUi.ON_YELLOW);
                label.setTextColor(SportUi.YELLOW);
            } else if (done) {
                circle.setBackground(Ui.roundedStroke(this, 0xFF221A00, 16f, SportUi.YELLOW, 1.5f));
                circle.setTextColor(SportUi.YELLOW);
                label.setTextColor(SportUi.MUTED);
            } else {
                circle.setBackground(Ui.roundedStroke(this, 0xFF121212, 16f, 0xFF888888, 1.5f));
                circle.setTextColor(SportUi.MUTED);
                label.setTextColor(SportUi.MUTED);
            }
            String description = "Etapa " + (i + 1) + " de 4: " + STEP_LABELS[i]
                    + (current ? ", etapa atual" : done ? ", concluída" : ", pendente");
            View parent = (View) circle.getParent();
            if (parent != null) {
                parent.setContentDescription(description);
                parent.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            }
            circle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    private void setCard(LinearLayout card, int topMarginDp) {
        body.removeAllViews();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, topMarginDp);
        body.addView(card, lp);
    }

    private TextView kicker(String text) {
        TextView view = Ui.text(this, text, 12f, SportUi.YELLOW, true);
        view.setAllCaps(true);
        view.setLetterSpacing(0.08f);
        return view;
    }

    private Button actionButton(String label, int iconRes, boolean primary, boolean danger,
                                boolean iconEnd, View.OnClickListener click) {
        Button button = SportUi.newButton(this);
        button.setText(label);
        button.setTextSize(15f);
        button.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        int textColor;
        if (danger) {
            SportUi.styleButton(button, SportUi.DANGER_BG_TOP, SportUi.DANGER_BG_BOTTOM,
                    SportUi.DANGER_STROKE, SportUi.DANGER, 12f, true);
            textColor = SportUi.DANGER;
        } else if (primary) {
            SportUi.styleButton(button, SportUi.YELLOW_BRIGHT, SportUi.YELLOW_DEEP,
                    SportUi.YELLOW_STROKE, SportUi.ON_YELLOW, 12f, true);
            textColor = SportUi.ON_YELLOW;
        } else {
            SportUi.styleButton(button, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                    SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
            textColor = SportUi.TEXT;
        }
        button.setTextColor(textColor);
        if (iconRes != 0) {
            if (iconEnd) {
                SportUi.setEndIcon(button, iconRes, textColor);
            } else {
                SportUi.setIcon(button, iconRes, primary && !danger ? SportUi.ON_YELLOW : SportUi.YELLOW);
            }
        }
        button.setContentDescription(label);
        button.setOnClickListener(click);
        return button;
    }

    private ImageView badgeIcon(int iconRes) {
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(SportUi.YELLOW);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = Ui.dp(this, 8);
        icon.setPadding(p, p, p, p);
        icon.setBackground(Ui.roundedStroke(this, 0xFF221A00, 10f, SportUi.YELLOW, 1.5f));
        icon.setContentDescription(null);
        return icon;
    }

    // ------------------------------------------------------------------ wizard 1: intro

    private void showIntro() {
        phase = Phase.INTRO;
        updateProgressForPhase();

        LinearLayout card = Ui.column(this);
        card.addView(kicker("Configuração inicial"));
        card.addView(Ui.spacer(this, 6));
        card.addView(Ui.text(this, "Vamos configurar seu controle", 22f, SportUi.TEXT, true));
        card.addView(Ui.spacer(this, 12));

        LinearLayout panel = SportUi.card(this);
        panel.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        int[] icons = {R.drawable.ic_power, R.drawable.ic_search, R.drawable.ic_sync_link};
        String[] steps = {
                "Ligue o Bluetooth do celular e do módulo ABC Car.",
                "Mantenha o carro parado.",
                "Toque em continuar e selecione o módulo na lista."
        };
        for (int i = 0; i < steps.length; i++) {
            LinearLayout row = Ui.row(this);
            row.setMinimumHeight(Ui.dp(this, 54));
            row.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
            row.addView(SportUi.icon(this, icons[i], 26, 26, SportUi.YELLOW));

            View line = new View(this);
            line.setBackgroundColor(0xFF5A5A5A);
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                    Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 28));
            lineLp.setMarginStart(Ui.dp(this, 10));
            lineLp.setMarginEnd(Ui.dp(this, 10));
            row.addView(line, lineLp);

            TextView text = Ui.text(this, steps[i], 14f, SportUi.TEXT, false);
            row.addView(text, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            panel.addView(row, Ui.lpMatch());
            if (i < steps.length - 1) panel.addView(SportUi.divider(this));
        }
        card.addView(panel, Ui.lpMatch());
        card.addView(Ui.spacer(this, 16));

        Button cont = actionButton("Continuar", R.drawable.ic_arrow_right, true, false, true,
                v -> onIntroContinue());
        LinearLayout.LayoutParams contLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54));
        card.addView(cont, contLp);
        setCard(card, 12);
    }

    private void onIntroContinue() {
        if (completed) return;
        vibrate();
        beginScanFlow();
    }

    // ------------------------------------------------------------------ scanner

    private void beginScanFlow() {
        if (completed) return;
        if (!ble.hasRequiredPermissions(this)) {
            phase = Phase.SCANNER;
            scanning = true;
            scanFinished = false;
            scanStatus = null;
            devicesByAddress.clear();
            showScanner();
            showPermissionExplanation();
            return;
        }
        startScanNow();
    }

    private void restartScan() {
        if (completed) return;
        cleanupSession();
        // disconnect() emits onScanFinished for an active scan; that snapshot is stale.
        if (ble.getState() == ConnectionState.SCANNING) ignoredScanFinishes++;
        try {
            ble.disconnect();
        } catch (Exception ignored) {
        }
        try {
            ble.clearError();
        } catch (Exception ignored) {
        }
        beginScanFlow();
    }

    private void startScanNow() {
        if (completed) return;
        Diag.i(this, "DISCOVER", "startScanNow() chamado (fase=" + phase + ")");
        cleanupSession();
        selectedDevice = null;
        connecting = false;
        scanFinished = false;
        scanStatus = null;
        devicesByAddress.clear();
        phase = Phase.SCANNER;

        if (!ble.isBluetoothEnabled()) {
            Diag.w(this, "DISCOVER", "Bluetooth desligado ao iniciar busca");
            scanning = false;
            scanFinished = true;
            scanStatus = "Bluetooth desligado. Ligue o Bluetooth e tente novamente.";
            showScanner();
            showBluetoothOffDialog();
            return;
        }

        scanning = true;
        showScanner();
        try {
            ble.clearError();
        } catch (Exception ignored) {
        }
        try {
            ble.startScan(this);
        } catch (Exception e) {
            Diag.e(this, "DISCOVER", "startScan() lançou exceção", e);
            scanning = false;
            scanFinished = true;
            scanStatus = "Não foi possível iniciar a busca. Tente novamente.";
            showScanner();
        }
    }

    private void showScanner() {
        phase = Phase.SCANNER;
        updateProgressForPhase();
        List<BleDevice> devices = new ArrayList<>(devicesByAddress.values());

        LinearLayout card = Ui.column(this);
        card.addView(kicker("Busca"));
        card.addView(Ui.spacer(this, 4));

        if (scanning) {
            card.addView(Ui.text(this, "Procurando módulos BLE...", 22f, SportUi.TEXT, true));
            card.addView(Ui.spacer(this, 4));
            card.addView(Ui.text(this, devices.isEmpty()
                    ? "Mantenha o módulo ABC Car ligado e próximo ao celular."
                    : "Toque no módulo abaixo para conectar.", 13.5f, SportUi.MUTED, false));
        } else if (!devices.isEmpty()) {
            card.addView(Ui.text(this, "Selecione o módulo", 22f, SportUi.TEXT, true));
            card.addView(Ui.spacer(this, 4));
            card.addView(Ui.text(this, "Toque no módulo abaixo para conectar.", 13.5f, SportUi.MUTED, false));
        } else {
            String msg = scanStatus != null ? scanStatus : "Nenhum módulo encontrado.";
            card.addView(Ui.text(this, msg, 20f, SportUi.TEXT, true));
        }

        if (!devices.isEmpty()) {
            card.addView(Ui.spacer(this, 12));
            for (BleDevice device : devices) {
                card.addView(buildDeviceRow(device));
            }
        }

        if (!scanning) {
            card.addView(Ui.spacer(this, 14));
            Button retry;
            if (devices.isEmpty()) {
                retry = actionButton("Tentar novamente", R.drawable.ic_refresh, true, false, false,
                        v -> restartScan());
            } else {
                retry = actionButton("Atualizar", R.drawable.ic_refresh, false, false, false,
                        v -> restartScan());
            }
            card.addView(retry, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)));
        }
        setCard(card, 12);
    }

    private View buildDeviceRow(BleDevice device) {
        LinearLayout row = Ui.row(this);
        row.setBackground(SportUi.clickablePanel(this, 0xFF232426, 0xFF17181A, 14f,
                SportUi.CARD_STROKE, 1f, false));
        row.setMinimumHeight(Ui.dp(this, 60));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout texts = Ui.column(this);
        TextView nameView = Ui.text(this, displayName(device), 15.5f, SportUi.TEXT, true);
        nameView.setMaxLines(1);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(nameView, Ui.lpMatch());

        String address = device.address != null && !device.address.trim().isEmpty()
                ? device.address.trim() : "—";
        TextView addrView = Ui.text(this, address, 12f, SportUi.MUTED, false);
        addrView.setTypeface(Typeface.MONOSPACE);
        texts.addView(addrView, Ui.lpMatch());
        row.addView(texts, Ui.lpWeight(1f));

        row.addView(SportUi.icon(this, R.drawable.ic_arrow_right, 22, 22, SportUi.YELLOW));
        row.setContentDescription(displayName(device) + ", " + address);
        row.setOnClickListener(v -> onDeviceSelected(device));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        row.setLayoutParams(lp);
        return row;
    }

    private static String displayName(BleDevice device) {
        if (device == null || device.name == null) return "Sem nome";
        String trimmed = device.name.trim();
        if (trimmed.isEmpty()) return "Sem nome";
        // BleManager falls back to the MAC address when the advertisement has no name.
        if (device.address != null && trimmed.equalsIgnoreCase(device.address.trim())) return "Sem nome";
        return trimmed;
    }

    private void onDeviceSelected(BleDevice device) {
        if (completed || device == null || connecting || phase != Phase.SCANNER) return;
        vibrate();
        Diag.i(this, "DISCOVER", "dispositivo selecionado name=" + displayName(device)
                + " addr=" + device.address + " rssi=" + device.rssi);
        selectedDevice = device;
        connecting = true;
        sessionStarted = false;
        progressMessage = "Conectando a " + displayName(device) + "...";
        phase = Phase.CONNECTING;
        try {
            ble.stopScan();
        } catch (Exception ignored) {
        }
        showProgressCard(progressMessage);
        final BleDevice target = device;
        // Pequeno intervalo após stopScan(): alguns stacks Android retornam
        // status 133 (GATT_ERROR) ao conectar imediatamente após parar o scan.
        body.postDelayed(() -> {
            if (completed || phase != Phase.CONNECTING || selectedDevice != target) return;
            try {
                ble.connectToDevice(this, target);
            } catch (Exception e) {
                Diag.e(this, "DISCOVER", "connectToDevice() lançou exceção", e);
                onConnectionLost("Não foi possível conectar ao controle selecionado. Tente novamente.");
            }
        }, 180L);
    }

    // ------------------------------------------------------------------ scan callbacks

    private void handleScanResults(List<BleDevice> results) {
        if (completed || phase != Phase.SCANNER || !scanning || scanFinished || results == null) return;
        boolean changed = false;
        for (BleDevice device : results) {
            if (device == null || device.address == null || device.address.trim().isEmpty()) continue;
            BleDevice previous = devicesByAddress.put(device.address, device);
            if (previous == null
                    || previous.rssi != device.rssi
                    || !displayName(previous).equals(displayName(device))) {
                changed = true;
            }
        }
        if (changed) scheduleScannerRefresh();
    }

    /**
     * RSSI updates arrive several times per second; rebuilding the whole card on every
     * result causes flicker and CPU churn. Coalesce UI refreshes while scanning.
     */
    private void scheduleScannerRefresh() {
        if (scannerRefreshPending) return;
        scannerRefreshPending = true;
        mainHandler.postDelayed(() -> {
            scannerRefreshPending = false;
            if (!completed && phase == Phase.SCANNER && scanning && !scanFinished
                    && !isFinishing() && !isDestroyed()) {
                showScanner();
            }
        }, SCANNER_REFRESH_INTERVAL_MS);
    }

    private void handleScanFinished(List<BleDevice> results) {
        if (ignoredScanFinishes > 0) {
            ignoredScanFinishes--;
            return;
        }
        if (completed || phase != Phase.SCANNER) return;
        // A scan error was already shown for this scan; keep its message instead of
        // overwriting it with the empty snapshot that follows the ERROR state.
        if (!scanning && scanStatus != null) return;
        if (results != null && !results.isEmpty()) {
            devicesByAddress.clear();
            for (BleDevice device : results) {
                if (device == null || device.address == null || device.address.trim().isEmpty()) continue;
                devicesByAddress.put(device.address, device);
            }
        }
        scanning = false;
        scanFinished = true;
        scanStatus = null;
        showScanner();
    }

    // ------------------------------------------------------------------ progress / onboarding

    private void showProgressCard(String message) {
        updateProgressForPhase();
        LinearLayout card = Ui.column(this);
        card.addView(kicker(phase == Phase.CALIBRATION ? "Calibração" : "Conexão"));
        card.addView(Ui.spacer(this, 4));
        card.addView(Ui.text(this, sessionStarted ? "Sincronizando controle" : "Conectando ao módulo",
                22f, SportUi.TEXT, true));
        card.addView(Ui.spacer(this, 12));

        LinearLayout panel = SportUi.card(this);
        panel.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout row = Ui.row(this);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        badgeLp.setMarginEnd(Ui.dp(this, 10));
        row.addView(badgeIcon(R.drawable.ic_bluetooth), badgeLp);

        LinearLayout texts = Ui.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String text = message != null && !message.trim().isEmpty() ? message.trim() : "Sincronizando...";
        texts.addView(Ui.text(this, text, 16f, SportUi.TEXT, true));
        TextView hint = Ui.text(this,
                "Mantenha o celular próximo ao módulo e o carro parado.", 12.5f, SportUi.MUTED, false);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = Ui.dp(this, 3);
        texts.addView(hint, hintLp);
        row.addView(texts);
        panel.addView(row, Ui.lpMatch());
        card.addView(panel, Ui.lpMatch());
        setCard(card, 12);
    }

    private void startOnboarding() {
        sessionStarted = true;
        final int gen = ++sessionGen;
        progressMessage = "Sincronizando...";
        showProgressCard(progressMessage);

        OnboardingSession.Callback callback = new OnboardingSession.Callback() {
            @Override
            public void onProgress(String message) {
                runOnMain(() -> {
                    if (gen != sessionGen || completed || isFinishing() || isDestroyed()) return;
                    if (message == null || message.trim().isEmpty()) return;
                    if (phase == Phase.CONNECTING || phase == Phase.CALIBRATION) {
                        progressMessage = message.trim();
                        showProgressCard(progressMessage);
                    }
                });
            }

            @Override
            public void onSyncComplete(int controlType, boolean needsCalibration) {
                runOnMain(() -> {
                    if (gen != sessionGen || completed || isFinishing() || isDestroyed()) return;
                    handleSyncComplete(controlType, needsCalibration);
                });
            }

            @Override
            public void onFailed(String reason) {
                runOnMain(() -> {
                    if (gen != sessionGen || completed || isFinishing() || isDestroyed()) return;
                    handleSessionFailed(reason);
                });
            }
        };

        try {
            session = new OnboardingSession(this, ble, callback);
            session.start();
        } catch (Exception e) {
            handleSessionFailed("Não foi possível iniciar a sincronização com o controle.");
        }
    }

    private void handleSyncComplete(int controlType, boolean needsCalibration) {
        if (needsCalibration && phase != Phase.CALIBRATION) {
            phase = Phase.CALIBRATION;
            showCalibration();
            return;
        }
        completeSync(controlType);
    }

    // ------------------------------------------------------------------ wizard 3: calibration

    private void showCalibration() {
        updateProgressForPhase();
        LinearLayout card = Ui.column(this);
        card.addView(kicker("Etapa final"));
        card.addView(Ui.spacer(this, 4));
        card.addView(Ui.text(this, "Calibrar controle", 22f, SportUi.TEXT, true));
        card.addView(Ui.spacer(this, 10));

        LinearLayout panel = SportUi.card(this);
        panel.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        panel.addView(Ui.text(this,
                "O módulo não informou os recursos instalados. Toque em calibrar para concluir a configuração.",
                14f, SportUi.TEXT, false));
        card.addView(panel, Ui.lpMatch());
        card.addView(Ui.spacer(this, 16));

        Button calibrate = actionButton("Calibrar e concluir", R.drawable.ic_check, true, false, false,
                v -> onCalibrateClick());
        card.addView(calibrate, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)));
        setCard(card, 12);
    }

    private void onCalibrateClick() {
        if (completed) return;
        vibrate();
        OnboardingSession current = session;
        if (current == null) {
            handleSessionFailed("Não foi possível enviar a calibração. Tente novamente.");
            return;
        }
        progressMessage = "Concluindo calibração...";
        showProgressCard(progressMessage);
        try {
            current.sendCalibrationAndComplete();
        } catch (Exception e) {
            handleSessionFailed("Não foi possível enviar a calibração. Tente novamente.");
        }
    }

    // ------------------------------------------------------------------ errors

    private void showError() {
        updateProgressForPhase();
        LinearLayout card = Ui.column(this);
        card.addView(kicker("Conexão"));
        card.addView(Ui.spacer(this, 4));
        card.addView(Ui.text(this, "Não foi possível sincronizar", 21f, SportUi.DANGER, true));
        card.addView(Ui.spacer(this, 10));

        String msg = errorMessage != null && !errorMessage.trim().isEmpty()
                ? errorMessage.trim()
                : "Ocorreu uma falha ao conectar ao controle. Tente novamente.";
        LinearLayout panel = SportUi.card(this);
        panel.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        panel.addView(Ui.text(this, msg, 14.5f, SportUi.TEXT, false));
        if (selectedDevice != null) {
            panel.addView(Ui.spacer(this, 10));
            panel.addView(Ui.text(this,
                    "Se o app oficial já controla este módulo, ele pode estar pareado a outro identificador. "
                            + "Use o modo direto e importe o identificador do app oficial em Configurações → Diagnóstico.",
                    12.5f, SportUi.MUTED, false));
        }
        card.addView(panel, Ui.lpMatch());
        card.addView(Ui.spacer(this, 14));

        Button retry = actionButton("Tentar novamente", R.drawable.ic_refresh, true, false, false,
                v -> restartScan());
        card.addView(retry, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)));
        if (selectedDevice != null) {
            card.addView(Ui.spacer(this, 8));
            Button direct = actionButton("Conectar sem sincronizar", R.drawable.ic_sync_link,
                    false, false, false, v -> confirmDirectMode());
            card.addView(direct, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
        }
        card.addView(Ui.spacer(this, 8));
        Button diagnostics = actionButton("Ver diagnóstico", R.drawable.ic_file_log,
                false, false, false,
                v -> startActivity(new Intent(this, DiagnosticsActivity.class)));
        card.addView(diagnostics, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
        card.addView(Ui.spacer(this, 8));
        Button cancel = actionButton("Cancelar", 0, false, false, false, v -> handleBack());
        card.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
        setCard(card, 12);
    }

    private void confirmDirectMode() {
        if (completed || selectedDevice == null || isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Conectar sem sincronizar?")
                .setMessage("Use esta opção se o app oficial já conecta a este módulo.\n\n"
                        + "O ABC Car+ vai salvar o endereço deste dispositivo e abrir a tela de controle sem repetir "
                        + "o handshake de sincronização. Nenhum comando é enviado ao abrir. Mantenha o carro parado.\n\n"
                        + "Depois, em Configurações → Diagnóstico, importe o identificador usado pelo app oficial "
                        + "e use \"Testar comunicação\" antes de movimentar o veículo.")
                .setPositiveButton("Entrar no modo direto", (d, w) -> enterDirectMode())
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void enterDirectMode() {
        if (completed || selectedDevice == null) return;
        completed = true;
        phase = Phase.DONE;
        sessionGen++;
        cleanupSession();
        scanning = false;
        connecting = false;
        String address = null;
        try {
            address = ble.getConnectedAddress();
        } catch (Exception ignored) {
        }
        if (address == null || address.trim().isEmpty()) {
            address = selectedDevice.address;
        }
        if (address == null || address.trim().isEmpty()) {
            completed = false;
            phase = Phase.ERROR;
            errorMessage = "Não foi possível obter o endereço do controle selecionado.";
            showError();
            return;
        }
        prefs.setDeviceAddress(address.trim());
        int type = prefs.getControlType();
        if (type < 1 || type > 4) {
            prefs.setControlType(2);
        }
        Diag.i(this, "DISCOVER", "modo direto ativado addr=" + address.trim()
                + " controlType=" + prefs.getControlType()
                + " (ajustável em Configurações → Controle → Tipo de controle)");
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }

    private void onConnectionLost(String message) {
        if (completed) return;
        phase = Phase.ERROR;
        errorMessage = message;
        cleanupSession();
        showError();
    }

    private void handleSessionFailed(String reason) {
        if (completed) return;
        phase = Phase.ERROR;
        errorMessage = reason != null && !reason.trim().isEmpty()
                ? reason.trim()
                : "Não foi possível sincronizar o controle. Tente novamente.";
        Diag.e(this, "DISCOVER", "sessão falhou: " + errorMessage, null);
        cleanupSession();
        showError();
    }

    private boolean isActiveConnectionPhase() {
        return phase == Phase.CONNECTING || phase == Phase.CALIBRATION;
    }

    private void cleanupSession() {
        sessionGen++;
        OnboardingSession current = session;
        session = null;
        sessionStarted = false;
        connecting = false;
        if (current != null) {
            try {
                current.cancel();
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------------ BLE state callbacks

    private void handleState(ConnectionState state, String msg) {
        if (state == null || completed || isFinishing() || isDestroyed()) return;
        // BleManager posts state changes to the main thread. If a newer state already
        // replaced this one (for example the DISCONNECTED emitted by stopScan() right before
        // connectToDevice() switches to CONNECTING), the notification is stale: ignore it.
        if (state != ble.getState()) return;
        switch (state) {
            case READY:
                if (phase == Phase.CONNECTING && connecting && selectedDevice != null && !sessionStarted) {
                    startOnboarding();
                }
                break;
            case BLUETOOTH_OFF:
                handleBluetoothOff();
                break;
            case ERROR:
                if (isActiveConnectionPhase()) {
                    onConnectionLost("Falha na conexão com o controle. Verifique se o módulo está ligado e por perto.");
                } else if (phase == Phase.SCANNER && scanning) {
                    scanning = false;
                    scanFinished = true;
                    scanStatus = "Não foi possível procurar módulos. Verifique o Bluetooth e tente novamente.";
                    showScanner();
                }
                break;
            case DISCONNECTED:
                if (isActiveConnectionPhase()) {
                    onConnectionLost("A conexão com o controle foi interrompida.");
                }
                break;
            default:
                break;
        }
    }

    private void handleBluetoothOff() {
        if (completed) return;
        if (isActiveConnectionPhase()) {
            phase = Phase.ERROR;
            errorMessage = "Bluetooth desligado. Ligue o Bluetooth e tente novamente.";
            cleanupSession();
            scanStatus = null;
            showError();
            showBluetoothOffDialog();
        } else if (phase == Phase.SCANNER) {
            scanning = false;
            scanFinished = true;
            scanStatus = "Bluetooth desligado. Ligue o Bluetooth e tente novamente.";
            showScanner();
            showBluetoothOffDialog();
        } else {
            showBluetoothOffDialog();
        }
    }

    // ------------------------------------------------------------------ completion

    private void completeSync(int controlType) {
        if (completed) return;
        completed = true;
        sessionGen++;
        session = null;
        sessionStarted = false;
        connecting = false;
        scanning = false;

        prefs.setControlType(controlType);
        if (controlType == CONTROL_TYPE_OLD) {
            prefs.setColor(ColorLight.Command.BACKLIGHT, ColorLight.Colors.BLACK);
            prefs.setColor(ColorLight.Command.SPECIAL, ColorLight.Colors.BLACK);
        }

        String address = null;
        try {
            address = ble.getConnectedAddress();
        } catch (Exception ignored) {
        }
        if (address == null || address.trim().isEmpty()) {
            address = selectedDevice != null ? selectedDevice.address : prefs.getDeviceAddress();
        }
        if (address != null && !address.trim().isEmpty()) {
            prefs.setDeviceAddress(address.trim());
        }

        phase = Phase.DONE;
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra(MainActivity.EXTRA_SYNC_SUCCESS, true);
        startActivity(intent);
        finish();
    }

    // ------------------------------------------------------------------ permissions & dialogs

    private static String[] requiredPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return new String[]{
                    "android.permission.BLUETOOTH_SCAN",
                    "android.permission.BLUETOOTH_CONNECT"
            };
        }
        return new String[]{
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION"
        };
    }

    private void showPermissionExplanation() {
        if (completed || isFinishing() || isDestroyed() || permissionDialogShowing) return;
        permissionDialogShowing = true;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Permissão para Bluetooth")
                .setMessage("Para procurar e conectar ao módulo ABC Car, o app precisa de permissão para usar o Bluetooth e encontrar dispositivos por perto.")
                .setPositiveButton("Permitir", (d, w) -> {
                    permissionDialogShowing = false;
                    if (!completed) requestPermissions(requiredPermissions(), REQ_PERMISSIONS);
                })
                .setNegativeButton("Cancelar", (d, w) -> {
                    permissionDialogShowing = false;
                    if (!completed) {
                        completed = true;
                        phase = Phase.DONE;
                        cleanupSession();
                        finish();
                    }
                })
                .setCancelable(false)
                .show();
    }

    private void showPermissionDeniedDialog() {
        if (completed || isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Permissão necessária")
                .setMessage("Sem a permissão de Bluetooth o app não consegue procurar o módulo ABC Car. Abra as configurações do aplicativo e permita o acesso.")
                .setPositiveButton("Abrir configurações", (d, w) -> openAppSettings())
                .setNegativeButton("Cancelar", (d, w) -> {
                    if (completed) return;
                    completed = true;
                    phase = Phase.DONE;
                    cleanupSession();
                    finish();
                })
                .setCancelable(false)
                .show();
    }

    private void openAppSettings() {
        try {
            awaitingSettings = true;
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.fromParts("package", getPackageName(), null));
            startActivity(intent);
        } catch (Exception e) {
            awaitingSettings = false;
            showPermissionDeniedDialog();
        }
    }

    private void showBluetoothOffDialog() {
        if (bluetoothDialogShowing || isFinishing() || isDestroyed()) return;
        bluetoothDialogShowing = true;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Bluetooth desligado")
                .setMessage("Ligue o Bluetooth para procurar o módulo ABC Car.")
                .setPositiveButton("Ativar Bluetooth", (d, w) -> {
                    bluetoothDialogShowing = false;
                    try {
                        Diag.i(this, "DISCOVER", "solicitando ativação do Bluetooth ao usuário");
                        startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE_BT);
                    } catch (Exception e) {
                        Diag.e(this, "DISCOVER", "falha ao solicitar ativação do Bluetooth", e);
                        try {
                            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .setOnDismissListener(d -> bluetoothDialogShowing = false)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ENABLE_BT) {
            Diag.i(this, "DISCOVER", "resultado da ativação do Bluetooth resultCode=" + resultCode
                    + " ligado=" + ble.isBluetoothEnabled());
            if (!completed && ble.isBluetoothEnabled()) {
                if (phase == Phase.ERROR) restartScan();
                else startScanNow();
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMISSIONS || completed) return;
        if (ble.hasRequiredPermissions(this)) {
            Diag.i(this, "DISCOVER", "permissões concedidas; iniciando scan");
            // The system dialog briefly pauses the activity; the listener is re-added in onStart.
            if (!isFinishing() && !isDestroyed()) startScanNow();
        } else {
            Diag.w(this, "DISCOVER", "permissões negadas");
            showPermissionDeniedDialog();
        }
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            runOnUiThread(action);
        }
    }
}
