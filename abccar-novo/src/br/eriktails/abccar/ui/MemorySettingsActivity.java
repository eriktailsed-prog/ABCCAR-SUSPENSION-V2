package br.eriktails.abccar.ui;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Protocol;

/**
 * Memory height configuration: edits the four corner heights (0..100) of memory slots 1..3,
 * sends a test frame or saves the slot to the module. Mirrors the behaviour of the original
 * app's MemorySettingsActivity/MemorySettingsPresenter with cleaner state handling:
 * preferences are only updated after the save frame is successfully enqueued.
 */
public class MemorySettingsActivity extends BaseActivity {

    private static final int OP_NONE = 0;
    private static final int OP_SAVE = 1;
    private static final int OP_TEST = 2;

    private static final long REPEAT_DELAY_MS = 200L;
    private static final long REPEAT_INTERVAL_MS = 100L;

    private static final int MIN_HEIGHT = 0;
    private static final int MAX_HEIGHT = 100;

    private static final int SELECTED_CORNER_FILL = 0xFF11303D;
    private static final int DIRTY_BADGE_FILL = 0xFF3A321A;

    private static final Command[] MEMORIES = {
            Command.SAVE_MEMORY_ONE, Command.SAVE_MEMORY_TWO, Command.SAVE_MEMORY_THREE
    };
    private static final String[] MEMORY_LABELS = {"Memória 1", "Memória 2", "Memória 3"};
    /** Index order matches {@link #values}: leftFront, rightFront, leftBack, rightBack. */
    private static final String[] CORNER_LABELS = {
            "Dianteira esquerda", "Dianteira direita", "Traseira esquerda", "Traseira direita"
    };

    private BleManager ble;

    // ---- state
    private Command selectedMemory = Command.SAVE_MEMORY_ONE;
    /** {leftFront, rightFront, leftBack, rightBack} */
    private final int[] values = {100, 100, 100, 100};
    private boolean editing;
    private int selectedCorner = 0;
    private int pendingOperation = OP_NONE;

    // ---- views
    private final Button[] memoryButtons = new Button[3];
    private final LinearLayout[] cornerCards = new LinearLayout[4];
    private final TextView[] cornerLabelViews = new TextView[4];
    private final TextView[] cornerValueViews = new TextView[4];
    private TextView adjustHintView;
    private TextView dirtyBadgeView;
    private TextView memoryNoticeView;
    private SeekBar heightSeekBar;
    private MemoryCarStage carStage;
    private boolean updatingSlider;

    // ---- press-and-hold repeat (single active button at a time)
    private final Handler repeatHandler = new Handler(Looper.getMainLooper());
    private Runnable repeatRunnable;

