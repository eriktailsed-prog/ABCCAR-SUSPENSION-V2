package br.eriktails.abccar.ui;

import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.core.ColorLight;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Protocol;

/**
 * Color picker for one lighting target (backlight or special commands).
 * Selecting a swatch never transmits anything; only "Salvar" and
 * "Remover cor" send the color to the module, connecting first when needed.
 */
public class SelectColorActivity extends BaseActivity {

    public static final String EXTRA_COMMAND = "command";
    public static final String EXTRA_COLOR = "color";

    private static final ColorLight.Colors[] SWATCH_COLORS = {
            ColorLight.Colors.BLACK,
            ColorLight.Colors.RED,
            ColorLight.Colors.GREEN,
            ColorLight.Colors.BLUE,
            ColorLight.Colors.YELLOW,
            ColorLight.Colors.MAGENTA,
            ColorLight.Colors.CYAN,
            ColorLight.Colors.WHITE
    };

    private static final long CONNECT_TIMEOUT_MS = 12000L;
    private static final long DISCONNECTED_GRACE_MS = 1500L;

    private static final class SwatchRefs {
        final ColorLight.Colors color;
        final FrameLayout halo;
        final LightUi.ColorSwatchView circle;
        final TextView check;
        final TextView label;
        final LinearLayout cell;

        SwatchRefs(ColorLight.Colors color, FrameLayout halo, LightUi.ColorSwatchView circle, TextView check,
                   TextView label, LinearLayout cell) {
            this.color = color;
            this.halo = halo;
            this.circle = circle;
            this.check = check;
            this.label = label;
            this.cell = cell;
        }
    }

    private BleManager ble;
    private boolean listenerRegistered;
    private ColorLight.Command command = ColorLight.Command.BACKLIGHT;
    private LightDraft colorDraft = new LightDraft(ColorLight.Command.BACKLIGHT, ColorLight.Colors.BLACK);

    private ColorLight.Colors selectedColor() {
        return colorDraft.getDraft();
    }

    private final List<SwatchRefs> swatches = new ArrayList<>();
    private LightUi.LightingPreviewView lightingPreview;
    private LightUi.ColorSwatchView previewSwatch;
    private TextView tvPreview;
    private TextView tvStatus;
    private Button btnRemove;
    private Button btnCancel;
    private Button btnSave;

    private boolean busy;
    private ColorLight pendingColor;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingTimeoutRunnable;
    private Runnable disconnectedCheckRunnable;

    private final BleManager.Listener bleListener = new BleManager.Listener() {
        @Override
        public void onStateChanged(ConnectionState state, String message) {
            runOnUi(() -> handleStateChanged(state, message));
        }
    };

