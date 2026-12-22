package br.eriktails.abccar.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import br.eriktails.abccar.AbcCarApp;
import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.core.Diag;

/**
 * Tela de diagnóstico: mostra o status real do módulo e o log local da conexão
 * em tempo real, com pausa, filtros, detalhes expansíveis, cópia e compartilhamento.
 */
public class DiagnosticsActivity extends BaseActivity {
    private static final long REFRESH_MS = 1000L;
    private static final int MAX_RENDERED_EVENTS = 200;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BleManager ble;
    private boolean listenerRegistered;

    private LinearLayout moduleCard;
    private TextView tvModuleSub;
    private TextView tvModuleDetail;
    private TextView tvLive;
    private TextView status;
    private TextView tvFeedback;
    private Button pauseButton;
    private LinearLayout eventsContainer;
    private final Map<String, Button> filterButtons = new LinkedHashMap<>();
    private final Set<String> expandedKeys = new HashSet<>();

    private String selectedFilter = DiagnosticLog.FILTER_ALL;
    private String lastRawLog;
    private int lastLineCount;
    private boolean paused = false;

    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            refreshLog();
            if (!paused) handler.postDelayed(this, REFRESH_MS);
        }
    };

    private final BleManager.Listener bleListener = new BleManager.Listener() {
        @Override
        public void onStateChanged(ConnectionState state, String message) {
            runOnUi(DiagnosticsActivity.this::refreshModuleStatus);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ble = BleManager.getInstance(this);
        setScreen(buildRoot());
        updatePauseUi();
        refreshModuleStatus();
        refreshLog();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!listenerRegistered && ble != null) {
            ble.addListener(bleListener);
            listenerRegistered = true;
        }
        refreshModuleStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        updatePauseUi();
        handler.removeCallbacks(refreshRunnable);
        refreshModuleStatus();
        refreshLog();
        if (!paused) handler.postDelayed(refreshRunnable, REFRESH_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refreshRunnable);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (listenerRegistered && ble != null) {
            ble.removeListener(bleListener);
            listenerRegistered = false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(refreshRunnable);
    }

    // ---------------------------------------------------------------------------------------------
    // UI construction
    // ---------------------------------------------------------------------------------------------

    private View buildRoot() {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(SportUi.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = Ui.column(this);
        content.setBackgroundColor(SportUi.BG);
        content.setPadding(0, 0, 0, Ui.dp(this, 14));
        content.addView(buildBrandHeader());

        LinearLayout body = Ui.column(this);
        int padH = Ui.dp(this, 14);
        body.setPadding(padH, 0, padH, 0);
        body.addView(buildTitleRow());
        body.addView(buildModuleCard());
        body.addView(buildEventsHeading());
        body.addView(buildTools());
        body.addView(buildFilters());
        body.addView(buildEventsContainer());
        body.addView(buildActions());
        body.addView(buildFeedback());
        content.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll);
        root.addView(SportUi.bottomNav(this, "diagnostico"));
        return root;
    }

    private View buildBrandHeader() {
        LinearLayout header = Ui.row(this);
        header.setBackgroundColor(0xFF000000);
        header.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 4));

        Button back = SportUi.iconButton(this, R.drawable.ic_back, "Voltar", 48,
                SportUi.TEXT, v -> finish());
        header.addView(back);

        ImageView brand = new ImageView(this);
        brand.setImageResource(R.drawable.brand_abccar);
        brand.setScaleType(ImageView.ScaleType.FIT_START);
        brand.setBackgroundColor(0xFF000000);
        brand.setContentDescription("ABC Car+ Air Suspension");
        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 42), 1f);
        brandLp.setMarginStart(Ui.dp(this, 2));
        header.addView(brand, brandLp);

        Button settings = SportUi.iconButton(this, R.drawable.ic_gear, "Abrir configurações", 48,
                SportUi.TEXT, v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(settings);
        return header;
    }

    private View buildTitleRow() {
        LinearLayout row = Ui.row(this);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(this, 8);
        rowLp.bottomMargin = Ui.dp(this, 10);
        row.setLayoutParams(rowLp);

        TextView title = Ui.text(this, "Diagnóstico", 27f, SportUi.TEXT, true);
        row.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvLive = Ui.text(this, "● Ao vivo", 12.5f, SportUi.GREEN, true);
        tvLive.setGravity(Gravity.END);
        row.addView(tvLive);
        return row;
    }

    private View buildModuleCard() {
        moduleCard = SportUi.card(this);
        moduleCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        LinearLayout row = Ui.row(this);
        ImageView btIcon = new ImageView(this);
        btIcon.setImageResource(R.drawable.ic_bluetooth);
        btIcon.setColorFilter(SportUi.YELLOW);
        btIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btIcon.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        btIcon.setBackground(Ui.roundedStroke(this, 0xFF221A00, 10f, SportUi.YELLOW, 1.5f));
        btIcon.setContentDescription("Bluetooth");
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46));
        iconLp.setMarginEnd(Ui.dp(this, 10));
        row.addView(btIcon, iconLp);

        LinearLayout texts = Ui.column(this);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        texts.setLayoutParams(textsLp);
        texts.addView(Ui.text(this, "Módulo ABCCAR", 17f, SportUi.TEXT, true));

        tvModuleSub = Ui.text(this, "", 12.5f, SportUi.MUTED, true);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(this, 2);
        texts.addView(tvModuleSub, subLp);

        tvModuleDetail = Ui.text(this, "", 11.5f, SportUi.MUTED, false);
        tvModuleDetail.setVisibility(View.GONE);
        LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailLp.topMargin = Ui.dp(this, 2);
        texts.addView(tvModuleDetail, detailLp);
        row.addView(texts);

        ImageView wave = SportUi.icon(this, R.drawable.ic_pulse, 48, 24, SportUi.YELLOW);
        LinearLayout.LayoutParams waveLp = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 24));
        waveLp.setMarginStart(Ui.dp(this, 6));
        row.addView(wave, waveLp);

        moduleCard.addView(row);
        return moduleCard;
    }

    private View buildEventsHeading() {
        LinearLayout section = Ui.column(this);
        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionLp.topMargin = Ui.dp(this, 16);
        sectionLp.bottomMargin = Ui.dp(this, 10);
        section.setLayoutParams(sectionLp);

        section.addView(Ui.text(this, "Registro de eventos", 21f, SportUi.TEXT, true));
        status = Ui.text(this, "Atualização automática a cada 1 s", 12f, SportUi.MUTED, false);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = Ui.dp(this, 2);
        section.addView(status, statusLp);
        return section;
    }

    private View buildTools() {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(Ui.lpMatch());

        pauseButton = SportUi.newButton(this);
        pauseButton.setText("Pausar");
        pauseButton.setTextSize(14f);
        pauseButton.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        pauseButton.setOnClickListener(v -> togglePause());
        row.addView(pauseButton, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));

        Button refresh = SportUi.newButton(this);
        refresh.setText("Atualizar agora");
        refresh.setTextSize(14f);
        refresh.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        refresh.setContentDescription("Atualizar agora");
        SportUi.styleButton(refresh, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
        SportUi.setIcon(refresh, R.drawable.ic_refresh, SportUi.TEXT);
        refresh.setOnClickListener(v -> refreshLog());
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f);
        refreshLp.setMarginStart(Ui.dp(this, 8));
        row.addView(refresh, refreshLp);
        return row;
    }

    private View buildFilters() {
        LinearLayout row = Ui.row(this);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(this, 10);
        rowLp.bottomMargin = Ui.dp(this, 4);
        row.setLayoutParams(rowLp);

        String[] ids = {
                DiagnosticLog.FILTER_ALL,
                DiagnosticLog.FILTER_CONNECTION,
                DiagnosticLog.FILTER_COMMAND,
                DiagnosticLog.FILTER_ERROR
        };
        String[] labels = {"Todos", "Conexão", "Comandos", "Erros"};
        for (int i = 0; i < ids.length; i++) {
            final String filterId = ids[i];
            Button button = SportUi.newButton(this);
            button.setText(labels[i]);
            button.setTextSize(11.5f);
            button.setSingleLine(true);
            button.setEllipsize(TextUtils.TruncateAt.END);
            button.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
            button.setOnClickListener(v -> selectFilter(filterId));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
            lp.setMarginStart(i == 0 ? 0 : Ui.dp(this, 6));
            row.addView(button, lp);
            filterButtons.put(filterId, button);
        }
        updateFilterUi();
        return row;
    }

    private View buildEventsContainer() {
        eventsContainer = Ui.column(this);
        eventsContainer.setLayoutParams(Ui.lpMatch());
        return eventsContainer;
    }

    private View buildActions() {
        LinearLayout row = Ui.row(this);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(this, 14);
        row.setLayoutParams(rowLp);

        Button copy = SportUi.newButton(this);
        copy.setText("Copiar log");
        copy.setTextSize(12.5f);
        copy.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        SportUi.styleButton(copy, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
        SportUi.setIcon(copy, R.drawable.ic_copy, SportUi.TEXT);
        copy.setContentDescription("Copiar log");
        copy.setOnClickListener(v -> copyLog());
        row.addView(copy, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1f));

        Button share = SportUi.newButton(this);
        share.setText("Compartilhar");
        share.setTextSize(12.5f);
        share.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        SportUi.styleButton(share, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
        SportUi.setIcon(share, R.drawable.ic_share, SportUi.TEXT);
        share.setContentDescription("Compartilhar");
        share.setOnClickListener(v -> shareLog());
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 50), 1.12f);
        shareLp.setMarginStart(Ui.dp(this, 6));
        row.addView(share, shareLp);

        Button clear = SportUi.newButton(this);
        clear.setText("");
        clear.setPadding(0, 0, 0, 0);
        clear.setCompoundDrawablePadding(0);
        SportUi.styleButton(clear, SportUi.DANGER_BG_TOP, SportUi.DANGER_BG_BOTTOM,
                SportUi.DANGER_STROKE, SportUi.DANGER, 12f, true);
        SportUi.setIcon(clear, R.drawable.ic_trash, SportUi.DANGER);
        clear.setContentDescription("Limpar registro");
        clear.setOnClickListener(v -> confirmClearLogs());
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 50), 0.46f);
        clearLp.setMarginStart(Ui.dp(this, 6));
        row.addView(clear, clearLp);
        return row;
    }

    private View buildFeedback() {
        tvFeedback = Ui.text(this, "", 11.5f, SportUi.MUTED, false);
        tvFeedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 6);
        tvFeedback.setLayoutParams(lp);
        return tvFeedback;
    }

    // ---------------------------------------------------------------------------------------------
    // State & refresh
    // ---------------------------------------------------------------------------------------------

    private void refreshModuleStatus() {
        if (ble == null || tvModuleSub == null) return;
        ConnectionStatusText.Status statusInfo = ConnectionStatusText.from(
                ble.getState(), ble.hasRequiredPermissions(this), ble.isBluetoothEnabled());
        int tone = SportUi.toneColor(statusInfo.tone);
        tvModuleSub.setText(statusInfo.label);
        tvModuleSub.setTextColor(tone);

        String message = ble.getStateMessage();
        boolean showMessage = message != null && !message.trim().isEmpty()
                && ble.getState() != ConnectionState.READY
                && !"Desconectado.".equals(message.trim());
        if (showMessage) {
            tvModuleDetail.setText(message.trim());
            tvModuleDetail.setVisibility(View.VISIBLE);
        } else {
            tvModuleDetail.setVisibility(View.GONE);
        }
        if (moduleCard != null) {
            moduleCard.setContentDescription("Módulo ABCCAR: " + statusInfo.label);
        }
    }

    private void updatePauseUi() {
        if (pauseButton == null) return;
        pauseButton.setText(paused ? "Retomar" : "Pausar");
        SportUi.styleButton(pauseButton, SportUi.YELLOW_BRIGHT, SportUi.YELLOW_DEEP,
                SportUi.YELLOW_STROKE, SportUi.ON_YELLOW, 12f, true);
        SportUi.setIcon(pauseButton, paused ? R.drawable.ic_play : R.drawable.ic_pause,
                SportUi.ON_YELLOW);
        pauseButton.setTextColor(SportUi.ON_YELLOW);
        pauseButton.setContentDescription(paused
                ? "Retomar atualização automática" : "Pausar atualização automática");
        if (tvLive != null) {
            tvLive.setText(paused ? "● Pausado" : "● Ao vivo");
            tvLive.setTextColor(paused ? SportUi.MUTED : SportUi.GREEN);
        }
        if (status != null) {
            if (paused) {
                status.setText("Atualização pausada • toque em Retomar para acompanhar");
            } else if (!status.getText().toString().startsWith("Atualização automática")) {
                status.setText("Atualização automática a cada 1 s");
            }
        }
    }

    private void togglePause() {
        paused = !paused;
        updatePauseUi();
        handler.removeCallbacks(refreshRunnable);
        if (!paused) {
            refreshLog();
            handler.postDelayed(refreshRunnable, REFRESH_MS);
        }
    }

    private void refreshLog() {
        refreshModuleStatus();
        String raw = Diag.read(this);
        if (lastRawLog == null || !lastRawLog.equals(raw)) {
            lastRawLog = raw;
            List<DiagnosticLog.Event> parsed = parseRaw(raw);
            lastLineCount = parsed.isEmpty() ? 0 : countLines(raw);
            renderEvents(parsed);
        }
        if (!paused && status != null) {
            status.setText(lastLineCount > 0
                    ? "Atualização automática a cada 1 s • " + lastLineCount + " linha(s) locais"
                    : "Atualização automática a cada 1 s");
        }
    }

    private static List<DiagnosticLog.Event> parseRaw(String raw) {
        if (raw == null) return Collections.emptyList();
        String trimmed = raw.trim();
        if (trimmed.isEmpty()
                || trimmed.startsWith("(sem registros de diagnóstico")
                || trimmed.startsWith("(sem contexto")
                || trimmed.startsWith("(falha ao ler diagnóstico")) {
            return Collections.emptyList();
        }
        return DiagnosticLog.parse(raw);
    }

    private void selectFilter(String filterId) {
        if (filterId == null) return;
        selectedFilter = filterId;
        updateFilterUi();
        renderEvents(parseRaw(Diag.read(this)));
    }

    private void updateFilterUi() {
        for (Map.Entry<String, Button> entry : filterButtons.entrySet()) {
            Button button = entry.getValue();
            boolean selected = entry.getKey().equals(selectedFilter);
            if (selected) {
                SportUi.styleButton(button, 0xFF2E2604, 0xFF1D1803,
                        SportUi.YELLOW, SportUi.YELLOW, 10f, false);
                button.setTextColor(SportUi.YELLOW);
            } else {
                SportUi.styleButton(button, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                        SportUi.BTN_STROKE, SportUi.TEXT, 10f, false);
                button.setTextColor(SportUi.TEXT);
            }
            button.setSelected(selected);
            String label = button.getText().toString();
            button.setContentDescription(selected ? label + ", filtro ativo" : label);
        }
    }

    private void renderEvents(List<DiagnosticLog.Event> allEvents) {
        if (eventsContainer == null) return;
        eventsContainer.removeAllViews();
        List<DiagnosticLog.Event> filtered = DiagnosticLog.filter(allEvents, selectedFilter);
        if (filtered.isEmpty()) {
            String message = allEvents.isEmpty()
                    ? "Sem registros de diagnóstico local."
                    : "Nenhum registro neste filtro.";
            TextView empty = Ui.text(this, message, 12.5f, SportUi.MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(Ui.dp(this, 8), Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24));
            empty.setContentDescription(message);
            eventsContainer.addView(empty, Ui.lpMatch());
            return;
        }

        int start = Math.max(0, filtered.size() - MAX_RENDERED_EVENTS);
        if (start > 0) {
            TextView note = Ui.text(this,
                    "Mostrando os " + (filtered.size() - start) + " eventos mais recentes de "
                            + filtered.size() + ". Copie o log para ver os anteriores.",
                    11.5f, SportUi.MUTED, false);
            LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            noteLp.bottomMargin = Ui.dp(this, 4);
            eventsContainer.addView(note, noteLp);
        }

        for (int i = filtered.size() - 1; i >= start; i--) {
            eventsContainer.addView(buildEventView(filtered.get(i)));
            if (i > start) eventsContainer.addView(SportUi.divider(this));
        }
    }

    private View buildEventView(final DiagnosticLog.Event event) {
        LinearLayout item = Ui.column(this);
        item.setLayoutParams(Ui.lpMatch());

        final LinearLayout summary = Ui.row(this);
        summary.setMinimumHeight(Ui.dp(this, 52));
        summary.setPadding(Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 6));
        summary.setBackground(SportUi.selectableBackground(this, 10f, SportUi.YELLOW));
        summary.setClickable(true);
        summary.setFocusable(true);

        ImageView icon = SportUi.icon(this, eventIcon(event), 24, 24, eventIconColor(event));
        summary.addView(icon);

        TextView title = Ui.text(this,
                event.message == null || event.message.trim().isEmpty() ? "(sem mensagem)" : event.message,
                14f, SportUi.TEXT, true);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(Ui.dp(this, 8));
        titleLp.setMarginEnd(Ui.dp(this, 8));
        summary.addView(title, titleLp);

        TextView time = Ui.text(this, event.time == null ? "" : event.time, 11.5f,
                SportUi.MUTED, false);
        time.setTypeface(Typeface.MONOSPACE);
        time.setGravity(Gravity.END);
        summary.addView(time);

        final TextView detail = Ui.text(this, event.detail, 11.5f, SportUi.MUTED, false);
        detail.setTypeface(Typeface.MONOSPACE);
        detail.setTextIsSelectable(true);
        detail.setLineSpacing(0f, 1.12f);
        detail.setPadding(Ui.dp(this, 32), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 10));

        final boolean initiallyExpanded = expandedKeys.contains(event.key);
        detail.setVisibility(initiallyExpanded ? View.VISIBLE : View.GONE);
        updateEventDescription(summary, event, initiallyExpanded);
        summary.setOnClickListener(v -> {
            boolean expand = !expandedKeys.contains(event.key);
            if (expand) expandedKeys.add(event.key);
            else expandedKeys.remove(event.key);
            detail.setVisibility(expand ? View.VISIBLE : View.GONE);
            updateEventDescription(summary, event, expand);
        });

        item.addView(summary);
        item.addView(detail);
        return item;
    }

    private void updateEventDescription(View summary, DiagnosticLog.Event event, boolean expanded) {
        String title = event.message == null || event.message.trim().isEmpty()
                ? "(sem mensagem)" : event.message;
        String time = event.time == null || event.time.isEmpty() ? "" : ", " + event.time;
        summary.setContentDescription(title + time
                + (expanded ? ". Toque para recolher detalhes." : ". Toque para ver detalhes."));
    }

    private static int eventIcon(DiagnosticLog.Event event) {
        String msg = event.message == null ? "" : event.message.toLowerCase(Locale.ROOT);
        if (event.category == DiagnosticLog.Category.ERROR) return R.drawable.ic_link_off;
        if (event.category == DiagnosticLog.Category.COMMAND) {
            if (msg.contains("pulso")) return R.drawable.ic_pulse;
            if (msg.contains("full_down") || msg.contains("tudo baixo") || msg.contains("descer")) {
                return R.drawable.ic_double_down;
            }
            if (msg.contains("memory") || msg.contains("memória") || msg.contains("memoria")
                    || msg.contains("posição") || msg.contains("posicao")) {
                return R.drawable.ic_bookmark;
            }
            if (msg.contains("_up") || msg.contains("subir")) return R.drawable.ic_arrow_up;
            if (msg.contains("_down") || msg.contains("descer")) return R.drawable.ic_arrow_down;
            return R.drawable.ic_pulse;
        }
        if (event.category == DiagnosticLog.Category.CONNECTION) {
            if (msg.contains("reconect") || msg.contains("connectnow") || msg.contains("connect()")) {
                return R.drawable.ic_refresh;
            }
            return R.drawable.ic_bluetooth;
        }
        return R.drawable.ic_file_log;
    }

    private static int eventIconColor(DiagnosticLog.Event event) {
        if (event.category == DiagnosticLog.Category.ERROR) return SportUi.DANGER;
        if (event.category == DiagnosticLog.Category.COMMAND) return SportUi.YELLOW;
        if (event.category == DiagnosticLog.Category.CONNECTION) {
            String msg = event.message == null ? "" : event.message.toLowerCase(Locale.ROOT);
            if (msg.contains("reconect") || msg.contains("connectnow") || msg.contains("connect()")) {
                return SportUi.MUTED;
            }
            if (msg.contains("conectad") || msg.contains("ready")) return SportUi.GREEN;
            if (msg.contains("desconect") || msg.contains("disconnected")) return SportUi.MUTED;
            return SportUi.YELLOW;
        }
        return SportUi.MUTED;
    }

    // ---------------------------------------------------------------------------------------------
    // Log text / actions
    // ---------------------------------------------------------------------------------------------

    private String buildHeader() {
        String version = appVersionName();
        BleManager manager = ble != null ? ble : AbcCarApp.get(this).ble();
        String addr = prefs != null ? prefs.getDeviceAddress() : null;
        String state = String.valueOf(manager.getState());
        String stateMsg = manager.getStateMessage();
        if (stateMsg != null && !stateMsg.isEmpty()) state = state + " (" + stateMsg + ")";
        return "Aparelho: " + Build.MANUFACTURER + " " + Build.MODEL
                + " • Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")\n"
                + "App: ABC Car+ " + version + "\n"
                + "Bluetooth: " + (manager.isBluetoothEnabled() ? "ligado" : "desligado")
                + " • permissões BLE: " + (manager.hasRequiredPermissions(this) ? "ok" : "faltando") + "\n"
                + "Estado BLE: " + state + "\n"
                + "Endereço salvo: " + (addr == null || addr.isEmpty() ? "(nenhum)" : addr) + "\n"
                + "Tipo de controle: " + (prefs != null ? prefs.getControlType() : "?") + "\n"
                + "----------------------------------------\n";
    }

    private String currentFullText() {
        String log = Diag.read(this);
        if (log == null || log.trim().isEmpty()) {
            log = "(sem registros de diagnóstico)";
        }
        return DiagnosticLog.redact(buildHeader() + log);
    }

    private int countLines(String s) {
        if (s == null || s.isEmpty()) return 0;
        int lines = 1;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\n') lines++;
        }
        return lines;
    }

    private void copyLog() {
        String text = currentFullText();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Diagnóstico ABC Car+", text));
            toast("Log copiado para a área de transferência.");
        } else {
            toast("Não foi possível copiar o log.");
        }
    }

    private void shareLog() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico ABC Car+");
        send.putExtra(Intent.EXTRA_TEXT, currentFullText());
        startActivity(Intent.createChooser(send, "Compartilhar diagnóstico"));
    }

    private void confirmClearLogs() {
        Ui.confirm(this, "Limpar diagnóstico?", "O histórico de logs local será apagado.", "Limpar", () -> {
            Diag.clear(this);
            Diag.i(this, "DIAG", "registro limpo pelo usuário");
            expandedKeys.clear();
            lastRawLog = null;
            refreshLog();
            if (tvFeedback != null) {
                tvFeedback.setText("Registro apagado.");
            }
            toast("Registro apagado.");
        });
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
