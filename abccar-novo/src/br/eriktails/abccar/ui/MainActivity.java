package br.eriktails.abccar.ui;

import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.core.ColorLight;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.FullDownAction;
import br.eriktails.abccar.core.Protocol;
import br.eriktails.abccar.core.Status;
import br.eriktails.abccar.relay.RelayService;

/**
 * Main remote-control screen. All commands are sent only in response to an
 * explicit user touch; nothing is transmitted when the screen opens or resumes.
 */
public class MainActivity extends BaseActivity implements BleManager.Listener {

    /** When {@code true}, shows the post-sync confirmation toast once. */
    public static final String EXTRA_SYNC_SUCCESS = "sync_success";

    private static final int REQUEST_SETTINGS = 2;
    private static final int REQUEST_ENABLE_BT = 3;
    private static final int REQUEST_PERMISSIONS = 4;
    private static final int REQUEST_NOTIFICATIONS = 5;

    private static final int MAX_AUTO_RECONNECT_ATTEMPTS = 2;
    private static final long AUTO_RECONNECT_DELAY_MS = 1500L;

    private static final long HOLD_REPEAT_MS = 200L;
    private static final long MEMORY_LONG_PRESS_MS = 6000L;
    private static final long RESET_TICK_MS = 50L;
    /** Original old-control reset: two writes per 50 ms tick, 12 writes (6 ticks) total. */
    private static final int RESET_TOTAL_WRITES = 12;
    private static final long ERROR_TOAST_THROTTLE_MS = 2000L;
    private static final long FULL_DOWN_TOAST_THROTTLE_MS = 2500L;
    private static final float BUTTON_RADIUS_DP = 13f;

    private static final int PREVIEW_DANGER_TOP = 0xFF280E11;
    private static final int PREVIEW_DANGER_BOTTOM = 0xFF3C1517;
    private static final int PREVIEW_MEMORY_ACTIVE_FILL = 0xFFFFCA14;
    private static final int PREVIEW_MEMORY_ACTIVE_STROKE = 0xFFFFE15D;
    private static final int PREVIEW_MEMORY_ACTIVE_TEXT = 0xFF090909;
    private static final int PREVIEW_MEMORY_NUMBER = 0xFFFFD300;
    private static final int PREVIEW_MEMORY_NUMBER_ACTIVE = 0xFF0D0D0D;

    private static final int ACTIVE_TEXT_DARK = 0xFF04161C;
    private static final int AUTO_ACTIVE_TEXT = 0xFF06281E;
    private static final int FULL_DOWN_ACTIVE_TEXT = 0xFF1B1300;
    private static final int CENTER_BTN_FILL = 0xFF27496B;
    private static final int FULL_DOWN_FILL = 0xFF4A1F26;
    private static final int NEW_CONTROL_OLD_TYPE = 4;

    private BleManager ble;
    private boolean listenerRegistered;
    private boolean handedOffToDiscover;
    private boolean pendingSyncToast;
    private ConnectionState lastState = ConnectionState.DISCONNECTED;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable autoReconnectRunnable;
    private int autoReconnectAttempts;
    private boolean suppressAutoReconnect;
    private boolean resumed;
    private boolean compactLayout;

    // Top bar status/action (one compact button per state)
    private Button btnConnect;
    private Button btnDisconnect;
    private AlertDialog reconnectDialog;

    // Controls
    private Button btnAuto;
    private Button btnPulse;
    private Button btnFullDown;
    private Button btnMemoryOne;
    private Button btnMemoryTwo;
    private Button btnMemoryThree;
    private SuspensionCarView carView;
    private boolean carVisualInitialized;

    private boolean fullDownHighlighted;

    // Directional hold state
    private final Handler holdHandler = new Handler(Looper.getMainLooper());
    private View activeDirView;
    private Command activeDirCmd;
    private boolean activeDirPulse;
    private Runnable holdRunnable;

    // "Tudo baixo" hold-repeat state (mirrors the original app: repeats while held)
    private boolean activeFullDown;
    private Runnable fullDownRunnable;

    // Memory hold state: recalls while held and records the position after 6 s (original app)
    private final Handler memoryHandler = new Handler(Looper.getMainLooper());
    private View activeMemoryView;
    private Command activeMemoryCmd;
    private Runnable memoryRepeatRunnable;
    private long memoryHoldStart;
    private boolean memoryLongPressDone;

    // Old-control valve reset ticker
    private final Handler resetHandler = new Handler(Looper.getMainLooper());
    private Runnable resetRunnable;
    private int resetWritesDone;

    // Toast throttling
    private long lastErrorToastAt;
    private long lastFullDownToastAt;

    private final View.OnLongClickListener autoLongClickListener = new View.OnLongClickListener() {
        @Override
        public boolean onLongClick(View v) {
            onAutoLongClick();
            return true;
        }
    };

    private final View.OnLongClickListener pulseLongClickListener = new View.OnLongClickListener() {
        @Override
        public boolean onLongClick(View v) {
            onCalibrateLongClick();
            return true;
        }
    };