    // ---------------------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ble = BleManager.getInstance(this);
        resolveExtras();
        setScreen(buildRoot());
        updateSelectionVisuals();
        updateBusyUi();
        refreshStatusHint();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!listenerRegistered) {
            ble.addListener(bleListener);
            listenerRegistered = true;
        }
        refreshStatusHint();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (listenerRegistered) {
            ble.removeListener(bleListener);
            listenerRegistered = false;
        }
        clearPending();
    }

    private void resolveExtras() {
        Intent intent = getIntent();
        String cmdExtra = intent != null ? intent.getStringExtra(EXTRA_COMMAND) : null;
        ColorLight.Command parsed = ColorLight.Command.fromValue(cmdExtra);
        if (parsed == null && cmdExtra != null) {
            try {
                parsed = ColorLight.Command.valueOf(cmdExtra.trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        command = parsed != null ? parsed : ColorLight.Command.BACKLIGHT;

        ColorLight.Colors saved = prefs.getColor(command);
        if (saved == null) saved = ColorLight.Colors.BLACK;
        int colorExtra = intent != null ? intent.getIntExtra(EXTRA_COLOR, saved.value()) : saved.value();
        ColorLight.Colors initial = ColorLight.Colors.fromInt(colorExtra);
        colorDraft = new LightDraft(command, saved);
        if (initial != null) colorDraft.select(initial);
    }

    // ---------------------------------------------------------------------------------------------
    // UI construction
    // ---------------------------------------------------------------------------------------------

    private View buildRoot() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(SportUi.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(SportUi.BG);
        scroll.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = Ui.column(this);
        content.setBackgroundColor(SportUi.BG);
        content.setPadding(0, 0, 0, Ui.dp(this, 22));
        content.addView(SportUi.screenHeader(this, titleFor(command), v -> cancelAndFinish()));

        LinearLayout body = Ui.column(this);
        int padH = Ui.dp(this, 14);
        body.setPadding(padH, 0, padH, 0);

        TextView instruction = Ui.text(this, instructionFor(command), 13.5f, SportUi.MUTED, false);
        LinearLayout.LayoutParams instrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        instrLp.topMargin = Ui.dp(this, 2);
        instrLp.bottomMargin = Ui.dp(this, 8);
        body.addView(instruction, instrLp);

        lightingPreview = new LightUi.LightingPreviewView(this);
        body.addView(lightingPreview, Ui.lpMatch());
        body.addView(Ui.spacer(this, 8));

        body.addView(buildPreviewCard());
        body.addView(Ui.spacer(this, 10));
        body.addView(buildPaletteCard());
        body.addView(Ui.spacer(this, 14));
        body.addView(buildButtonsRow());

        tvStatus = Ui.text(this, "", 12.5f, SportUi.MUTED, false);
        tvStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = Ui.dp(this, 10);
        body.addView(tvStatus, statusLp);

        content.addView(body, Ui.lpMatch());
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll);
        return root;
    }

    private LinearLayout buildPreviewCard() {
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));

        LinearLayout row = Ui.row(this);

        previewSwatch = new LightUi.ColorSwatchView(this);
        previewSwatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(previewSwatch, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));

        LinearLayout texts = Ui.column(this);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.setMarginStart(Ui.dp(this, 12));
        texts.setLayoutParams(textsLp);
        TextView label = Ui.text(this, "Cor selecionada", 11.5f, SportUi.MUTED, true);
        label.setAllCaps(true);
        label.setLetterSpacing(0.06f);
        texts.addView(label);
        tvPreview = Ui.text(this, "", 16f, SportUi.TEXT, true);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        previewLp.topMargin = Ui.dp(this, 2);
        texts.addView(tvPreview, previewLp);
        row.addView(texts);

        card.addView(row);
        return card;
    }

    private LinearLayout buildPaletteCard() {
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 10));

        TextView section = Ui.text(this, "Cores disponíveis", 12f, SportUi.MUTED, true);
        section.setAllCaps(true);
        section.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionLp.leftMargin = Ui.dp(this, 2);
        sectionLp.bottomMargin = Ui.dp(this, 6);
        card.addView(section, sectionLp);

        swatches.clear();

        LinearLayout firstRow = Ui.row(this);
        firstRow.setLayoutParams(Ui.lpMatch());
        for (int i = 0; i < 4; i++) {
            firstRow.addView(buildSwatchCell(SWATCH_COLORS[i]), weightedCellLp(i == 0 ? 0 : 4));
        }
        card.addView(firstRow);

        LinearLayout secondRow = Ui.row(this);
        LinearLayout.LayoutParams secondRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secondRowLp.topMargin = Ui.dp(this, 4);
        for (int i = 4; i < 8; i++) {
            secondRow.addView(buildSwatchCell(SWATCH_COLORS[i]), weightedCellLp(i == 4 ? 0 : 4));
        }
        card.addView(secondRow, secondRowLp);
        return card;
    }

    private LinearLayout.LayoutParams weightedCellLp(int startMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(Ui.dp(this, startMarginDp));
        return lp;
    }

    private LinearLayout buildSwatchCell(final ColorLight.Colors color) {
        LinearLayout cell = Ui.column(this);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setMinimumHeight(Ui.dp(this, 88));
        cell.setBackground(SportUi.selectableBackground(this, 12f, SportUi.YELLOW));
        cell.setPadding(Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 4));
        cell.setClickable(true);
        cell.setFocusable(true);

        FrameLayout halo = new FrameLayout(this);
        halo.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));

        LightUi.ColorSwatchView circle = new LightUi.ColorSwatchView(this);
        circle.setColor(color);
        circle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams circleLp = new FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
        circleLp.gravity = Gravity.CENTER;
        halo.addView(circle, circleLp);

        TextView check = Ui.text(this, "✓", 20f, LightUi.checkColorFor(color), true);
        check.setGravity(Gravity.CENTER);
        check.setVisibility(View.INVISIBLE);
        check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams checkLp = new FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
        checkLp.gravity = Gravity.CENTER;
        halo.addView(check, checkLp);
        cell.addView(halo);

        TextView label = Ui.text(this, colorLabel(color), 11.5f, SportUi.MUTED, false);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = Ui.dp(this, 3);
        cell.addView(label, labelLp);

        cell.setOnClickListener(v -> selectColor(color));
        swatches.add(new SwatchRefs(color, halo, circle, check, label, cell));
        return cell;
    }

    private LinearLayout buildButtonsRow() {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(Ui.lpMatch());

        btnRemove = SportUi.newButton(this);
        btnRemove.setText("Remover cor");
        btnRemove.setTextSize(12.5f);
        btnRemove.setSingleLine(true);
        btnRemove.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        btnRemove.setContentDescription("Remover cor");
        btnRemove.setOnClickListener(v -> onRemoveClick());
        row.addView(btnRemove, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1.05f));

        btnCancel = SportUi.newButton(this);
        btnCancel.setText("Cancelar");
        btnCancel.setTextSize(12.5f);
        btnCancel.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        SportUi.styleButton(btnCancel, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
        btnCancel.setTextColor(SportUi.TEXT);
        btnCancel.setContentDescription("Cancelar e restaurar a cor anterior");
        btnCancel.setOnClickListener(v -> onCancelClick());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 50), 0.9f);
        cancelLp.setMarginStart(Ui.dp(this, 6));
        row.addView(btnCancel, cancelLp);

        btnSave = SportUi.newButton(this);
        btnSave.setText("Salvar");
        btnSave.setTextSize(13.5f);
        btnSave.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        SportUi.styleButton(btnSave, SportUi.YELLOW_BRIGHT, SportUi.YELLOW_DEEP,
                SportUi.YELLOW_STROKE, SportUi.ON_YELLOW, 12f, true);
        btnSave.setTextColor(SportUi.ON_YELLOW);
        btnSave.setContentDescription("Salvar cor");
        btnSave.setOnClickListener(v -> onSaveClick());
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 50), 1.15f);
        saveLp.setMarginStart(Ui.dp(this, 6));
        row.addView(btnSave, saveLp);
        return row;
    }

    // ---------------------------------------------------------------------------------------------
    // Visual state (selection only; never sends commands)
    // ---------------------------------------------------------------------------------------------

    private void selectColor(ColorLight.Colors color) {
        if (color == null || busy) return;
        if (selectedColor() == color) return;
        colorDraft.select(color);
        vibrate();
        updateSelectionVisuals();
    }

    private void updateSelectionVisuals() {
        ColorLight.Colors selected = selectedColor();
        ColorLight.Colors persistedBacklight = prefs.getColor(ColorLight.Command.BACKLIGHT);
        if (persistedBacklight == null) persistedBacklight = ColorLight.Colors.BLACK;
        ColorLight.Colors persistedSpecial = prefs.getColor(ColorLight.Command.SPECIAL);
        if (persistedSpecial == null) persistedSpecial = ColorLight.Colors.BLACK;
        if (lightingPreview != null) {
            if (command == ColorLight.Command.SPECIAL) {
                lightingPreview.setColors(persistedBacklight, selected);
            } else {
                lightingPreview.setColors(selected, persistedSpecial);
            }
        }
        for (SwatchRefs ref : swatches) {
            boolean isSelected = ref.color == selected;
            if (isSelected) {
                ref.halo.setBackground(Ui.roundedStroke(this, 0x00000000, 30f, SportUi.YELLOW, 2.5f));
            } else {
                ref.halo.setBackground(null);
            }
            ref.circle.setColor(ref.color);
            ref.check.setTextColor(LightUi.checkColorFor(ref.color));
            ref.check.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
            ref.label.setTextColor(isSelected ? SportUi.TEXT : SportUi.MUTED);
            ref.label.setTypeface(isSelected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            ref.cell.setSelected(isSelected);
            ref.cell.setContentDescription("Cor " + colorLabel(ref.color)
                    + (isSelected ? ", selecionada" : ""));
        }
        if (previewSwatch != null) {
            previewSwatch.setColor(selected);
        }
        if (tvPreview != null) {
            tvPreview.setText(selected == ColorLight.Colors.BLACK
                    ? "Sem cor (desligada)"
                    : colorLabel(selected));
        }
        if (btnRemove != null) {
            boolean noColor = selected == ColorLight.Colors.BLACK;
            if (noColor) {
                SportUi.styleButton(btnRemove, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                        SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
                btnRemove.setTextColor(SportUi.TEXT);
            } else {
                SportUi.styleButton(btnRemove, SportUi.DANGER_BG_TOP, SportUi.DANGER_BG_BOTTOM,
                        SportUi.DANGER_STROKE, SportUi.DANGER, 12f, true);
                btnRemove.setTextColor(SportUi.DANGER);
            }
            btnRemove.setSelected(noColor);
        }
    }

    private void updateBusyUi() {
        if (btnSave != null) btnSave.setEnabled(!busy);
        if (btnRemove != null) btnRemove.setEnabled(!busy);
        if (btnCancel != null) btnCancel.setEnabled(!busy);
        for (SwatchRefs ref : swatches) {
            ref.cell.setEnabled(!busy);
            ref.cell.setAlpha(busy ? 0.55f : 1f);
        }
    }

    private void setBusy(boolean value) {
        busy = value;
        updateBusyUi();
    }

    private void refreshStatusHint() {
        if (tvStatus == null) return;
        if (busy) {
            tvStatus.setText("Conectando ao módulo ABC Car…");
            tvStatus.setTextColor(SportUi.YELLOW);
            return;
        }
        ConnectionState state = ble.getState();
        if (state == ConnectionState.READY) {
            tvStatus.setText("Conectado. A cor só é enviada ao módulo ao tocar em Salvar ou Remover cor.");
            tvStatus.setTextColor(SportUi.MUTED);
        } else if (state == ConnectionState.CONNECTING || state == ConnectionState.DISCOVERING) {
            tvStatus.setText("Conectando ao módulo ABC Car…");
            tvStatus.setTextColor(SportUi.YELLOW);
        } else {
            tvStatus.setText("Sem conexão. Ao salvar, o app tentará conectar ao módulo antes de enviar a cor.");
            tvStatus.setTextColor(SportUi.MUTED);
        }
    }

    private void onCancelClick() {
        if (busy) return;
        vibrate();
        cancelAndFinish();
    }

    /** Discards the local draft, restoring the persisted color preview, without sending anything. */
    private void cancelAndFinish() {
        colorDraft.cancel();
        updateSelectionVisuals();
        finish();
    }

    // ---------------------------------------------------------------------------------------------
    // Saving (only triggered by explicit button taps)
    // ---------------------------------------------------------------------------------------------

    private void onSaveClick() {
        if (busy) return;
        vibrate();
        saveColor(selectedColor());
    }

    private void onRemoveClick() {
        if (busy) return;
        vibrate();
        colorDraft.select(ColorLight.Colors.BLACK);
        updateSelectionVisuals();
        saveColor(ColorLight.Colors.BLACK);
    }

    private void saveColor(ColorLight.Colors color) {
        if (busy) return;
        ColorLight target = new ColorLight(command, color);
        if (ble.isReady()) {
            if (sendColor(target)) {
                colorDraft.commit();
                prefs.setColor(command, color);
                toast("Cor enviada.");
                finish();
            } else {
                toast("Falha ao enviar comando");
            }
            return;
        }
        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) {
            toast("Sincronize o controle primeiro.");
            return;
        }
        if (!ble.isBluetoothEnabled()) {
            toast("Bluetooth desligado. Ative o Bluetooth e tente novamente.");
            refreshStatusHint();
            return;
        }
        pendingColor = target;
        setBusy(true);
        startPendingTimeout();
        ble.connect(this, address);
        refreshStatusHint();
    }

    private boolean sendColor(ColorLight target) {
        boolean ok;
        try {
            ok = ble.write(Protocol.colorFrame(prefs.getDeviceIdentifier(), target));
        } catch (RuntimeException e) {
            ok = false;
        }
        Diag.i(this, "CMD", "color target=" + (target != null ? target.getCommand() : "--")
                + " ok=" + ok);
        return ok;
    }

    private void handleStateChanged(ConnectionState state, String message) {
        if (state == ConnectionState.READY) {
            cancelDisconnectedCheck();
            if (pendingColor != null) {
                ColorLight target = pendingColor;
                pendingColor = null;
                cancelPendingTimeout();
                setBusy(false);
                if (sendColor(target)) {
                    colorDraft.commit();
                    prefs.setColor(command, target.getColor());
                    toast("Cor enviada.");
                    finish();
                } else {
                    toast("Falha ao enviar comando");
                    refreshStatusHint();
                }
            } else {
                refreshStatusHint();
            }
            return;
        }
        if (pendingColor != null) {
            if (state == ConnectionState.ERROR || state == ConnectionState.BLUETOOTH_OFF) {
                failPending();
                return;
            }
            if (state == ConnectionState.DISCONNECTED) {
                // A DISCONNECTED callback posted just before connect() can arrive
                // late; only fail if the manager is still not connecting shortly after.
                cancelDisconnectedCheck();
                disconnectedCheckRunnable = new Runnable() {
                    @Override
                    public void run() {
                        disconnectedCheckRunnable = null;
                        if (pendingColor == null) return;
                        ConnectionState current = ble.getState();
                        if (!ble.isReady() && (current == ConnectionState.DISCONNECTED
                                || current == ConnectionState.BLUETOOTH_OFF
                                || current == ConnectionState.ERROR)) {
                            failPending();
                        }
                    }
                };
                handler.postDelayed(disconnectedCheckRunnable, DISCONNECTED_GRACE_MS);
            }
        }
        refreshStatusHint();
    }

    private void startPendingTimeout() {
        cancelPendingTimeout();
        pendingTimeoutRunnable = new Runnable() {
            @Override
            public void run() {
                pendingTimeoutRunnable = null;
                if (pendingColor != null && !ble.isReady()) {
                    failPending();
                }
            }
        };
        handler.postDelayed(pendingTimeoutRunnable, CONNECT_TIMEOUT_MS);
    }

    private void cancelPendingTimeout() {
        if (pendingTimeoutRunnable != null) {
            handler.removeCallbacks(pendingTimeoutRunnable);
            pendingTimeoutRunnable = null;
        }
    }

    private void cancelDisconnectedCheck() {
        if (disconnectedCheckRunnable != null) {
            handler.removeCallbacks(disconnectedCheckRunnable);
            disconnectedCheckRunnable = null;
        }
    }

    private void failPending() {
        pendingColor = null;
        cancelPendingTimeout();
        cancelDisconnectedCheck();
        setBusy(false);
        toast("Falha ao conectar");
        refreshStatusHint();
    }

    private void clearPending() {
        pendingColor = null;
        cancelPendingTimeout();
        cancelDisconnectedCheck();
        busy = false;
        updateBusyUi();
    }

    // ---------------------------------------------------------------------------------------------
    // Labels & helpers
    // ---------------------------------------------------------------------------------------------

    static String colorLabel(ColorLight.Colors color) {
        if (color == null) return "Sem cor";
        switch (color) {
            case RED:
                return "Vermelho";
            case GREEN:
                return "Verde";
            case BLUE:
                return "Azul";
            case YELLOW:
                return "Amarelo";
            case MAGENTA:
                return "Magenta";
            case CYAN:
                return "Ciano";
            case WHITE:
                return "Branco";
            case BLACK:
            default:
                return "Sem cor";
        }
    }

    private static String titleFor(ColorLight.Command command) {
        if (command == ColorLight.Command.SPECIAL) return "Comandos especiais";
        return "Luz de fundo";
    }

    private static String instructionFor(ColorLight.Command command) {
        if (command == ColorLight.Command.SPECIAL) {
            return "Escolha uma cor para os comandos especiais.";
        }
        return "Escolha uma cor para a luz de fundo.";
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