    private final BleManager.Listener bleListener = new BleManager.Listener() {
        @Override
        public void onStateChanged(ConnectionState state, String msg) {
            runOnMain(() -> handleBleState(state));
        }
    };

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ble = BleManager.getInstance(this);
        restoreOrLoadState(savedInstanceState);
        buildUi();
        updateAllUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        ble.addListener(bleListener);
        // The listener is removed in onStop; if a pending connection finished (or failed)
        // while the screen was in the background, reconcile it now with the current state.
        if (pendingOperation != OP_NONE) {
            handleBleState(ble.getState());
        }
    }

    @Override
    protected void onStop() {
        stopRepeat();
        ble.removeListener(bleListener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        stopRepeat();
        pendingOperation = OP_NONE;
        try {
            ble.removeListener(bleListener);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("selected_memory", memoryIndex(selectedMemory));
        outState.putIntArray("values", values.clone());
        outState.putBoolean("editing", editing);
        outState.putInt("selected_corner", selectedCorner);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (editing) {
            Ui.confirmDiscard(this, () -> finish());
        } else {
            finish();
        }
    }

    private void restoreOrLoadState(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            loadValues(selectedMemory);
            return;
        }
        int index = clamp(savedInstanceState.getInt("selected_memory", 0), 0, MEMORIES.length - 1);
        selectedMemory = MEMORIES[index];
        int[] saved = savedInstanceState.getIntArray("values");
        if (saved != null && saved.length == 4) {
            for (int i = 0; i < 4; i++) {
                values[i] = clamp(saved[i], MIN_HEIGHT, MAX_HEIGHT);
            }
        } else {
            loadValues(selectedMemory);
        }
        editing = savedInstanceState.getBoolean("editing", false);
        selectedCorner = clamp(savedInstanceState.getInt("selected_corner", 0), 0, 3);
    }

    // ------------------------------------------------------------------ UI construction

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(SportUi.BG);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(SportUi.BG);
        root.setPadding(0, 0, 0, Ui.dp(this, 20));
        root.addView(SportUi.screenHeader(this, "Configurar memórias", v -> handleBack()));

        LinearLayout body = Ui.column(this);
        int padH = Ui.dp(this, 14);
        body.setPadding(padH, 0, padH, 0);
        body.addView(buildMemoryCard(), matchWithTop(Ui.dp(this, 6)));
        body.addView(buildHeightsCard(), matchWithTop(Ui.dp(this, 12)));
        body.addView(buildActionRow(), matchWithTop(Ui.dp(this, 14)));
        root.addView(body, Ui.lpMatch());

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setScreen(scroll);
    }

    private LinearLayout buildMemoryCard() {
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        LinearLayout row = Ui.row(this);
        row.setLayoutParams(Ui.lpMatch());
        for (int i = 0; i < MEMORIES.length; i++) {
            final Command target = MEMORIES[i];
            Button b = SportUi.newButton(this);
            b.setText(MEMORY_LABELS[i]);
            b.setTextSize(13.5f);
            b.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setOnClickListener(v -> onMemoryClicked(target));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, Ui.dp(this, 48), 1f);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 4));
            row.addView(b, lp);
            memoryButtons[i] = b;
        }
        card.addView(row, Ui.lpMatch());
        return card;
    }

    private LinearLayout buildHeightsCard() {
        LinearLayout column = Ui.column(this);
        column.setLayoutParams(Ui.lpMatch());

        LinearLayout headingRow = Ui.row(this);
        TextView heading = Ui.text(this, "Alturas", 22f, SportUi.TEXT, true);
        headingRow.addView(heading, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dirtyBadgeView = Ui.text(this, "Não salvo", 11.5f, SportUi.YELLOW, true);
        dirtyBadgeView.setBackground(Ui.roundedStroke(this, 0xFF2A2204, 8f, SportUi.YELLOW, 1f));
        dirtyBadgeView.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
        dirtyBadgeView.setVisibility(View.INVISIBLE);
        headingRow.addView(dirtyBadgeView);
        column.addView(headingRow, Ui.lpMatch());

        TextView subtitle = Ui.text(this, "Selecione uma roda e ajuste de 0 a 100.",
                13.5f, SportUi.MUTED, false);
        LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleLp.topMargin = Ui.dp(this, 2);
        column.addView(subtitle, subtitleLp);

        memoryNoticeView = Ui.text(this,
                "Esta memória ainda não foi salva pelo ABC Car+. Os valores exibidos são locais (padrão 100) e não foram lidos do módulo; salvar agora vai sobrescrever a memória no módulo.",
                12.5f, SportUi.YELLOW, false);
        memoryNoticeView.setBackground(Ui.roundedStroke(this, 0xFF2A2204, 10f, SportUi.YELLOW, 1f));
        int noticePad = Ui.dp(this, 10);
        memoryNoticeView.setPadding(noticePad, noticePad, noticePad, noticePad);
        LinearLayout.LayoutParams noticeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noticeLp.topMargin = Ui.dp(this, 10);
        column.addView(memoryNoticeView, noticeLp);

        carStage = new MemoryCarStage(this);
        ImageView car = new ImageView(this);
        car.setImageResource(R.drawable.car_208_top);
        car.setScaleType(ImageView.ScaleType.FIT_XY);
        car.setContentDescription("Peugeot 208 prata visto de cima");
        carStage.addView(car);
        for (int i = 0; i < 4; i++) {
            carStage.addView(createCornerCard(i));
        }
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stageLp.topMargin = Ui.dp(this, 4);
        column.addView(carStage, stageLp);

        LinearLayout sliderPanel = SportUi.card(this);
        sliderPanel.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        LinearLayout sliderRow = Ui.row(this);

        Button minus = SportUi.newButton(this);
        minus.setText("−");
        SportUi.styleButton(minus, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
        minus.setTextColor(SportUi.TEXT);
        configureAdjustButton(minus, "Diminuir", -1);
        sliderRow.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));

        LinearLayout sliderColumn = Ui.column(this);
        sliderColumn.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        adjustHintView = Ui.text(this, "", 12.5f, SportUi.TEXT, true);
        adjustHintView.setGravity(Gravity.CENTER);
        sliderColumn.addView(adjustHintView, Ui.lpMatch());

        heightSeekBar = new SeekBar(this);
        heightSeekBar.setMax(MAX_HEIGHT);
        heightSeekBar.setProgress(clamp(values[selectedCorner], MIN_HEIGHT, MAX_HEIGHT));
        heightSeekBar.setProgressTintList(ColorStateList.valueOf(SportUi.YELLOW));
        heightSeekBar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF555557));
        heightSeekBar.setThumbTintList(ColorStateList.valueOf(SportUi.YELLOW));
        heightSeekBar.setSplitTrack(false);
        heightSeekBar.setMinimumHeight(Ui.dp(this, 48));
        heightSeekBar.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        heightSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser || updatingSlider) return;
                onSliderProgress(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        seekLp.topMargin = Ui.dp(this, 4);
        sliderColumn.addView(heightSeekBar, seekLp);

        LinearLayout.LayoutParams sliderColLp = (LinearLayout.LayoutParams) sliderColumn.getLayoutParams();
        sliderColLp.setMarginStart(Ui.dp(this, 8));
        sliderColLp.setMarginEnd(Ui.dp(this, 8));
        sliderRow.addView(sliderColumn);

        Button plus = SportUi.newButton(this);
        plus.setText("+");
        SportUi.styleButton(plus, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
        plus.setTextColor(SportUi.TEXT);
        configureAdjustButton(plus, "Aumentar", 1);
        sliderRow.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));

        sliderPanel.addView(sliderRow, Ui.lpMatch());
        LinearLayout.LayoutParams sliderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sliderLp.topMargin = Ui.dp(this, 10);
        column.addView(sliderPanel, sliderLp);
        return column;
    }

    private LinearLayout createCornerCard(final int index) {
        LinearLayout cell = Ui.column(this);
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Ui.dp(this, 6);
        cell.setPadding(p, p, p, p);
        cell.setOnClickListener(v -> onCornerClicked(index));

        TextView label = Ui.text(this, CORNER_LABELS[index], 11.5f, SportUi.MUTED, true);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(label, Ui.lpMatch());

        TextView value = Ui.text(this, String.valueOf(values[index]), 32f, SportUi.TEXT, true);
        value.setGravity(Gravity.CENTER);
        value.setIncludeFontPadding(false);
        LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueLp.topMargin = Ui.dp(this, 2);
        cell.addView(value, valueLp);

        cornerCards[index] = cell;
        cornerLabelViews[index] = label;
        cornerValueViews[index] = value;
        return cell;
    }

    private LinearLayout buildActionRow() {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(Ui.lpMatch());

        Button test = SportUi.newButton(this);
        test.setText("Testar");
        test.setTextSize(15f);
        test.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        SportUi.styleButton(test, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
        SportUi.setIcon(test, R.drawable.ic_play, SportUi.YELLOW);
        test.setTextColor(SportUi.TEXT);
        test.setContentDescription("Testar");
        test.setOnClickListener(v -> onTestClicked());
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 54), 1f);
        testLp.setMarginEnd(Ui.dp(this, 10));
        row.addView(test, testLp);

        Button save = SportUi.newButton(this);
        save.setText("Salvar");
        save.setTextSize(15f);
        save.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        SportUi.styleButton(save, SportUi.YELLOW_BRIGHT, SportUi.YELLOW_DEEP,
                SportUi.YELLOW_STROKE, SportUi.ON_YELLOW, 12f, true);
        SportUi.setIcon(save, R.drawable.ic_save, SportUi.ON_YELLOW);
        save.setTextColor(SportUi.ON_YELLOW);
        save.setContentDescription("Salvar");
        save.setOnClickListener(v -> onSaveClicked());
        row.addView(save, new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f));
        return row;
    }

    private static LinearLayout.LayoutParams matchWithTop(int topPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topPx;
        return lp;
    }

    // ------------------------------------------------------------------ UI refresh

    private void updateAllUi() {
        updateMemoryButtons();
        updateValuesUi();
    }

    private void updateMemoryButtons() {
        for (int i = 0; i < memoryButtons.length; i++) {
            Button b = memoryButtons[i];
            if (b == null) continue;
            boolean active = MEMORIES[i] == selectedMemory;
            if (active) {
                SportUi.styleButton(b, SportUi.YELLOW_BRIGHT, SportUi.YELLOW_DEEP,
                        SportUi.YELLOW_STROKE, SportUi.ON_YELLOW, 12f, true);
                b.setTextColor(SportUi.ON_YELLOW);
            } else {
                SportUi.styleButton(b, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                        SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
                b.setTextColor(SportUi.TEXT);
            }
            b.setSelected(active);
            b.setContentDescription(MEMORY_LABELS[i] + (active ? ", selecionada" : ""));
        }
    }

    private void updateValuesUi() {
        for (int i = 0; i < 4; i++) {
            if (cornerValueViews[i] != null) {
                cornerValueViews[i].setText(String.valueOf(values[i]));
            }
            updateCornerStyle(i);
        }
        if (adjustHintView != null) {
            adjustHintView.setText(CORNER_LABELS[selectedCorner]);
        }
        if (dirtyBadgeView != null) {
            dirtyBadgeView.setVisibility(editing ? View.VISIBLE : View.INVISIBLE);
        }
        if (memoryNoticeView != null) {
            memoryNoticeView.setVisibility(prefs.hasMemoryHeights(selectedMemory) ? View.GONE : View.VISIBLE);
        }
        if (heightSeekBar != null) {
            updatingSlider = true;
            int progress = clamp(values[selectedCorner], MIN_HEIGHT, MAX_HEIGHT);
            if (heightSeekBar.getProgress() != progress) {
                heightSeekBar.setProgress(progress);
            }
            updatingSlider = false;
            heightSeekBar.setContentDescription("Altura de " + CORNER_LABELS[selectedCorner]);
        }
        if (carStage != null) {
            carStage.setSelectedCorner(selectedCorner);
        }
    }

    private void updateCornerStyle(int index) {
        LinearLayout cell = cornerCards[index];
        if (cell == null) return;
        boolean selected = index == selectedCorner;
        if (selected) {
            cell.setBackground(SportUi.clickablePanel(this, 0xFF2B2400, 0xFF181300, 14f,
                    SportUi.YELLOW, 1.5f, false));
        } else {
            cell.setBackground(SportUi.clickablePanel(this, 0xFF242424, 0xFF151515, 14f,
                    SportUi.CARD_STROKE, 1f, false));
        }
        if (cornerLabelViews[index] != null) {
            cornerLabelViews[index].setTextColor(selected ? SportUi.TEXT : SportUi.MUTED);
        }
        if (cornerValueViews[index] != null) {
            cornerValueViews[index].setTextColor(selected ? SportUi.YELLOW : SportUi.TEXT);
        }
        cell.setContentDescription(CORNER_LABELS[index] + ": " + values[index]
                + (selected ? ", selecionado" : ""));
    }

    private void onSliderProgress(int progress) {
        int updated = clamp(progress, MIN_HEIGHT, MAX_HEIGHT);
        if (updated == values[selectedCorner]) return;
        values[selectedCorner] = updated;
        editing = true;
        updateValuesUi();
    }

    // ------------------------------------------------------------------ values & memory switching

    private void loadValues(Command memory) {
        int[] stored;
        try {
            stored = prefs.getMemoryHeights(memory);
        } catch (Exception e) {
            stored = null;
        }
        for (int i = 0; i < 4; i++) {
            int v = stored != null && i < stored.length ? stored[i] : 100;
            values[i] = clamp(v, MIN_HEIGHT, MAX_HEIGHT);
        }
    }

    private void onMemoryClicked(Command target) {
        if (target == null || target == selectedMemory) return;
        vibrate();
        if (editing) {
            Ui.confirm(this, "Descartar alterações?", "As alturas editadas não foram salvas.", "Descartar",
                    () -> switchMemory(target));
        } else {
            switchMemory(target);
        }
    }

    private void switchMemory(Command target) {
        selectedMemory = target;
        editing = false;
        selectedCorner = 0;
        loadValues(target);
        updateAllUi();
    }

    private void onCornerClicked(int index) {
        if (index < 0 || index > 3 || index == selectedCorner) return;
        selectedCorner = index;
        vibrate();
        updateValuesUi();
    }

    private void adjustValue(int delta) {
        int current = values[selectedCorner];
        int updated = clamp(current + delta, MIN_HEIGHT, MAX_HEIGHT);
        if (updated == current) return;
        values[selectedCorner] = updated;
        editing = true;
        updateValuesUi();
    }

    private void configureAdjustButton(Button button, String description, int delta) {
        button.setTextSize(28f);
        button.setPadding(0, 0, 0, 0);
        button.setContentDescription(description);
        final AdjustTouchListener touch = new AdjustTouchListener(delta);
        button.setOnTouchListener(touch);
        button.setOnClickListener(v -> {
            if (touch.consumeClick()) return;
            vibrate();
            adjustValue(delta);
        });
    }

    private void stopRepeat() {
        if (repeatRunnable != null) {
            repeatHandler.removeCallbacks(repeatRunnable);
            repeatRunnable = null;
        }
    }

    /**
     * Press-and-hold support for the −/+ buttons: a single tap is handled as a normal click
     * (via the button's OnClickListener), while holding starts repeating after 200 ms at
     * 100 ms intervals (mirroring the original app). Returning false keeps the native pressed
     * state feedback.
     */
    private final class AdjustTouchListener implements View.OnTouchListener {
        private final int delta;
        private boolean repeated;

        AdjustTouchListener(int delta) {
            this.delta = delta;
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                stopRepeat();
                repeated = false;
                repeatRunnable = new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        repeated = true;
                        adjustValue(delta);
                        repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS);
                    }
                };
                repeatHandler.postDelayed(repeatRunnable, REPEAT_DELAY_MS);
            } else if (action == MotionEvent.ACTION_UP) {
                // Returning false lets the Button dispatch performClick() on release;
                // consumeClick() suppresses that click if the hold already repeated.
                stopRepeat();
            } else if (action == MotionEvent.ACTION_CANCEL) {
                stopRepeat();
                repeated = false;
            }
            return false;
        }

        boolean consumeClick() {
            if (repeated) {
                repeated = false;
                return true;
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ BLE operations

    private void onTestClicked() {
        if (isFinishing() || isDestroyed()) return;
        if (!valuesInRange()) {
            toast("Os valores devem estar entre 0 e 100.");
            return;
        }
        sendOperation(OP_TEST);
    }

    private void onSaveClicked() {
        if (isFinishing() || isDestroyed()) return;
        if (!valuesInRange()) {
            toast("Os valores devem estar entre 0 e 100.");
            return;
        }
        if (!prefs.hasMemoryHeights(selectedMemory)) {
            Ui.confirm(this, "Sobrescrever memória?",
                    "Esta memória ainda não foi salva pelo ABC Car+. O módulo pode ter alturas diferentes gravadas pelo app oficial.\n\n"
                            + "Salvar vai sobrescrever a memória " + memoryNumber(selectedMemory)
                            + " no módulo com os valores atuais da tela.",
                    "Salvar mesmo assim", () -> {
                        if (!isFinishing() && !isDestroyed()) sendOperation(OP_SAVE);
                    });
            return;
        }
        sendOperation(OP_SAVE);
    }

    private void sendOperation(int operation) {
        if (pendingOperation != OP_NONE) {
            toast("Aguarde a conexão com o controle.");
            return;
        }
        if (ble.isReady()) {
            executeOperation(operation);
            return;
        }
        String address = prefs.getDeviceAddress();
        if (address == null || address.trim().isEmpty()) {
            toast("Sincronize o controle primeiro.");
            return;
        }
        pendingOperation = operation;
        toast("Conectando ao controle...");
        try {
            ble.connect(this, address);
        } catch (Exception e) {
            pendingOperation = OP_NONE;
            toast("Não foi possível conectar ao controle. Tente novamente.");
        }
    }

    private void executeOperation(int operation) {
        if (operation == OP_SAVE) {
            performSave();
        } else if (operation == OP_TEST) {
            performTest();
        }
    }

    private void performTest() {
        boolean ok;
        try {
            byte[] frame = Protocol.memoryFrame(prefs.getDeviceIdentifier(), Command.TEST_MEMORY,
                    values[2], values[3], values[0], values[1]);
            ok = ble.write(frame);
        } catch (Exception e) {
            ok = false;
        }
        Diag.i(this, "CMD", "TEST_MEMORY ok=" + ok);
        toast(ok ? "Alturas de teste enviadas." : "Falha ao enviar.");
    }

    private void performSave() {
        Command memory = selectedMemory;
        int leftFront = values[0];
        int rightFront = values[1];
        int leftBack = values[2];
        int rightBack = values[3];
        boolean ok;
        try {
            byte[] frame = Protocol.memoryFrame(prefs.getDeviceIdentifier(), memory,
                    leftBack, rightBack, leftFront, rightFront);
            ok = ble.write(frame);
        } catch (Exception e) {
            ok = false;
        }
        Diag.i(this, "CMD", memory.name() + " ok=" + ok);
        if (ok) {
            prefs.saveMemoryHeights(memory, leftFront, rightFront, leftBack, rightBack);
            editing = false;
            updateValuesUi();
            toast("Memória " + memoryNumber(memory) + " salva.");
        } else {
            toast("Falha ao enviar. A memória não foi salva.");
        }
    }

    private void handleBleState(ConnectionState state) {
        if (state == null || isFinishing() || isDestroyed()) return;
        // State notifications are posted to the main thread; ignore ones already superseded
        // by a newer state (e.g. a stale DISCONNECTED arriving while a pending connect runs).
        if (state != ble.getState()) return;
        switch (state) {
            case READY:
                if (pendingOperation != OP_NONE) {
                    int operation = pendingOperation;
                    pendingOperation = OP_NONE;
                    executeOperation(operation);
                }
                break;
            case ERROR:
            case DISCONNECTED:
                if (pendingOperation != OP_NONE) {
                    pendingOperation = OP_NONE;
                    toast("Não foi possível conectar ao controle. Tente novamente.");
                }
                break;
            case BLUETOOTH_OFF:
                if (pendingOperation != OP_NONE) {
                    pendingOperation = OP_NONE;
                    toast("Bluetooth desligado. Ligue o Bluetooth e tente novamente.");
                }
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ small helpers

    private boolean valuesInRange() {
        for (int value : values) {
            if (value < MIN_HEIGHT || value > MAX_HEIGHT) return false;
        }
        return true;
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    private static int memoryIndex(Command memory) {
        for (int i = 0; i < MEMORIES.length; i++) {
            if (MEMORIES[i] == memory) return i;
        }
        return 0;
    }

    private static int memoryNumber(Command memory) {
        return memoryIndex(memory) + 1;
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            runOnUiThread(action);
        }
    }
}