    private final View.OnTouchListener directionalTouchListener = new View.OnTouchListener() {
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            return handleDirectionalTouch(v, event);
        }
    };

    private final View.OnTouchListener fullDownTouchListener = new View.OnTouchListener() {
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            return handleFullDownTouch(event);
        }
    };

    private final View.OnTouchListener memoryTouchListener = new View.OnTouchListener() {
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            return handleMemoryTouch(v, event);
        }
    };

    // ---------------------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ble = BleManager.getInstance(this);

        Intent intent = getIntent();
        if (intent != null && intent.getBooleanExtra(EXTRA_SYNC_SUCCESS, false)) {
            pendingSyncToast = true;
            intent.removeExtra(EXTRA_SYNC_SUCCESS);
        }

        compactLayout = getResources().getConfiguration().fontScale <= 1.05f;
        setScreen(buildRoot());

        fullDownHighlighted = prefs.getLastMemorySelected() == Command.FULL_DOWN.value();
        updateSelectionViews();
        updatePulseVisual();
        updateAutoVisual();
        refreshStatusUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!listenerRegistered) {
            lastState = ble.getState();
            ble.addListener(this);
            listenerRegistered = true;
        }
        if (ble.isReady()) {
            // Reproduz silenciosamente o status recebido enquanto a tela estava em segundo plano.
            for (byte[] buffered : ble.getBufferedNotifications()) {
                handleStatusNotification(buffered, true);
            }
        }
        refreshStatusUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyKeepScreenOn();
        resumed = true;
        suppressAutoReconnect = false;
        autoReconnectAttempts = 0;
        cancelAutoReconnect();

        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) {
            openDiscover();
            return;
        }

        refreshFromPrefs();

        ConnectionState state = ble.getState();
        if (!ble.isReady()
                && state != ConnectionState.CONNECTING
                && state != ConnectionState.DISCOVERING
                && state != ConnectionState.SCANNING) {
            if (!ble.hasRequiredPermissions(this)) {
                refreshStatusUi();
            } else if (!ble.isBluetoothEnabled()) {
                refreshStatusUi();
            } else {
                ble.connect(this, address);
            }
        }
        refreshStatusUi();
        if (ble.isReady()) {
            RelayService.start(this);
            ensureRelayNotificationPermission();
        }

        if (pendingSyncToast) {
            pendingSyncToast = false;
            toast("Controle sincronizado com sucesso.");
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        cancelAutoReconnect();
        abortActiveDirectionalHold();
        cancelFullDownRepeat();
        cancelMemoryRepeat();
        dismissReconnectDialog();
    }

    @Override
    protected void onStop() {
        super.onStop();
        cancelAutoReconnect();
        cancelDirectionalHold();
        cancelFullDownRepeat();
        cancelMemoryRepeat();
        dismissReconnectDialog();
        if (listenerRegistered) {
            ble.removeListener(this);
            listenerRegistered = false;
        }
    }

    @Override
    protected void onDestroy() {
        cancelAutoReconnect();
        cancelDirectionalHold();
        cancelFullDownRepeat();
        cancelMemoryRepeat();
        dismissReconnectDialog();
        if (listenerRegistered) {
            ble.removeListener(this);
            listenerRegistered = false;
        }
        if (isFinishing() && !handedOffToDiscover && ble != null && !RelayService.isRunning()) {
            ble.disconnect();
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS) {
            boolean granted = permissions != null && grantResults != null && grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            Diag.i(this, "RELAY", "permissão de notificação " + (granted ? "concedida" : "negada"));
            return;
        }
        if (requestCode != REQUEST_PERMISSIONS) return;
        if (ble.hasRequiredPermissions(this)) {
            Diag.i(this, "MAIN", "permissões BLE concedidas; conectando");
            connectNowInternal();
        } else {
            Diag.w(this, "MAIN", "permissões BLE negadas");
            showPermissionSettingsDialog();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SETTINGS) {
            applyKeepScreenOn();
            refreshFromPrefs();
            refreshStatusUi();
        } else if (requestCode == REQUEST_ENABLE_BT) {
            Diag.i(this, "MAIN", "resultado do pedido para ativar Bluetooth resultCode=" + resultCode);
            if (ble.isBluetoothEnabled()) {
                connectNow();
            } else {
                toast("Bluetooth continua desligado.");
                refreshStatusUi();
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // UI construction
    // ---------------------------------------------------------------------------------------------

    private View buildRoot() {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(SportUi.SPORT_BG);

        root.addView(buildTopBar());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = Ui.column(this);
        content.setBackgroundColor(SportUi.SPORT_BG);
        content.addView(buildCarScene());

        LinearLayout body = Ui.column(this);
        body.setPadding(0, 0, 0,
                Ui.dp(this, compactLayout ? CompactHomeLayout.BODY_PAD_BOTTOM_DP : 10));
        body.addView(buildAxisCard("Dianteira",
                new Command[]{Command.FRONT_LEFT_UP, Command.FRONT_UP, Command.FRONT_RIGHT_UP},
                new Command[]{Command.FRONT_LEFT_DOWN, Command.FRONT_DOWN, Command.FRONT_RIGHT_DOWN},
                "Dianteira", R.drawable.ic_axis_front, false));
        body.addView(buildAxisCard("Traseira",
                new Command[]{Command.BACK_LEFT_UP, Command.BACK_UP, Command.BACK_RIGHT_UP},
                new Command[]{Command.BACK_LEFT_DOWN, Command.BACK_DOWN, Command.BACK_RIGHT_DOWN},
                "Traseira", R.drawable.ic_axis_rear, true));
        body.addView(buildRule(true));
        body.addView(buildActionRow());
        body.addView(buildRule(false));
        body.addView(buildMemoryRow());

        content.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(scroll);
        root.addView(SportUi.bottomNav(this, "controle"));
        return root;
    }

    private View buildTopBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(0xFF000000);
        bar.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 4), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, CompactHomeLayout.TOP_BAR_DP)));

        ImageView brand = new ImageView(this);
        brand.setImageResource(R.drawable.brand_abccar);
        brand.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brand.setBackgroundColor(0xFF000000);
        brand.setContentDescription("ABC Car+ Air Suspension");
        bar.addView(brand, new LinearLayout.LayoutParams(Ui.dp(this, 100), Ui.dp(this, 44)));

        btnConnect = newStatusButton();
        btnConnect.setOnClickListener(v -> onConnectClicked());
        bar.addView(btnConnect, statusButtonLp());

        btnDisconnect = newStatusButton();
        btnDisconnect.setOnClickListener(v -> onDisconnectClicked());
        btnDisconnect.setVisibility(View.GONE);
        bar.addView(btnDisconnect, statusButtonLp());

        Button settings = SportUi.iconButton(this, R.drawable.ic_gear, "Abrir configurações", 48,
                SportUi.TEXT, v -> {
                    Intent intent = new Intent(this, SettingsActivity.class);
                    startActivityForResult(intent, REQUEST_SETTINGS);
                });
        bar.addView(settings);
        return bar;
    }

    private LinearLayout.LayoutParams statusButtonLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 48), 1f);
        lp.setMarginStart(Ui.dp(this, 4));
        lp.setMarginEnd(Ui.dp(this, 2));
        return lp;
    }

    private Button newStatusButton() {
        Button button = SportUi.newButton(this);
        button.setTextSize(10.5f);
        button.setSingleLine(true);
        button.setMaxLines(1);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        button.setMinHeight(Ui.dp(this, 48));
        button.setMinimumHeight(Ui.dp(this, 48));
        button.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return button;
    }

    private void styleStatusButton(Button button, int tone) {
        int t = tone == 0 ? SportUi.MUTED : tone;
        int top = SportUi.blend(0xFF1D1D1E, t, 0.16f);
        int bottom = SportUi.blend(0xFF121213, t, 0.10f);
        int stroke = SportUi.blend(0xFF626264, t, 0.55f);
        SportUi.styleButton(button, top, bottom, stroke, t, 999f, true);
        button.setTextColor(t);
    }

    private View buildCarScene() {
        carView = new SuspensionCarView(this);
        carView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return carView;
    }

    private View buildRule(boolean top) {
        PreviewRuleView rule = new PreviewRuleView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, CompactHomeLayout.RULE_DP));
        lp.setMarginStart(Ui.dp(this, CompactHomeLayout.BODY_PAD_H_DP));
        lp.setMarginEnd(Ui.dp(this, CompactHomeLayout.BODY_PAD_H_DP));
        if (top) {
            lp.topMargin = Ui.dp(this, CompactHomeLayout.AXIS_TO_RULE_DP);
            lp.bottomMargin = Ui.dp(this, CompactHomeLayout.RULE_TO_ACTION_DP);
        } else {
            lp.topMargin = Ui.dp(this, CompactHomeLayout.ACTION_TO_RULE_DP);
            lp.bottomMargin = Ui.dp(this, CompactHomeLayout.RULE_TO_MEMORY_DP);
        }
        rule.setLayoutParams(lp);
        return rule;
    }

    private void setPreviewIcon(Button button, int iconRes, int tintColor) {
        Drawable d = getDrawable(iconRes);
        if (d != null) {
            d = d.mutate();
            d.setTint(tintColor);
            int size = Ui.dp(this, 20);
            d.setBounds(0, 0, size, size);
        }
        button.setCompoundDrawablesRelative(d, null, null, null);
        button.setCompoundDrawablePadding(Ui.dp(this, 6));
    }

    private LinearLayout buildAxisCard(String title, Command[] upCmds, Command[] downCmds,
                                       String axisDesc, int iconRes, boolean lastAxis) {
        LinearLayout section = Ui.column(this);
        int sidePad = Ui.dp(this, CompactHomeLayout.BODY_PAD_H_DP);
        section.setPadding(sidePad, 0, sidePad, 0);
        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionLp.bottomMargin = Ui.dp(this,
                lastAxis ? 0 : (compactLayout ? CompactHomeLayout.AXIS_MARGIN_BOTTOM_DP : 14));
        section.setLayoutParams(sectionLp);

        LinearLayout header = Ui.row(this);
        header.addView(SportUi.icon(this, iconRes,
                compactLayout ? 60 : 46, compactLayout ? 27 : 22, 0));
        TextView label = Ui.text(this, title, compactLayout ? 20f : 21f, SportUi.TEXT, true);
        label.setIncludeFontPadding(false);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.setMarginStart(Ui.dp(this, 8));
        header.addView(label, labelLp);
        TextView hint = Ui.text(this, "Segure para mover",
                compactLayout ? 12f : 11.5f, SportUi.MUTED, false);
        hint.setGravity(Gravity.END);
        header.addView(hint);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                compactLayout ? Ui.dp(this, CompactHomeLayout.AXIS_HEADER_DP)
                        : ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = Ui.dp(this,
                compactLayout ? CompactHomeLayout.AXIS_HEADER_MARGIN_BOTTOM_DP : 8);
        section.addView(header, headerLp);

        section.addView(buildAxisRow(upCmds,
                new String[]{"Esq.", "Subir", "Dir."},
                new String[]{axisDesc + " esquerda subir", axisDesc + " subir", axisDesc + " direita subir"},
                true));
        LinearLayout.LayoutParams secondLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secondLp.topMargin = Ui.dp(this,
                compactLayout ? CompactHomeLayout.DIR_ROW_GAP_DP : 6);
        section.addView(buildAxisRow(downCmds,
                new String[]{"Esq.", "Descer", "Dir."},
                new String[]{axisDesc + " esquerda descer", axisDesc + " descer", axisDesc + " direita descer"},
                false), secondLp);
        return section;
    }

    private LinearLayout buildAxisRow(Command[] commands, String[] labels, String[] descriptions, boolean up) {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(Ui.lpMatch());
        for (int i = 0; i < commands.length; i++) {
            boolean center = i == 1;
            final Button button = SportUi.newButton(this);
            button.setText(labels[i]);
            button.setTextSize(compactLayout ? 16.3f : 15.5f);
            button.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
            button.setGravity(Gravity.CENTER);
            int arrow = up ? R.drawable.ic_arrow_up : R.drawable.ic_arrow_down;
            if (center) {
                SportUi.styleButton(button, 0xFFFFD600, 0xFFFFB706,
                        0xFFFFD329, 0xFF120E00, BUTTON_RADIUS_DP, true);
                setPreviewIcon(button, arrow, 0xFF120E00);
                button.setTextColor(0xFF120E00);
            } else {
                SportUi.styleButton(button, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                        SportUi.BTN_STROKE, SportUi.TEXT, BUTTON_RADIUS_DP, false);
                setPreviewIcon(button, arrow, SportUi.TEXT);
                button.setTextColor(SportUi.TEXT);
            }
            button.setContentDescription(descriptions[i]);
            button.setTag(commands[i]);
            button.setOnTouchListener(directionalTouchListener);
            int height = compactLayout
                    ? Ui.dp(this, CompactHomeLayout.DIR_ROW_DP)
                    : ViewGroup.LayoutParams.WRAP_CONTENT;
            if (!compactLayout) {
                button.setMinHeight(Ui.dp(this, CompactHomeLayout.MIN_TOUCH_DP));
                button.setMinimumHeight(Ui.dp(this, CompactHomeLayout.MIN_TOUCH_DP));
                button.setMaxLines(2);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, height, center ? 1.4f : 1f);
            lp.setMarginStart(Ui.dp(this, i == 0 ? 0
                    : compactLayout ? CompactHomeLayout.DIR_ROW_GAP_DP : 6));
            row.addView(button, lp);
        }
        return row;
    }

    private LinearLayout buildActionRow() {
        PreviewActionRow row = new PreviewActionRow(this);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMarginStart(Ui.dp(this, CompactHomeLayout.ACTION_SIDE_INSET_DP));
        rowLp.setMarginEnd(Ui.dp(this, CompactHomeLayout.ACTION_SIDE_INSET_DP));
        row.setLayoutParams(rowLp);

        btnAuto = SportUi.newButton(this);
        btnAuto.setText("Auto");
        btnAuto.setTextSize(15.3f);
        btnAuto.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        btnAuto.setContentDescription("Ajuste automático");
        btnAuto.setOnClickListener(v -> onAutoClick());

        btnFullDown = SportUi.newButton(this);
        btnFullDown.setText("Tudo baixo");
        btnFullDown.setTextSize(15.3f);
        btnFullDown.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        btnFullDown.setContentDescription("Tudo baixo: segure para descer todos os cantos");
        btnFullDown.setOnClickListener(v -> onFullDownClick());
        btnFullDown.setOnTouchListener(fullDownTouchListener);

        btnPulse = SportUi.newButton(this);
        btnPulse.setText("Pulso");
        btnPulse.setTextSize(15.3f);
        btnPulse.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        btnPulse.setContentDescription("Modo pulso");
        btnPulse.setOnClickListener(v -> onPulseClick());

        addWeightedAction(row, btnAuto, 1f, 0);
        addWeightedAction(row, btnFullDown, 1.12f, CompactHomeLayout.ACTION_BUTTON_GAP_DP);
        addWeightedAction(row, btnPulse, 1f, CompactHomeLayout.ACTION_BUTTON_GAP_DP);
        return row;
    }

    private void addWeightedAction(LinearLayout row, Button button, float weight, int startMarginDp) {
        int height = compactLayout
                ? Ui.dp(this, CompactHomeLayout.ACTION_ROW_DP)
                : ViewGroup.LayoutParams.WRAP_CONTENT;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height, weight);
        lp.setMarginStart(Ui.dp(this, startMarginDp));
        if (!compactLayout) {
            button.setMinHeight(Ui.dp(this, CompactHomeLayout.MIN_TOUCH_DP));
            button.setMinimumHeight(Ui.dp(this, CompactHomeLayout.MIN_TOUCH_DP));
            button.setMaxLines(2);
        }
        row.addView(button, lp);
        button.setCompoundDrawablePadding(Ui.dp(this, 6));
    }

    private LinearLayout buildMemoryRow() {
        LinearLayout row = Ui.row(this);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMarginStart(Ui.dp(this, CompactHomeLayout.ACTION_SIDE_INSET_DP));
        rowLp.setMarginEnd(Ui.dp(this, CompactHomeLayout.ACTION_SIDE_INSET_DP));
        row.setLayoutParams(rowLp);
        btnMemoryOne = makeMemoryButton(1, Command.MEMORY_ONE);
        btnMemoryTwo = makeMemoryButton(2, Command.MEMORY_TWO);
        btnMemoryThree = makeMemoryButton(3, Command.MEMORY_THREE);
        addWeightedMemory(row, btnMemoryOne, 0);
        addWeightedMemory(row, btnMemoryTwo, CompactHomeLayout.MEMORY_BUTTON_GAP_DP);
        addWeightedMemory(row, btnMemoryThree, CompactHomeLayout.MEMORY_BUTTON_GAP_DP);
        return row;
    }

    private Button makeMemoryButton(int number, final Command command) {
        Button button = SportUi.newButton(this);
        button.setTextSize(15.3f);
        button.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        button.setContentDescription("Memória " + number);
        button.setTag(command);
        button.setOnClickListener(v -> onMemoryClick(command));
        button.setOnTouchListener(memoryTouchListener);
        styleMemoryButton(button, false, number);
        return button;
    }

    private void addWeightedMemory(LinearLayout row, Button button, int startMarginDp) {
        int height = compactLayout
                ? Ui.dp(this, CompactHomeLayout.MEMORY_ROW_DP)
                : ViewGroup.LayoutParams.WRAP_CONTENT;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height, 1f);
        lp.setMarginStart(Ui.dp(this, startMarginDp));
        if (!compactLayout) {
            button.setMinHeight(Ui.dp(this, CompactHomeLayout.MIN_TOUCH_DP));
            button.setMinimumHeight(Ui.dp(this, CompactHomeLayout.MIN_TOUCH_DP));
            button.setMaxLines(2);
        }
        row.addView(button, lp);
    }

    // ---------------------------------------------------------------------------------------------
    // Visual state
    // ---------------------------------------------------------------------------------------------

    private void applyKeepScreenOn() {
        if (prefs.isKeepScreenOn()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private boolean isOldControl() {
        return prefs.getControlType() == NEW_CONTROL_OLD_TYPE;
    }

    private void refreshFromPrefs() {
        btnAuto.setOnLongClickListener(isOldControl() ? autoLongClickListener : null);
        btnPulse.setOnLongClickListener(isOldControl() ? pulseLongClickListener : null);
        if (prefs.getLastMemorySelected() == Command.FULL_DOWN.value()) {
            fullDownHighlighted = true;
        }
        updateSelectionViews();
        updatePulseVisual();
        updateAutoVisual();
        boolean fullLayout = prefs.isFullLayout();
        String memorySuffix = fullLayout
                ? ". Toque para acionar; segure para registrar a posição."
                : ". Toque para acionar a posição memorizada.";
        btnMemoryOne.setContentDescription("Memória 1" + memorySuffix);
        btnMemoryTwo.setContentDescription("Memória 2" + memorySuffix);
        btnMemoryThree.setContentDescription("Memória 3" + memorySuffix);
    }

    private void updateSelectionViews() {
        int last = prefs.getLastMemorySelected();
        boolean m1 = !fullDownHighlighted && last == Command.MEMORY_ONE.value();
        boolean m2 = !fullDownHighlighted && last == Command.MEMORY_TWO.value();
        boolean m3 = !fullDownHighlighted && last == Command.MEMORY_THREE.value();

        styleMemoryButton(btnMemoryOne, m1, 1);
        styleMemoryButton(btnMemoryTwo, m2, 2);
        styleMemoryButton(btnMemoryThree, m3, 3);
        boolean fullDownActive = !m1 && !m2 && !m3;
        SportUi.styleButton(btnFullDown, PREVIEW_DANGER_TOP, PREVIEW_DANGER_BOTTOM,
                fullDownActive ? 0xFFFF5050 : SportUi.DANGER_STROKE,
                SportUi.DANGER, BUTTON_RADIUS_DP, true);
        setPreviewIcon(btnFullDown, R.drawable.ic_double_down, SportUi.DANGER);
        btnFullDown.setTextColor(SportUi.DANGER);
        btnFullDown.setSelected(fullDownActive);

        int visualState = m1 ? SuspensionCarMath.STATE_MEMORIA_1
                : m2 ? SuspensionCarMath.STATE_MEMORIA_2
                : m3 ? SuspensionCarMath.STATE_MEMORIA_3
                : SuspensionCarMath.STATE_TUDO_BAIXO;
        if (carView != null) {
            if (!carVisualInitialized) {
                carView.setState(visualState, false);
                carVisualInitialized = true;
            } else {
                carView.setState(visualState, true);
            }
        }
    }

    private void styleMemoryButton(Button button, boolean active, int number) {
        if (active) {
            SportUi.styleButton(button, PREVIEW_MEMORY_ACTIVE_FILL, PREVIEW_MEMORY_ACTIVE_FILL,
                    PREVIEW_MEMORY_ACTIVE_STROKE, PREVIEW_MEMORY_ACTIVE_TEXT,
                    BUTTON_RADIUS_DP, true);
        } else {
            SportUi.styleButton(button, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                    SportUi.BTN_STROKE, SportUi.TEXT, BUTTON_RADIUS_DP, false);
        }
        button.setSelected(active);
        setMemoryLabel(button, number, active);
    }

    private void setMemoryLabel(Button button, int number, boolean active) {
        String label = "Memória ";
        String value = String.valueOf(number);
        final SpannableString text = new SpannableString(label + value);
        int start = label.length();
        text.setSpan(new ForegroundColorSpan(active
                        ? PREVIEW_MEMORY_NUMBER_ACTIVE : PREVIEW_MEMORY_NUMBER),
                start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(1.4f),
                start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        button.setText(text);
        button.setTextColor(active ? PREVIEW_MEMORY_ACTIVE_TEXT : SportUi.TEXT);
    }

    private void updatePulseVisual() {
        boolean on = prefs.isPulseEnabled();
        if (on) {
            SportUi.styleButton(btnPulse, 0xFF322702, 0xFF211A04, 0xFFFFCE00,
                    SportUi.YELLOW, BUTTON_RADIUS_DP, false);
            setPreviewIcon(btnPulse, R.drawable.ic_pulse, SportUi.YELLOW);
            btnPulse.setTextColor(SportUi.YELLOW);
        } else {
            SportUi.styleButton(btnPulse, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                    SportUi.BTN_STROKE, SportUi.TEXT, BUTTON_RADIUS_DP, false);
            setPreviewIcon(btnPulse, R.drawable.ic_pulse, SportUi.TEXT);
            btnPulse.setTextColor(SportUi.TEXT);
        }
        btnPulse.setSelected(on);
        if (btnFullDown != null) {
            btnFullDown.setContentDescription(on
                    ? "Tudo baixo no modo pulso: toque para um par de pulsos; segure para repetir até soltar."
                    : "Tudo baixo: segure para descer de forma contínua até soltar");
        }
    }

    private void updateAutoVisual() {
        boolean on = prefs.isAutoEnabled();
        if (on) {
            SportUi.styleButton(btnAuto, 0xFFFFD600, 0xFFFFB706, 0xFFFFD329,
                    0xFF120E00, BUTTON_RADIUS_DP, true);
            setPreviewIcon(btnAuto, R.drawable.ic_auto_a, 0xFF120E00);
            btnAuto.setTextColor(0xFF120E00);
        } else {
            SportUi.styleButton(btnAuto, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                    SportUi.BTN_STROKE, SportUi.TEXT, BUTTON_RADIUS_DP, false);
            setPreviewIcon(btnAuto, R.drawable.ic_auto_a, SportUi.TEXT);
            btnAuto.setTextColor(SportUi.TEXT);
        }
        btnAuto.setSelected(on);
    }

    private void refreshStatusUi() {
        if (btnConnect == null || btnDisconnect == null || ble == null) return;
        ConnectionState state = ble.getState();
        boolean missingPermissions = !ble.hasRequiredPermissions(this);
        boolean bluetoothOff = !missingPermissions && state != ConnectionState.READY && !ble.isBluetoothEnabled();

        String label;
        String action;
        int tone;
        if (missingPermissions) {
            label = "Sem permissão";
            action = "Permitir";
            tone = SportUi.DANGER;
        } else if (bluetoothOff) {
            label = "Bluetooth desligado";
            action = "Reconectar";
            tone = SportUi.DANGER;
        } else {
            switch (state) {
                case READY:
                    label = "Conectado";
                    action = "Desconectar";
                    tone = SportUi.GREEN;
                    break;
                case SCANNING:
                    label = "Escaneando";
                    action = "Conectando…";
                    tone = SportUi.YELLOW;
                    break;
                case CONNECTING:
                case DISCOVERING:
                    label = "Conectando";
                    action = "";
                    tone = SportUi.YELLOW;
                    break;
                case ERROR:
                    label = "Erro";
                    action = "Reconectar";
                    tone = SportUi.DANGER;
                    break;
                case BLUETOOTH_OFF:
                    label = "Bluetooth desligado";
                    action = "Reconectar";
                    tone = SportUi.DANGER;
                    break;
                case DISCONNECTED:
                default:
                    label = "Desconectado";
                    action = "Reconectar";
                    tone = 0;
                    break;
            }
        }

        String text = action.isEmpty()
                ? "● " + label + "…"
                : "● " + label + " · " + action;
        boolean connecting = !missingPermissions && (state == ConnectionState.CONNECTING
                || state == ConnectionState.DISCOVERING
                || state == ConnectionState.SCANNING);

        if (state == ConnectionState.READY && !missingPermissions) {
            btnConnect.setVisibility(View.GONE);
            btnDisconnect.setVisibility(View.VISIBLE);
            btnDisconnect.setEnabled(true);
            btnDisconnect.setText(text);
            btnDisconnect.setContentDescription(label + ". Toque para desconectar do módulo ABC Car.");
            styleStatusButton(btnDisconnect, tone);
        } else {
            btnDisconnect.setVisibility(View.GONE);
            btnConnect.setVisibility(View.VISIBLE);
            btnConnect.setEnabled(missingPermissions || !connecting);
            btnConnect.setText(text);
            String description;
            if (missingPermissions) {
                description = label + ". Toque para permitir o acesso Bluetooth.";
            } else if (connecting) {
                description = label + ". Aguarde a conexão com o módulo ABC Car.";
            } else {
                description = label + ". Toque para reconectar ao módulo ABC Car.";
            }
            btnConnect.setContentDescription(description);
            styleStatusButton(btnConnect, tone);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Status card actions
    // ---------------------------------------------------------------------------------------------

    private void onConnectClicked() {
        vibrate();
        connectNow();
    }

    private void onDisconnectClicked() {
        vibrate();
        suppressAutoReconnect = true;
        autoReconnectAttempts = 0;
        cancelAutoReconnect();
        cancelDirectionalHold();
        cancelFullDownRepeat();
        cancelMemoryRepeat();
        cancelResetValves();
        RelayService.stopAndDisconnect(this);
        refreshStatusUi();
    }

    private void connectNow() {
        suppressAutoReconnect = false;
        autoReconnectAttempts = 0;
        cancelAutoReconnect();
        connectNowInternal();
    }

    private void connectNowInternal() {
        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) {
            openDiscover();
            return;
        }
        if (!ble.hasRequiredPermissions(this)) {
            Diag.i(this, "MAIN", "permissões BLE ausentes; solicitando ao usuário");
            requestPermissions(requiredPermissions(), REQUEST_PERMISSIONS);
            refreshStatusUi();
            return;
        }
        if (!ble.isBluetoothEnabled()) {
            Diag.i(this, "MAIN", "Bluetooth desligado; solicitando ativação ao usuário");
            try {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE_BT);
            } catch (Exception e) {
                Diag.e(this, "MAIN", "falha ao abrir solicitação de Bluetooth; abrindo configurações", e);
                try {
                    startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (Exception ignored) {
                    toast("Bluetooth desligado. Ative o Bluetooth e tente novamente.");
                }
            }
            refreshStatusUi();
            return;
        }
        Diag.i(this, "MAIN", "connectNow() para addr=" + address);
        ble.connect(this, address);
        refreshStatusUi();
    }

    private void ensureRelayNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (prefs.isRelayNotificationAsked()) return;
        prefs.setRelayNotificationAsked(true);
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQUEST_NOTIFICATIONS);
    }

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

    private void showPermissionSettingsDialog() {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Permissão necessária")
                .setMessage("Sem a permissão de Bluetooth o app não consegue conectar ao módulo ABC Car. "
                        + "Abra as configurações do aplicativo e permita o acesso.")
                .setPositiveButton("Abrir configurações", (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", getPackageName(), null)));
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void cancelAutoReconnect() {
        if (autoReconnectRunnable != null) {
            mainHandler.removeCallbacks(autoReconnectRunnable);
            autoReconnectRunnable = null;
        }
    }

    private void scheduleAutoReconnect() {
        if (autoReconnectRunnable != null) return;
        if (!resumed || isFinishing() || isDestroyed() || suppressAutoReconnect) return;
        if (autoReconnectAttempts >= MAX_AUTO_RECONNECT_ATTEMPTS) return;
        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) return;
        if (!ble.hasRequiredPermissions(this) || !ble.isBluetoothEnabled()) return;
        autoReconnectAttempts++;
        final int attempt = autoReconnectAttempts;
        long delay = AUTO_RECONNECT_DELAY_MS * attempt;
        Diag.i(this, "MAIN", "reconexão automática agendada tentativa=" + attempt + "/"
                + MAX_AUTO_RECONNECT_ATTEMPTS + " em " + delay + "ms");
        autoReconnectRunnable = new Runnable() {
            @Override
            public void run() {
                autoReconnectRunnable = null;
                if (!resumed || isFinishing() || isDestroyed() || suppressAutoReconnect) return;
                if (RelayService.isSuppressingReconnect()) return;
                if (!ble.hasRequiredPermissions(MainActivity.this) || !ble.isBluetoothEnabled()) return;
                ConnectionState st = ble.getState();
                if (st == ConnectionState.READY || st == ConnectionState.CONNECTING
                        || st == ConnectionState.DISCOVERING || st == ConnectionState.SCANNING) {
                    return;
                }
                String addr = prefs.getDeviceAddress();
                if (addr == null || addr.trim().isEmpty()) return;
                Diag.i(MainActivity.this, "MAIN", "executando reconexão automática tentativa=" + attempt);
                ble.connect(MainActivity.this, addr.trim());
                refreshStatusUi();
            }
        };
        mainHandler.postDelayed(autoReconnectRunnable, delay);
        if (attempt == 1) {
            toast("Conexão perdida. Reconectando…");
        }
    }

    private void openDiscover() {
        if (isFinishing()) return;
        handedOffToDiscover = true;
        Intent intent = new Intent(this, DiscoverActivity.class);
        intent.putExtra(DiscoverActivity.EXTRA_FROM_SPLASH, false);
        startActivity(intent);
        finish();
    }

    private boolean ensureReady() {
        if (ble.isReady()) return true;
        showReconnectDialog();
        return false;
    }

    private void showReconnectDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (reconnectDialog != null && reconnectDialog.isShowing()) return;
        reconnectDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Sem conexão")
                .setMessage("Sem conexão com o módulo ABC Car.\n\nDeseja reconectar?")
                .setPositiveButton("Reconectar", (dialog, which) -> {
                    dialog.dismiss();
                    connectNow();
                })
                .setNegativeButton("Cancelar", (dialog, which) -> dialog.dismiss())
                .setOnDismissListener(d -> reconnectDialog = null)
                .create();
        reconnectDialog.show();
    }

    private void dismissReconnectDialog() {
        AlertDialog dialog = reconnectDialog;
        reconnectDialog = null;
        if (dialog != null) {
            try {
                if (dialog.isShowing()) dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Command sending
    // ---------------------------------------------------------------------------------------------

    private boolean sendCommand(Command command) {
        if (command == null || !ble.isReady()) return false;
        boolean ok;
        try {
            ok = ble.write(Protocol.commandFrame(prefs.getDeviceIdentifier(), command));
        } catch (RuntimeException e) {
            ok = false;
        }
        Diag.i(this, "CMD", command.name() + " ok=" + ok);
        if (!ok) showErrorToast();
        return ok;
    }

    private void showErrorToast() {
        long now = SystemClock.uptimeMillis();
        if (lastErrorToastAt != 0 && now - lastErrorToastAt < ERROR_TOAST_THROTTLE_MS) return;
        lastErrorToastAt = now;
        toast("Falha ao enviar comando");
    }

    // ---------------------------------------------------------------------------------------------
    // Directional buttons (press, hold-repeat, release)
    // ---------------------------------------------------------------------------------------------

    private boolean handleDirectionalTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (activeDirView != null) return true;
            if (!ensureReady()) return true;
            Command command = (Command) view.getTag();
            if (command == null) return true;

            cancelResetValves();
            cancelMemoryRepeat();
            activeDirView = view;
            activeDirCmd = command;
            activeDirPulse = prefs.isPulseEnabled();
            view.setPressed(true);
            vibrate();
            clearMemorySelection();

            Command first = activeDirPulse ? command.pulseVariant() : command;
            sendCommand(first);
            if (!activeDirPulse) {
                startDirectionalHold();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (view != activeDirView) return true;
            boolean wasPulse = activeDirPulse;
            cancelDirectionalHold();
            if (!wasPulse) {
                // Reset também em ACTION_CANCEL (ex.: rolagem/ligação/interrupção) para não deixar válvulas acionadas.
                resetValves();
            }
            return true;
        }
        return true;
    }

    private void startDirectionalHold() {
        cancelHoldRunnableOnly();
        holdRunnable = new Runnable() {
            @Override
            public void run() {
                if (activeDirView == null || activeDirCmd == null || !ble.isReady() || activeDirPulse) {
                    holdRunnable = null;
                    return;
                }
                sendCommand(activeDirCmd);
                if (holdRunnable == this) {
                    holdHandler.postDelayed(this, HOLD_REPEAT_MS);
                }
            }
        };
        holdHandler.postDelayed(holdRunnable, HOLD_REPEAT_MS);
    }

    private void cancelHoldRunnableOnly() {
        if (holdRunnable != null) {
            holdHandler.removeCallbacks(holdRunnable);
            holdRunnable = null;
        }
    }

    private void cancelDirectionalHold() {
        cancelHoldRunnableOnly();
        View view = activeDirView;
        activeDirView = null;
        activeDirCmd = null;
        activeDirPulse = false;
        if (view != null) view.setPressed(false);
    }

    /** Cancela um direcional pressionado; se ainda havia movimento ativo, envia o reset de válvulas. */
    private void abortActiveDirectionalHold() {
        boolean shouldReset = activeDirView != null && !activeDirPulse && ble != null && ble.isReady();
        cancelDirectionalHold();
        if (shouldReset) {
            resetValves();
        }
    }

    private boolean handleFullDownTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!ensureReady()) return true;
            abortActiveDirectionalHold();
            cancelFullDownRepeat();
            cancelMemoryRepeat();
            cancelResetValves();
            vibrate();
            if (prefs.isPulseEnabled()) {
                // Pulso ligado: cada toque enfileira um par de pulsos (dianteira e
                // traseira); segurar repete o par até soltar, sem usar FULL_DOWN.
                clearMemorySelection();
                btnFullDown.setPressed(true);
                sendFullDownPulsePair(true);
                startFullDownHold(true);
                return true;
            }
            fullDownHighlighted = true;
            updateSelectionViews();
            btnFullDown.setPressed(true);
            sendCommand(Command.FULL_DOWN);
            startFullDownHold(false);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            cancelFullDownRepeat();
            if (btnFullDown != null) btnFullDown.setPressed(false);
            return true;
        }
        return true;
    }

    private void startFullDownHold(final boolean pulseMode) {
        activeFullDown = true;
        fullDownRunnable = new Runnable() {
            @Override
            public void run() {
                if (!activeFullDown || btnFullDown == null || !ble.isReady()) {
                    if (fullDownRunnable == this) {
                        fullDownRunnable = null;
                    }
                    activeFullDown = false;
                    return;
                }
                if (pulseMode) {
                    sendFullDownPulsePair(false);
                } else {
                    sendCommand(Command.FULL_DOWN);
                }
                if (fullDownRunnable == this) {
                    holdHandler.postDelayed(this, HOLD_REPEAT_MS);
                }
            }
        };
        holdHandler.postDelayed(fullDownRunnable, HOLD_REPEAT_MS);
    }

    private void cancelFullDownRepeat() {
        activeFullDown = false;
        if (fullDownRunnable != null) {
            holdHandler.removeCallbacks(fullDownRunnable);
            fullDownRunnable = null;
        }
        if (btnFullDown != null) btnFullDown.setPressed(false);
    }

    private void clearMemorySelection() {
        int before = prefs.getLastMemorySelected();
        boolean changed = before != -1 || fullDownHighlighted;
        prefs.setLastMemorySelected(null);
        fullDownHighlighted = false;
        if (changed) updateSelectionViews();
    }

    private void resetValves() {
        cancelResetValves();
        if (!ble.isReady()) return;
        if (!isOldControl()) {
            sendCommand(Command.RESET_VALVES);
            return;
        }
        // Old control: original app sends two RESET_VALVES writes per 50 ms tick,
        // stopping once 12 writes have been sent (6 ticks), cancelled by a new press.
        resetWritesDone = 0;
        resetRunnable = new Runnable() {
            @Override
            public void run() {
                if (resetRunnable != this) return;
                if (!ble.isReady() || resetWritesDone >= RESET_TOTAL_WRITES) {
                    resetRunnable = null;
                    return;
                }
                sendCommand(Command.RESET_VALVES);
                resetWritesDone++;
                if (resetWritesDone < RESET_TOTAL_WRITES) {
                    sendCommand(Command.RESET_VALVES);
                    resetWritesDone++;
                }
                if (resetWritesDone >= RESET_TOTAL_WRITES) {
                    resetRunnable = null;
                    return;
                }
                resetHandler.postDelayed(this, RESET_TICK_MS);
            }
        };
        resetRunnable.run();
    }

    private void cancelResetValves() {
        if (resetRunnable != null) {
            resetHandler.removeCallbacks(resetRunnable);
            resetRunnable = null;
        }
        resetWritesDone = 0;
    }

    // ---------------------------------------------------------------------------------------------
    // Actions: auto, pulse, full down, memory
    // ---------------------------------------------------------------------------------------------

    private void onAutoClick() {
        if (!ensureReady()) return;
        cancelFullDownRepeat();
        cancelMemoryRepeat();
        vibrate();
        if (isOldControl()) {
            sendCommand(Command.AUTO_ADJUST_ON);
            prefs.setAutoEnabled(true);
            updateAutoVisual();
            toast("Ajuste automático ligado. Segure para desligar.");
        } else {
            boolean enable = !prefs.isAutoEnabled();
            sendCommand(enable ? Command.AUTO_ADJUST_ON : Command.AUTO_ADJUST_OFF);
            prefs.setAutoEnabled(enable);
            updateAutoVisual();
            toast(enable ? "Ajuste automático ligado." : "Ajuste automático desligado.");
        }
    }

    private void onAutoLongClick() {
        if (!ensureReady()) return;
        cancelFullDownRepeat();
        vibrate();
        sendCommand(Command.AUTO_ADJUST_OFF);
        prefs.setAutoEnabled(false);
        updateAutoVisual();
        toast("Ajuste automático desligado.");
    }

    private void onPulseClick() {
        vibrate();
        boolean enable = !prefs.isPulseEnabled();
        prefs.setPulseEnabled(enable);
        updatePulseVisual();
        toast(enable ? "Modo pulso ativado." : "Modo pulso desativado.");
    }

    private void onCalibrateLongClick() {
        if (!isOldControl()) return;
        if (!ensureReady()) return;
        vibrate();
        sendCommand(Command.CALIBRATE);
        toast("Comando de calibração enviado.");
    }

    private void onFullDownClick() {
        if (!ensureReady()) return;
        if (prefs.isPulseEnabled()) {
            // Acessibilidade, teclado ou performClick(): um par de pulsos, sem
            // FULL_DOWN; o repeat por segurar só existe no toque mantido.
            abortActiveDirectionalHold();
            cancelFullDownRepeat();
            cancelMemoryRepeat();
            cancelResetValves();
            vibrate();
            clearMemorySelection();
            sendFullDownPulsePair(true);
            return;
        }
        cancelDirectionalHold();
        cancelFullDownRepeat();
        cancelResetValves();
        vibrate();
        // FULL_DOWN clears the visible memory selection but leaves the stored
        // last-memory preference untouched, matching the original app.
        fullDownHighlighted = true;
        updateSelectionViews();
        sendCommand(Command.FULL_DOWN);
    }

    /**
     * Pulse mode "Tudo baixo": each action/tick enqueues FRONT_DOWN_PULSE then
     * BACK_DOWN_PULSE once each through the existing serialized BLE write path.
     * Never falls back to FULL_DOWN. A failed write is not replaced by a retry
     * within the same tick; the hold loop continues on the next tick.
     */
    private void sendFullDownPulsePair(boolean announce) {
        FullDownAction.Outcome outcome = FullDownAction.sendTap(this::sendCommand, true);
        switch (outcome) {
            case PULSE_PAIR_SENT:
                if (announce) {
                    Diag.i(this, "CMD", "Tudo baixo em pulso: dianteira e traseira enfileirados uma vez cada");
                }
                break;
            case PULSE_FRONT_FAILED:
                Diag.w(this, "CMD", "Tudo baixo em pulso abortado: pulso dianteiro falhou; nada enfileirado");
                break;
            case PULSE_REAR_FAILED:
                Diag.w(this, "CMD", "Tudo baixo em pulso parcial: dianteira enfileirada, traseira falhou; sem fallback");
                break;
            default:
                Diag.w(this, "CMD", "Tudo baixo em pulso: resultado inesperado " + outcome);
                break;
        }
    }

    private void onMemoryClick(Command command) {
        if (command == null) return;
        if (!ensureReady()) return;
        cancelFullDownRepeat();
        cancelMemoryRepeat();
        vibrate();
        cancelResetValves();
        prefs.setLastMemorySelected((int) command.value());
        fullDownHighlighted = false;
        updateSelectionViews();
        sendCommand(command);
    }

    private boolean handleMemoryTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!ensureReady()) return true;
            Command command = (Command) view.getTag();
            if (command == null || !command.isMemoryCommand()) return true;
            abortActiveDirectionalHold();
            cancelFullDownRepeat();
            cancelMemoryRepeat();
            cancelResetValves();
            vibrate();
            activeMemoryView = view;
            activeMemoryCmd = command;
            memoryLongPressDone = false;
            memoryHoldStart = SystemClock.uptimeMillis();
            view.setPressed(true);
            prefs.setLastMemorySelected((int) command.value());
            fullDownHighlighted = false;
            updateSelectionViews();
            sendCommand(command);
            memoryRepeatRunnable = new Runnable() {
                @Override
                public void run() {
                    if (activeMemoryView == null || activeMemoryCmd == null || !ble.isReady()) {
                        cancelMemoryRepeat();
                        return;
                    }
                    sendCommand(activeMemoryCmd);
                    if (!memoryLongPressDone
                            && SystemClock.uptimeMillis() - memoryHoldStart >= MEMORY_LONG_PRESS_MS) {
                        memoryLongPressDone = true;
                        recordMemoryPosition(activeMemoryCmd);
                    }
                    if (memoryRepeatRunnable == this) {
                        memoryHandler.postDelayed(this, HOLD_REPEAT_MS);
                    }
                }
            };
            memoryHandler.postDelayed(memoryRepeatRunnable, HOLD_REPEAT_MS);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (view == activeMemoryView) {
                cancelMemoryRepeat();
            }
            return true;
        }
        return true;
    }

    private void recordMemoryPosition(Command command) {
        if (command == null || !prefs.isFullLayout()) return;
        vibrate();
        prefs.setLastMemorySelected((int) command.value());
        fullDownHighlighted = false;
        updateSelectionViews();
        toast("Posição da memória registrada");
    }

    private void cancelMemoryRepeat() {
        if (memoryRepeatRunnable != null) {
            memoryHandler.removeCallbacks(memoryRepeatRunnable);
            memoryRepeatRunnable = null;
        }
        View view = activeMemoryView;
        activeMemoryView = null;
        activeMemoryCmd = null;
        memoryLongPressDone = false;
        if (view != null) view.setPressed(false);
    }

    // ---------------------------------------------------------------------------------------------
    // BleManager.Listener
    // ---------------------------------------------------------------------------------------------

    @Override
    public void onStateChanged(final ConnectionState state, final String message) {
        runOnUi(() -> {
            ConnectionState previous = lastState;
            lastState = state;
            if (state == ConnectionState.READY) {
                autoReconnectAttempts = 0;
                cancelAutoReconnect();
                RelayService.start(MainActivity.this);
                ensureRelayNotificationPermission();
                if (previous != ConnectionState.READY) {
                    toast("Conectado ao módulo ABC Car.");
                }
            } else {
                if (previous == ConnectionState.READY) {
                    cancelDirectionalHold();
                    cancelFullDownRepeat();
                    cancelMemoryRepeat();
                    cancelResetValves();
                }
                if ((state == ConnectionState.DISCONNECTED || state == ConnectionState.ERROR)
                        && (previous == ConnectionState.READY || autoReconnectAttempts > 0)
                        && !RelayService.isSuppressingReconnect()) {
                    scheduleAutoReconnect();
                }
            }
            refreshStatusUi();
        });
    }

    @Override
    public void onNotification(final byte[] value) {
        runOnUi(() -> handleStatusNotification(value, false));
    }

    @Override
    public void onWriteResult(final boolean success) {
        if (success) return;
        runOnUi(this::showErrorToast);
    }

    private void handleStatusNotification(byte[] value, boolean replay) {
        Status status = Protocol.parseStatus(value);
        if (status == null) return;

        if (status.backlightColor != null) {
            prefs.setColor(ColorLight.Command.BACKLIGHT, status.backlightColor);
        }
        if (status.specialColor != null) {
            prefs.setColor(ColorLight.Command.SPECIAL, status.specialColor);
        }
        if (status.backlightSeconds != null) {
            prefs.setBacklightTime(status.backlightSeconds);
        }
        if (status.autoEnabled != null) {
            prefs.setAutoEnabled(status.autoEnabled);
        }

        boolean wasFullDown = fullDownHighlighted;
        if (status.selected != null) {
            if (status.selected.isMemoryCommand()) {
                prefs.setLastMemorySelected((int) status.selected.value());
            } else {
                prefs.setLastMemorySelected(null);
            }
            fullDownHighlighted = status.fullDown;
        } else if (status.fullDown) {
            fullDownHighlighted = true;
        }

        updateAutoVisual();
        updateSelectionViews();

        if (status.fullDown && !wasFullDown && !replay) {
            vibrate();
            long now = SystemClock.uptimeMillis();
            if (lastFullDownToastAt != 0 && now - lastFullDownToastAt < FULL_DOWN_TOAST_THROTTLE_MS) {
                return;
            }
            lastFullDownToastAt = now;
            toast("Descida total acionada.");
        }
    }

    private void runOnUi(Runnable action) {
        if (isFinishing() || isDestroyed()) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) action.run();
            });
        }
    }
}
