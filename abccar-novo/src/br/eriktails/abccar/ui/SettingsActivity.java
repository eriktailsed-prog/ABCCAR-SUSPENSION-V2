package br.eriktails.abccar.ui;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Prefs;
import br.eriktails.abccar.core.Protocol;
import br.eriktails.abccar.core.Status;
import br.eriktails.abccar.relay.RelayService;

import java.util.Locale;
import java.util.UUID;

/**
 * Settings screen: connection summary, lighting controls, layout toggles and
 * local behavior preferences. Navigation changes are reported back to
 * {@link MainActivity} via {@code RESULT_OK}.
 */
public class SettingsActivity extends BaseActivity {

    private static final int[] BACKLIGHT_SECONDS = {10, 30, 60, 120, 300};
    private static final String[] BACKLIGHT_LABELS = {
            "10 segundos",
            "30 segundos",
            "1 minuto (60 segundos)",
            "2 minutos (120 segundos)",
            "5 minutos (300 segundos)"
    };

    private static final String[] CONTROL_TYPE_LABELS = {
            "1 - Iluminação",
            "2 - Iluminação + sensor",
            "3 - Sensor",
            "4 - Controle antigo"
    };
    private static final String[] CONTROL_TYPE_DESCRIPTIONS = {
            "Módulo com iluminação, sem sensor de posição.",
            "Módulo com iluminação e sensor de posição (mais comum).",
            "Módulo apenas com sensor de posição.",
            "Módulo legado (controle antigo). Ao soltar um direcional, o reset de válvulas é enviado várias vezes."
    };

    private static final long COMM_TEST_TIMEOUT_MS = 2500L;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private BleManager ble;
    private boolean listenerRegistered;

    private TextView tvConnTitle;
    private TextView tvConnAddress;
    private TextView tvConnMessage;
    private TextView tvConnState;
    private Button btnDisconnect;
    private TextView tvBacklightValue;
    private TextView tvIdentifierValue;
    private TextView tvControlTypeValue;
    private LinearLayout rowLight;
    private LinearLayout rowBacklight;
    private TextView tvBackupFeedback;
    private Switch swFullLayout;
    private Switch swVibrate;
    private Switch swKeepScreen;
    private boolean commTestPending;
    private Runnable commTestTimeoutRunnable;

    private boolean infoCollecting;
    private final StringBuilder infoReport = new StringBuilder();
    private int infoNotificationCount;
    private int infoReadCount;
    private int infoReadFailures;
    private boolean infoFeatureStopSeen;
    private boolean infoReadStarted;
    private boolean infoReadFinished;
    private int infoReadStartAttempts;
    private Runnable infoStartReadRunnable;
    private Runnable infoTimeoutRunnable;

    private final BleManager.Listener bleListener = new BleManager.Listener() {
        @Override
        public void onStateChanged(ConnectionState state, String message) {
            runOnUi(SettingsActivity.this::refreshConnectionUi);
        }

        @Override
        public void onNotification(byte[] value) {
            runOnUi(() -> {
                if (infoCollecting) {
                    handleInfoNotification(value);
                }
                handleCommTestNotification(value);
            });
        }

        @Override
        public void onCharacteristicRead(UUID serviceUuid, UUID characteristicUuid, byte[] value, int status) {
            runOnUi(() -> {
                if (infoCollecting) {
                    handleInfoRead(serviceUuid, characteristicUuid, value, status);
                }
            });
        }

        @Override
        public void onReadFinished() {
            runOnUi(() -> {
                if (infoCollecting) {
                    handleInfoReadFinished();
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ble = BleManager.getInstance(this);
        setScreen(buildRoot());
        refreshBacklightValue();
        refreshIdentifierValue();
        refreshControlTypeValue();
        refreshConnectionUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!listenerRegistered) {
            ble.addListener(bleListener);
            listenerRegistered = true;
        }
        refreshConnectionUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshConnectionUi();
        refreshBacklightValue();
        refreshIdentifierValue();
        refreshControlTypeValue();
    }

    @Override
    protected void onStop() {
        super.onStop();
        cancelCommTest();
        cancelModuleInfo();
        if (listenerRegistered) {
            ble.removeListener(bleListener);
            listenerRegistered = false;
        }
    }

    @Override
    protected void onDestroy() {
        cancelCommTest();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void finish() {
        setResult(RESULT_OK);
        super.finish();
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
        scroll.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = Ui.column(this);
        content.setBackgroundColor(SportUi.BG);
        content.setPadding(0, 0, 0, Ui.dp(this, 24));
        content.addView(buildHeader());

        LinearLayout body = Ui.column(this);
        int padH = Ui.dp(this, 14);
        body.setPadding(padH, 0, padH, 0);
        addSection(body, "Conexão", buildConnectionCard());
        addSection(body, "Iluminação", buildLightCard());
        addSection(body, "Controle", buildControlCard());
        addSection(body, "Diagnóstico", buildDiagnosticsCard());
        addSection(body, "Backup e registros", buildBackupActions());
        addAboutSection(body);

        content.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll);
        return root;
    }

    private View buildHeader() {
        LinearLayout header = Ui.row(this);
        header.setBackgroundColor(SportUi.BG);
        header.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 6));

        Button back = SportUi.iconButton(this, R.drawable.ic_back, "Voltar", 48,
                SportUi.TEXT, v -> finish());
        header.addView(back);

        TextView title = Ui.text(this, "Configurações", 20.5f, SportUi.TEXT, true);
        title.setMaxLines(1);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(Ui.dp(this, 2));
        header.addView(title, titleLp);

        ImageView brand = new ImageView(this);
        brand.setImageResource(R.drawable.brand_abccar);
        brand.setScaleType(ImageView.ScaleType.FIT_END);
        brand.setBackgroundColor(0xFF000000);
        brand.setContentDescription("ABC Car+ Air Suspension");
        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 90), Ui.dp(this, 36));
        brandLp.setMarginStart(Ui.dp(this, 4));
        header.addView(brand, brandLp);
        return header;
    }

    private LinearLayout buildDiagnosticsCard() {
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 2));

        tvIdentifierValue = Ui.text(this, "", 11.5f, SportUi.MUTED, false);
        card.addView(navRow(R.drawable.ic_info, "Identificador do controle", tvIdentifierValue, null,
                "Identificador do controle", v -> showIdentifierDialog()));
        card.addView(SportUi.divider(this));

        card.addView(navRow(R.drawable.ic_pulse, "Testar comunicação", null,
                "Sem movimentar a suspensão",
                "Testar comunicação com o módulo sem mover o veículo", v -> testCommunication()));
        card.addView(SportUi.divider(this));

        card.addView(navRow(R.drawable.ic_chip, "Ler informações do módulo", null,
                "Sem movimentar a suspensão",
                "Ler informações e recursos do módulo sem mover o veículo", v -> startModuleInfo()));
        return card;
    }

    private LinearLayout buildBackupActions() {
        LinearLayout group = Ui.column(this);
        group.setLayoutParams(Ui.lpMatch());

        LinearLayout row1 = Ui.row(this);
        row1.setLayoutParams(Ui.lpMatch());
        Button export = quickButton(R.drawable.ic_export, "Exportar backup",
                "Exportar configurações e conexão", false, v -> showExportDialog());
        Button importButton = quickButton(R.drawable.ic_import, "Importar backup",
                "Importar configurações e conexão", false, v -> showImportDialog());
        row1.addView(export, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        LinearLayout.LayoutParams importLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 52), 1f);
        importLp.setMarginStart(Ui.dp(this, 8));
        row1.addView(importButton, importLp);
        group.addView(row1);

        LinearLayout row2 = Ui.row(this);
        row2.setLayoutParams(Ui.lpMatch());
        LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row2Lp.topMargin = Ui.dp(this, 8);

        Button openLogs = quickButton(R.drawable.ic_file_log, "Abrir logs",
                "Abrir tela de diagnóstico", false,
                v -> startActivity(new Intent(this, DiagnosticsActivity.class)));
        row2.addView(openLogs, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1f));

        Button share = quickButton(R.drawable.ic_share, "Compartilhar",
                "Compartilhar registro de diagnóstico", false, v -> shareDiagnostics());
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 50), 1.12f);
        shareLp.setMarginStart(Ui.dp(this, 6));
        row2.addView(share, shareLp);

        Button clear = quickButton(R.drawable.ic_trash, "", "Limpar registro",
                true, v -> confirmClearLogs());
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 50), 0.46f);
        clearLp.setMarginStart(Ui.dp(this, 6));
        row2.addView(clear, clearLp);
        group.addView(row2, row2Lp);

        tvBackupFeedback = Ui.text(this, "", 11.5f, SportUi.MUTED, false);
        tvBackupFeedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.topMargin = Ui.dp(this, 6);
        group.addView(tvBackupFeedback, fbLp);
        return group;
    }

    private Button quickButton(int iconRes, String label, String contentDescription,
                               boolean danger, View.OnClickListener click) {
        Button button = SportUi.newButton(this);
        button.setText(label);
        button.setTextSize(12.5f);
        button.setSingleLine(true);
        button.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        if (danger) {
            SportUi.styleButton(button, SportUi.DANGER_BG_TOP, SportUi.DANGER_BG_BOTTOM,
                    SportUi.DANGER_STROKE, SportUi.DANGER, 12f, true);
            SportUi.setIcon(button, iconRes, SportUi.DANGER);
            button.setPadding(0, 0, 0, 0);
            button.setCompoundDrawablePadding(0);
        } else {
            SportUi.styleButton(button, SportUi.BTN_TOP, SportUi.BTN_BOTTOM,
                    SportUi.BTN_STROKE, SportUi.TEXT, 12f, false);
            SportUi.setIcon(button, iconRes, SportUi.YELLOW);
        }
        button.setContentDescription(contentDescription);
        button.setOnClickListener(click);
        return button;
    }

    private void confirmClearLogs() {
        Ui.confirm(this, "Limpar diagnóstico?", "O histórico de logs local será apagado.", "Limpar", () -> {
            Diag.clear(this);
            if (tvBackupFeedback != null) {
                tvBackupFeedback.setText("Registro de diagnóstico apagado.");
            }
            toast("Registro de diagnóstico apagado.");
        });
    }

    private void addAboutSection(LinearLayout body) {
        final String version = appVersionName();
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 2));
        card.addView(navRow(R.drawable.ic_info, "Sobre", null, null, "Sobre o aplicativo",
                v -> Ui.infoDialog(this, "Sobre o ABC Car+",
                        "ABC Car+ " + version + "\n\nAplicativo alternativo e não oficial para controlar o módulo ABC Car por Bluetooth LE.\n\n"
                                + "Usa os mesmos comandos do aplicativo original, não coleta dados e não acessa a internet.\n\n"
                                + "Nenhum dado sai do aparelho. Use com o veículo parado e por sua conta e risco.")));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = Ui.dp(this, 4);
        body.addView(card, cardLp);

        TextView footer = Ui.text(this,
                "ABC Car+ " + version + " - app alternativo, não oficial. Sem coleta de dados.",
                11f, SportUi.MUTED, false);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerLp.topMargin = Ui.dp(this, 12);
        body.addView(footer, footerLp);
    }

    private void startModuleInfo() {
        if (infoCollecting) return;
        if (!ble.isReady()) {
            Ui.infoDialog(this, "Sem conexão",
                    "Conecte-se ao módulo ABC Car para ler as informações. Nenhum comando de movimento será enviado.");
            return;
        }
        cancelCommTest();
        infoCollecting = true;
        infoReport.setLength(0);
        infoNotificationCount = 0;
        infoReadCount = 0;
        infoReadFailures = 0;
        infoFeatureStopSeen = false;
        infoReadStarted = false;
        infoReadFinished = false;
        infoReadStartAttempts = 0;
        infoReport.append("INFORMAÇÕES DO MÓDULO ABC CAR (consulta sem movimento)\n");
        infoReport.append("Endereço salvo: ")
                .append(prefs.getDeviceAddress() == null ? "(nenhum)" : prefs.getDeviceAddress()).append('\n');
        infoReport.append("Tipo de controle configurado: ").append(prefs.getControlType()).append('\n');
        infoReport.append("Estado BLE: ").append(ble.getState()).append('\n');
        infoReport.append("\n--- TABELA GATT ---\n");
        infoReport.append(ble.describeGattServices());
        infoReport.append("\n--- CONSULTA DE RECURSOS (GET_FEATURES) ---\n");
        boolean ok;
        try {
            ok = ble.write(Protocol.featureQueryFrame(prefs.getDeviceIdentifier()));
        } catch (RuntimeException e) {
            ok = false;
        }
        if (!ok) {
            infoReport.append("Não foi possível enviar a consulta de recursos.\n");
            finishModuleInfoNow();
            return;
        }
        Diag.i(this, "SETTINGS", "coleta de informações do módulo iniciada (sem movimento)");
        infoStartReadRunnable = new Runnable() {
            @Override
            public void run() {
                infoStartReadRunnable = null;
                if (!infoCollecting || infoReadStarted) return;
                if (ble.readReadableCharacteristics()) {
                    infoReadStarted = true;
                    return;
                }
                infoReadStartAttempts++;
                if (infoReadStartAttempts < 8) {
                    infoStartReadRunnable = this;
                    handler.postDelayed(this, 300);
                } else {
                    infoReport.append("Não foi possível iniciar a leitura das características (GATT ocupado).\n");
                    infoReadFinished = true;
                    infoReadStarted = true;
                    tryFinishModuleInfo();
                }
            }
        };
        handler.postDelayed(infoStartReadRunnable, 500);
        infoTimeoutRunnable = new Runnable() {
            @Override
            public void run() {
                infoTimeoutRunnable = null;
                if (!infoCollecting) return;
                infoReport.append("\n(Coleta encerrada por tempo limite.)\n");
                tryFinishModuleInfo(true);
            }
        };
        handler.postDelayed(infoTimeoutRunnable, 4000);
    }

    private void cancelModuleInfo() {
        infoCollecting = false;
        if (infoStartReadRunnable != null) {
            handler.removeCallbacks(infoStartReadRunnable);
            infoStartReadRunnable = null;
        }
        if (infoTimeoutRunnable != null) {
            handler.removeCallbacks(infoTimeoutRunnable);
            infoTimeoutRunnable = null;
        }
    }

    private void handleInfoNotification(byte[] value) {
        if (value == null) return;
        infoNotificationCount++;
        infoReport.append("Notificação ").append(infoNotificationCount).append(": ")
                .append(bytesToHex(value)).append(" | ").append(bytesToAscii(value)).append('\n');
        StringBuilder flags = new StringBuilder();
        for (byte b : value) {
            int u = b & 0xFF;
            if (u == 0x40) appendFlag(flags, "COLOR_INSTALLED (iluminação instalada)");
            else if (u == 0x41) appendFlag(flags, "SENSOR_INSTALLED (sensor instalado)");
            else if (u == 0x3E) appendFlag(flags, "GET_FEATURES_STOP (fim da lista de recursos)");
        }
        if (flags.length() > 0) {
            infoReport.append("  Flags/recursos: ").append(flags).append('\n');
        }
        Status st = Protocol.parseStatus(value);
        if (st != null) {
            infoReport.append("  Status interpretado:")
                    .append(" backlight=").append(st.backlightColor)
                    .append(", especial=").append(st.specialColor)
                    .append(", backlightSeg=").append(st.backlightSeconds)
                    .append(", auto=").append(st.autoEnabled)
                    .append(", memória=").append(st.selected)
                    .append(", fullDown=").append(st.fullDown)
                    .append('\n');
        }
        if (value.length > 0 && (value[0] & 0xFF) == 0x3E) {
            infoFeatureStopSeen = true;
            tryFinishModuleInfo();
        }
    }

    private static void appendFlag(StringBuilder flags, String text) {
        if (flags.indexOf(text) >= 0) return;
        if (flags.length() > 0) flags.append(", ");
        flags.append(text);
    }

    private void handleInfoRead(UUID serviceUuid, UUID characteristicUuid, byte[] value, int status) {
        infoReadCount++;
        if (status != 0) infoReadFailures++;
        infoReport.append("Leitura ").append(gattCharacteristicName(characteristicUuid))
                .append(" [").append(shortUuid(serviceUuid)).append(" / ")
                .append(shortUuid(characteristicUuid)).append("] status=").append(status);
        if (status == 0 && value != null) {
            infoReport.append(" (").append(value.length).append(" bytes): ")
                    .append(bytesToHex(value));
            String ascii = bytesToAscii(value);
            if (!ascii.isEmpty()) infoReport.append(" | ").append(ascii);
        } else if (status == -2) {
            infoReport.append(" (timeout)");
        }
        infoReport.append('\n');
    }

    private void handleInfoReadFinished() {
        infoReadFinished = true;
        infoReadStarted = true;
        if (infoStartReadRunnable != null) {
            handler.removeCallbacks(infoStartReadRunnable);
            infoStartReadRunnable = null;
        }
        infoReport.append("Leitura de características concluída: ")
                .append(infoReadCount).append(" característica(s), ")
                .append(infoReadFailures).append(" falha(s).\n");
        tryFinishModuleInfo();
    }

    private void tryFinishModuleInfo() {
        tryFinishModuleInfo(false);
    }

    private void tryFinishModuleInfo(boolean force) {
        if (!infoCollecting) return;
        if (!force && !(infoReadFinished && infoFeatureStopSeen)) return;
        finishModuleInfoNow();
    }

    private void finishModuleInfoNow() {
        infoCollecting = false;
        if (infoStartReadRunnable != null) {
            handler.removeCallbacks(infoStartReadRunnable);
            infoStartReadRunnable = null;
        }
        if (infoTimeoutRunnable != null) {
            handler.removeCallbacks(infoTimeoutRunnable);
            infoTimeoutRunnable = null;
        }
        if (!infoReadFinished) {
            infoReport.append("\nObservação: a leitura de características não foi concluída antes do encerramento.\n");
        }
        infoReport.append("\n--- OBSERVAÇÕES ---\n")
                .append("• Foram lidas apenas características GATT com permissão de leitura; nenhum comando de movimento foi enviado.\n")
                .append("• O protocolo do app oficial não expõe leitura de altura/posição atual do sensor; a consulta de recursos informa apenas se há sensor/iluminação instalados.\n")
                .append("• Valores hexadecimais desconhecidos podem ser dados internos do módulo; não há documentação do fabricante no APK.\n");
        final String report = infoReport.toString();
        Diag.i(this, "SETTINGS", "coleta de informações concluída: notificações=" + infoNotificationCount
                + " leituras=" + infoReadCount + " falhas=" + infoReadFailures);
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Informações do módulo")
                .setMessage(report)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Copiar", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Informações do módulo ABC Car", report));
                        toast("Informações copiadas.");
                    } else {
                        toast("Não foi possível copiar.");
                    }
                })
                .setNegativeButton("Compartilhar", (d, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, "Informações do módulo ABC Car");
                    send.putExtra(Intent.EXTRA_TEXT, report);
                    startActivity(Intent.createChooser(send, "Compartilhar informações"));
                })
                .show();
    }

    private static String bytesToHex(byte[] data) {
        if (data == null) return "(null)";
        int max = Math.min(data.length, 256);
        StringBuilder sb = new StringBuilder(max * 3);
        for (int i = 0; i < max; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format(Locale.US, "%02X", data[i] & 0xFF));
        }
        if (data.length > max) sb.append(" …(truncado)");
        return sb.toString();
    }

    private static String bytesToAscii(byte[] data) {
        if (data == null) return "";
        int max = Math.min(data.length, 128);
        StringBuilder sb = new StringBuilder(max);
        for (int i = 0; i < max; i++) {
            int c = data[i] & 0xFF;
            if (c >= 32 && c <= 126) sb.append((char) c);
            else if (c != 0) sb.append('.');
        }
        return sb.toString().trim();
    }

    private static String shortUuid(UUID uuid) {
        if (uuid == null) return "-";
        String s = uuid.toString().toLowerCase(Locale.US);
        String base = "-0000-1000-8000-00805f9b34fb";
        if (s.endsWith(base)) {
            String prefix = s.substring(0, s.length() - base.length());
            if (prefix.length() == 8) return prefix;
        }
        return s;
    }

    private static String gattCharacteristicName(UUID uuid) {
        String shortId = shortUuid(uuid);
        switch (shortId) {
            case "2a00": return "Nome do dispositivo";
            case "2a01": return "Appearance";
            case "2a04": return "Parâmetros de conexão preferidos";
            case "2a23": return "System ID";
            case "2a24": return "Modelo";
            case "2a25": return "Número de série";
            case "2a26": return "Revisão de firmware";
            case "2a27": return "Revisão de hardware";
            case "2a28": return "Revisão de software";
            case "2a29": return "Fabricante";
            case "2a2a": return "Certificação regulatória";
            case "2a50": return "PnP ID";
            case "ffe1": return "Característica principal (FFE1)";
            case "2b12": return "Característica do serviço 1912 (2B12)";
            case "ffab": return "Característica do serviço FFAA (FFAB)";
            default: return "UUID " + shortId;
        }
    }

    private void showExportDialog() {
        final String data;
        try {
            data = prefs.exportBackup();
        } catch (RuntimeException e) {
            toast("Não foi possível gerar o backup.");
            return;
        }
        Diag.i(this, "SETTINGS", "backup exportado");
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Backup das configurações")
                .setMessage(data + "\n\nGuarde este texto em local privado: ele contém o identificador de pareamento do módulo.")
                .setPositiveButton("Copiar", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Backup ABC Car+", data));
                        toast("Backup copiado. Guarde em local privado.");
                    } else {
                        toast("Não foi possível copiar.");
                    }
                })
                .setNeutralButton("Compartilhar", (d, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, "Backup ABC Car+");
                    send.putExtra(Intent.EXTRA_TEXT, data);
                    startActivity(Intent.createChooser(send, "Compartilhar backup"));
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void showImportDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(5);
        input.setMaxLines(12);
        input.setHint("Cole aqui o texto do backup (ABCCARPLUS-BACKUP-1...)");
        int pad = Ui.dp(this, 20);
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setPadding(pad, Ui.dp(this, 8), pad, 0);
        wrapper.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Importar backup")
                .setMessage("Cole o backup gerado pelo ABC Car+. Isso substituirá endereço, identificador, tipo de controle, memórias e preferências pelos valores do backup.")
                .setView(wrapper)
                .setPositiveButton("Importar", (d, w) -> applyImport(input.getText().toString()))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void applyImport(String text) {
        String oldAddress = prefs.getDeviceAddress();
        String oldId = prefs.getDeviceIdentifierBase64();
        Prefs.ImportResult result;
        try {
            result = prefs.importBackup(text);
        } catch (RuntimeException e) {
            result = null;
        }
        if (result == null || !result.ok) {
            Diag.w(this, "SETTINGS", "importação de backup rejeitada");
            Ui.infoDialog(this, "Backup inválido",
                    result != null && result.message != null ? result.message : "Não foi possível ler o backup.");
            return;
        }
        refreshIdentifierValue();
        refreshControlTypeValue();
        refreshBacklightValue();
        String newAddress = prefs.getDeviceAddress();
        String newId = prefs.getDeviceIdentifierBase64();
        boolean connectionChanged = !java.util.Objects.equals(oldAddress, newAddress)
                || !java.util.Objects.equals(oldId, newId);
        if (connectionChanged) {
            RelayService.stopAndDisconnect(this);
        }
        refreshConnectionUi();
        Diag.i(this, "SETTINGS", "backup importado");
        toast(connectionChanged
                ? "Configurações importadas. Reconecte ao módulo."
                : "Configurações importadas.");
    }

    private void refreshIdentifierValue() {
        if (tvIdentifierValue == null) return;
        try {
            tvIdentifierValue.setText(prefs.getDeviceIdentifierBase64());
        } catch (RuntimeException e) {
            tvIdentifierValue.setText("--");
        }
    }

    private void refreshControlTypeValue() {
        if (tvControlTypeValue == null) return;
        int type = prefs.getControlType();
        if (type >= 1 && type <= 4) {
            tvControlTypeValue.setText(CONTROL_TYPE_LABELS[type - 1]);
        } else {
            tvControlTypeValue.setText("Não definido");
        }
        refreshLightAvailability();
    }

    private void showControlTypeDialog() {
        int current = prefs.getControlType();
        int checked = (current >= 1 && current <= 4) ? current - 1 : 1;
        final int[] choice = {checked};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Tipo de controle")
                .setMessage("Escolha o tipo de módulo. Em modo direto o app usa o tipo 2 por padrão; ajuste se o seu módulo for outro.")
                .setSingleChoiceItems(CONTROL_TYPE_LABELS, checked, (dialog, which) -> choice[0] = which)
                .setPositiveButton("Salvar", (dialog, which) -> {
                    int type = choice[0] + 1;
                    int before = prefs.getControlType();
                    prefs.setControlType(type);
                    refreshControlTypeValue();
                    if (type != before) {
                        Diag.i(this, "SETTINGS", "tipo de controle alterado para " + type);
                    }
                    toast(CONTROL_TYPE_LABELS[type - 1] + ": " + CONTROL_TYPE_DESCRIPTIONS[type - 1]);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void testCommunication() {
        if (commTestPending) return;
        if (!ble.isReady()) {
            Ui.infoDialog(this, "Sem conexão",
                    "Conecte-se ao módulo ABC Car para testar a comunicação.");
            return;
        }
        cancelCommTest();
        commTestPending = true;
        boolean ok;
        try {
            ok = ble.write(Protocol.featureQueryFrame(prefs.getDeviceIdentifier()));
        } catch (RuntimeException e) {
            ok = false;
        }
        if (!ok) {
            commTestPending = false;
            toast("Falha ao enviar teste.");
            return;
        }
        Diag.i(this, "SETTINGS", "teste de comunicação enviado (consulta de recursos)");
        commTestTimeoutRunnable = new Runnable() {
            @Override
            public void run() {
                if (!commTestPending) return;
                commTestPending = false;
                commTestTimeoutRunnable = null;
                Diag.w(SettingsActivity.this, "SETTINGS", "teste de comunicação sem resposta");
                if (!isFinishing() && !isDestroyed()) {
                    Ui.infoDialog(SettingsActivity.this, "Sem resposta",
                            "Nenhuma resposta do módulo em 2,5 s.\n\n"
                                    + "Isso pode indicar que o identificador atual ainda não é o mesmo usado pelo app oficial. "
                                    + "Confira o identificador em Configurações → Diagnóstico ou teste com o carro parado.");
                }
            }
        };
        handler.postDelayed(commTestTimeoutRunnable, COMM_TEST_TIMEOUT_MS);
    }

    private void handleCommTestNotification(byte[] value) {
        if (!commTestPending) return;
        cancelCommTest();
        int len = value != null ? value.length : 0;
        Diag.i(this, "SETTINGS", "teste de comunicação: resposta recebida len=" + len);
        if (!isFinishing() && !isDestroyed()) {
            Ui.infoDialog(this, "Comunicação OK",
                    "Resposta recebida do módulo (" + len + " bytes).\n\n"
                            + "A comunicação parece estar funcionando com o identificador atual.");
        }
    }

    private void cancelCommTest() {
        commTestPending = false;
        if (commTestTimeoutRunnable != null) {
            handler.removeCallbacks(commTestTimeoutRunnable);
            commTestTimeoutRunnable = null;
        }
    }

    private void showIdentifierDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        input.setText(prefs.getDeviceIdentifierBase64());
        input.setSelection(input.getText().length());
        input.setHint("Base64 ou hexadecimal (7 bytes)");
        int pad = Ui.dp(this, 20);
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setPadding(pad, Ui.dp(this, 8), pad, 0);
        wrapper.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Identificador do controle")
                .setMessage("O módulo pode aceitar comandos somente do identificador de 7 bytes registrado no pareamento original.\n\n"
                        + "Cole aqui o identificador usado pelo app oficial (Base64 ou 14 dígitos hexadecimais). "
                        + "Os próximos comandos passam a usar este valor.")
                .setView(wrapper)
                .setPositiveButton("Salvar", (dialog, which) -> saveIdentifierInput(input.getText().toString()))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void saveIdentifierInput(String raw) {
        byte[] parsed = parseIdentifier(raw);
        if (parsed == null) {
            toast("Identificador inválido. Use Base64 (7 bytes) ou 14 dígitos hexadecimais.");
            return;
        }
        byte[] before = prefs.getDeviceIdentifier();
        if (before != null && java.util.Arrays.equals(before, parsed)) {
            toast("O identificador já é este.");
            return;
        }
        prefs.setDeviceIdentifier(parsed);
        refreshIdentifierValue();
        Diag.i(this, "SETTINGS", "identificador do controle atualizado (7 bytes)");
        toast("Identificador atualizado. Os próximos comandos usarão este valor.");
    }

    private static byte[] parseIdentifier(String raw) {
        if (raw == null) return null;
        String value = raw.trim();
        if (value.isEmpty()) return null;
        String hex = value.replaceAll("[\\s:\\-]", "");
        if (hex.matches("0[xX][0-9a-fA-F]{14}")) {
            hex = hex.substring(2);
        }
        if (hex.matches("[0-9a-fA-F]{14}")) {
            byte[] out = new byte[7];
            for (int i = 0; i < 7; i++) {
                out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            }
            return out;
        }
        String normalized = value.replaceAll("\\s+", "");
        while (normalized.length() % 4 != 0) {
            normalized = normalized + "=";
        }
        for (int flags : new int[]{Base64.DEFAULT, Base64.URL_SAFE}) {
            try {
                byte[] decoded = Base64.decode(normalized, flags);
                if (decoded != null && decoded.length == 7) {
                    return decoded;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }

    private void showDiagnosticsDialog() {
        String log = Diag.read(this);
        if (log.length() > 18000) {
            log = "...(início truncado)...\n" + log.substring(log.length() - 18000);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Diagnóstico da conexão")
                .setMessage(log)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Compartilhar", (d, w) -> shareDiagnostics())
                .show();
    }

    private void shareDiagnostics() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico ABC Car+");
        send.putExtra(Intent.EXTRA_TEXT, Diag.read(this));
        startActivity(Intent.createChooser(send, "Compartilhar diagnóstico"));
    }

    private void addSection(LinearLayout content, String title, LinearLayout card) {
        TextView section = Ui.text(this, title, 21f, SportUi.TEXT, true);
        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionLp.topMargin = Ui.dp(this, 10);
        sectionLp.bottomMargin = Ui.dp(this, 8);
        content.addView(section, sectionLp);
        card.setLayoutParams(Ui.lpMatch());
        content.addView(card);
        content.addView(Ui.spacer(this, 12));
    }

    private LinearLayout buildConnectionCard() {
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        LinearLayout header = Ui.row(this);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_bluetooth);
        icon.setColorFilter(SportUi.YELLOW);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        icon.setBackground(Ui.roundedStroke(this, 0xFF221A00, 10f, SportUi.YELLOW, 1.5f));
        icon.setContentDescription("Bluetooth");
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
        iconLp.setMarginEnd(Ui.dp(this, 10));
        header.addView(icon, iconLp);

        LinearLayout texts = Ui.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvConnTitle = Ui.text(this, "Módulo ABCCAR", 16.5f, SportUi.TEXT, true);
        texts.addView(tvConnTitle);

        tvConnAddress = Ui.text(this, "", 11.5f, SportUi.MUTED, false);
        LinearLayout.LayoutParams addrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addrLp.topMargin = Ui.dp(this, 2);
        texts.addView(tvConnAddress, addrLp);
        header.addView(texts);

        tvConnState = Ui.text(this, "", 11.5f, SportUi.MUTED, true);
        tvConnState.setGravity(Gravity.CENTER);
        tvConnState.setPadding(Ui.dp(this, 9), Ui.dp(this, 5), Ui.dp(this, 9), Ui.dp(this, 5));
        tvConnState.setMaxLines(2);
        tvConnState.setBackground(SportUi.pillBackground(SportUi.MUTED));
        LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stateLp.setMarginStart(Ui.dp(this, 6));
        header.addView(tvConnState, stateLp);
        card.addView(header);

        tvConnMessage = Ui.text(this, "", 11.5f, SportUi.MUTED, false);
        tvConnMessage.setVisibility(View.GONE);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = Ui.dp(this, 6);
        card.addView(tvConnMessage, msgLp);

        Button btnSync = SportUi.newButton(this);
        btnSync.setText("Sincronizar novo controle");
        btnSync.setTextSize(14.5f);
        btnSync.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        SportUi.styleButton(btnSync, SportUi.YELLOW_BRIGHT, SportUi.YELLOW_DEEP,
                SportUi.YELLOW_STROKE, SportUi.ON_YELLOW, 12f, true);
        SportUi.setIcon(btnSync, R.drawable.ic_sync_link, SportUi.ON_YELLOW);
        btnSync.setTextColor(SportUi.ON_YELLOW);
        btnSync.setContentDescription("Sincronizar novo controle");
        btnSync.setOnClickListener(v -> openDiscover());
        LinearLayout.LayoutParams syncLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50));
        syncLp.topMargin = Ui.dp(this, 12);
        card.addView(btnSync, syncLp);

        btnDisconnect = SportUi.newButton(this);
        btnDisconnect.setText("Desconectar");
        btnDisconnect.setTextSize(13.5f);
        btnDisconnect.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        SportUi.styleButton(btnDisconnect, SportUi.DANGER_BG_TOP, SportUi.DANGER_BG_BOTTOM,
                SportUi.DANGER_STROKE, SportUi.DANGER, 12f, true);
        btnDisconnect.setTextColor(SportUi.DANGER);
        btnDisconnect.setContentDescription("Desconectar do módulo ABC Car");
        btnDisconnect.setOnClickListener(v -> {
            RelayService.stopAndDisconnect(this);
            refreshConnectionUi();
            toast("Desconectado.");
        });
        btnDisconnect.setVisibility(View.GONE);
        LinearLayout.LayoutParams discLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
        discLp.topMargin = Ui.dp(this, 8);
        card.addView(btnDisconnect, discLp);
        return card;
    }

    private LinearLayout buildLightCard() {
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 2));

        rowLight = navRow(R.drawable.ic_sun, "Iluminação", null, null, "Iluminação",
                v -> startActivity(new Intent(this, ColorsActivity.class)));
        card.addView(rowLight);
        card.addView(SportUi.divider(this));

        tvBacklightValue = Ui.text(this, "", 12f, SportUi.MUTED, false);
        rowBacklight = navRow(R.drawable.ic_timer, "Tempo de luz de fundo", tvBacklightValue, null,
                "Tempo de luz de fundo", v -> showBacklightDialog());
        card.addView(rowBacklight);
        return card;
    }

    private LinearLayout buildControlCard() {
        LinearLayout card = SportUi.card(this);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 2));

        tvControlTypeValue = Ui.text(this, "", 12f, SportUi.MUTED, false);
        card.addView(navRow(R.drawable.ic_sliders, "Tipo de controle", tvControlTypeValue, null,
                "Tipo de controle", v -> showControlTypeDialog()));
        card.addView(SportUi.divider(this));

        card.addView(navRow(R.drawable.ic_bookmark, "Configurar memórias", null, null,
                "Configurar memórias", v -> startActivity(new Intent(this, MemorySettingsActivity.class))));
        card.addView(SportUi.divider(this));

        swFullLayout = addSwitchRow(card, R.drawable.ic_layers, "Layout completo",
                "Com sensor de posição, segure para salvar.",
                prefs.isFullLayout(), (buttonView, isChecked) -> prefs.setFullLayout(isChecked));
        card.addView(SportUi.divider(this));

        swVibrate = addSwitchRow(card, R.drawable.ic_vibrate, "Vibração ao toque",
                "Vibrar ao tocar nos comandos",
                prefs.isVibrateOnClick(), (buttonView, isChecked) -> {
                    prefs.setVibrateOnClick(isChecked);
                    if (isChecked) vibrate();
                });
        card.addView(SportUi.divider(this));

        swKeepScreen = addSwitchRow(card, R.drawable.ic_keep_screen, "Manter tela ligada",
                "Evitar que a tela apague durante o uso",
                prefs.isKeepScreenOn(), (buttonView, isChecked) -> {
                    prefs.setKeepScreenOn(isChecked);
                    setResult(RESULT_OK);
                });
        return card;
    }

    private LinearLayout navRow(int iconRes, String title, TextView valueView, String subtitle,
                                String contentDescription, View.OnClickListener click) {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        row.setBackground(SportUi.selectableBackground(this, 10f, SportUi.YELLOW));
        row.setClickable(true);
        row.setFocusable(true);
        row.setTag(click);
        row.setOnClickListener(click);

        ImageView icon = SportUi.icon(this, iconRes, 26, 26, SportUi.YELLOW);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));

        View line = new View(this);
        line.setBackgroundColor(0xFF5A5A5A);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 28));
        lineLp.setMarginStart(Ui.dp(this, 8));
        lineLp.setMarginEnd(Ui.dp(this, 8));
        row.addView(line, lineLp);

        LinearLayout texts = Ui.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(Ui.text(this, title, 15f, SportUi.TEXT, true));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = Ui.text(this, subtitle, 11.5f, SportUi.MUTED, false);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = Ui.dp(this, 2);
            texts.addView(sub, subLp);
        }
        row.addView(texts);

        if (valueView != null) {
            valueView.setTextColor(SportUi.MUTED);
            valueView.setTextSize(12f);
            valueView.setGravity(Gravity.END);
            LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            valueLp.setMarginStart(Ui.dp(this, 6));
            row.addView(valueView, valueLp);
        }

        TextView chevron = Ui.text(this, "›", 24f, SportUi.MUTED, false);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams chevronLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chevronLp.setMarginStart(Ui.dp(this, 4));
        row.addView(chevron, chevronLp);

        row.setContentDescription(contentDescription != null ? contentDescription : title);
        return row;
    }

    private Switch addSwitchRow(LinearLayout card, int iconRes, String title, String subtitle,
                                boolean checked, CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setMinimumHeight(Ui.dp(this, 64));
        row.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        row.setBackground(SportUi.selectableBackground(this, 10f, SportUi.YELLOW));
        row.setClickable(true);
        row.setFocusable(false);
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        ImageView icon = SportUi.icon(this, iconRes, 26, 26, SportUi.YELLOW);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));

        View line = new View(this);
        line.setBackgroundColor(0xFF5A5A5A);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 28));
        lineLp.setMarginStart(Ui.dp(this, 8));
        lineLp.setMarginEnd(Ui.dp(this, 8));
        row.addView(line, lineLp);

        LinearLayout texts = Ui.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(Ui.text(this, title, 15f, SportUi.TEXT, true));
        TextView sub = Ui.text(this, subtitle, 11.5f, SportUi.MUTED, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(this, 2);
        texts.addView(sub, subLp);
        row.addView(texts);

        Switch toggle = new Switch(this);
        toggle.setChecked(checked);
        toggle.setContentDescription(title);
        SportUi.styleSwitch(toggle);
        toggle.setMinHeight(Ui.dp(this, 48));
        toggle.setPadding(0, 0, Ui.dp(this, 4), 0);
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 48)));

        row.setOnClickListener(v -> toggle.toggle());
        card.addView(row);
        return toggle;
    }

    private void applyNavEnabled(LinearLayout row, boolean enabled, String title, String disabledDescription) {
        if (row == null) return;
        Object tag = row.getTag();
        View.OnClickListener click = tag instanceof View.OnClickListener
                ? (View.OnClickListener) tag : null;
        row.setEnabled(enabled);
        row.setClickable(enabled);
        row.setFocusable(enabled);
        row.setAlpha(enabled ? 1f : 0.72f);
        if (enabled && click != null) {
            row.setOnClickListener(click);
            row.setContentDescription(title);
        } else {
            row.setOnClickListener(null);
            row.setContentDescription(disabledDescription);
        }
    }

    private boolean supportsLight() {
        int controlType = prefs.getControlType();
        return controlType < 0 || controlType == 1 || controlType == 2;
    }

    private void refreshLightAvailability() {
        boolean supported = supportsLight();
        applyNavEnabled(rowLight, supported, "Iluminação",
                "Iluminação indisponível para este tipo de controle");
        applyNavEnabled(rowBacklight, supported, "Tempo de luz de fundo",
                "Tempo de luz de fundo indisponível para este tipo de controle");
        refreshBacklightValue();
    }

    // ---------------------------------------------------------------------------------------------
    // Connection state
    // ---------------------------------------------------------------------------------------------

    private void refreshConnectionUi() {
        if (tvConnTitle == null || ble == null) return;
        ConnectionState state = ble.getState();
        boolean hasPermissions = ble.hasRequiredPermissions(this);
        boolean bluetoothOff = state != ConnectionState.READY && !ble.isBluetoothEnabled();
        String saved = prefs.getDeviceAddress();
        String connected = ble.getConnectedAddress();
        boolean hasSaved = saved != null && !saved.trim().isEmpty();

        ConnectionStatusText.Status statusInfo = ConnectionStatusText.from(
                state, hasPermissions, ble.isBluetoothEnabled());
        tvConnTitle.setText("Módulo ABCCAR");
        if (state == ConnectionState.READY) {
            String addr = (connected != null && !connected.trim().isEmpty()) ? connected : (hasSaved ? saved : null);
            tvConnAddress.setText(addr != null ? "Endereço: " + addr : "Endereço indisponível");
            tvConnAddress.setVisibility(View.VISIBLE);
            tvConnMessage.setVisibility(View.GONE);
        } else {
            if (hasSaved) {
                tvConnAddress.setText("Endereço: " + saved);
            } else {
                tvConnAddress.setText("Nenhum controle sincronizado");
            }
            tvConnAddress.setVisibility(View.VISIBLE);
            String message = ble.getStateMessage();
            boolean showMessage = !bluetoothOff && message != null && !message.trim().isEmpty()
                    && state != ConnectionState.DISCONNECTED;
            if (showMessage) {
                tvConnMessage.setText(message.trim());
                tvConnMessage.setVisibility(View.VISIBLE);
            } else {
                tvConnMessage.setVisibility(View.GONE);
            }
        }
        setStateBadge("● " + statusInfo.label, SportUi.toneColor(statusInfo.tone));
        btnDisconnect.setVisibility(state == ConnectionState.READY ? View.VISIBLE : View.GONE);
    }

    private void setStateBadge(String text, int color) {
        tvConnState.setText(text);
        tvConnState.setTextColor(color);
        tvConnState.setBackground(SportUi.pillBackground(color));
    }

    private void openDiscover() {
        Intent intent = new Intent(this, DiscoverActivity.class);
        intent.putExtra(DiscoverActivity.EXTRA_FROM_SPLASH, false);
        startActivity(intent);
    }

    // ---------------------------------------------------------------------------------------------
    // Backlight time
    // ---------------------------------------------------------------------------------------------

    private void showBacklightDialog() {
        final int current = prefs.getBacklightTime();
        int checked = 0;
        for (int i = 0; i < BACKLIGHT_SECONDS.length; i++) {
            if (BACKLIGHT_SECONDS[i] == current) {
                checked = i;
                break;
            }
        }
        final int[] choice = {checked};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Tempo de luz de fundo")
                .setSingleChoiceItems(BACKLIGHT_LABELS, checked, (dialog, which) -> choice[0] = which)
                .setPositiveButton("Salvar", (dialog, which) -> applyBacklightTime(BACKLIGHT_SECONDS[choice[0]]))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void applyBacklightTime(int seconds) {
        if (!ble.isReady()) {
            Ui.infoDialog(this, "Sem conexão",
                    "Conecte-se ao módulo ABC Car para alterar o tempo de luz de fundo.");
            return;
        }
        Command command = backlightCommand(seconds);
        boolean ok;
        try {
            ok = ble.write(Protocol.commandFrame(prefs.getDeviceIdentifier(), command));
        } catch (RuntimeException e) {
            ok = false;
        }
        Diag.i(this, "CMD", command.name() + " ok=" + ok);
        if (ok) {
            prefs.setBacklightTime(seconds);
            refreshBacklightValue();
            toast("Tempo de luz de fundo definido.");
        } else {
            toast("Falha ao enviar comando");
        }
    }

    private static Command backlightCommand(int seconds) {
        switch (seconds) {
            case 30:
                return Command.BACKLIGHT_30;
            case 60:
                return Command.BACKLIGHT_60;
            case 120:
                return Command.BACKLIGHT_120;
            case 300:
                return Command.BACKLIGHT_300;
            case 10:
            default:
                return Command.BACKLIGHT_10;
        }
    }

    private void refreshBacklightValue() {
        if (tvBacklightValue == null) return;
        if (!supportsLight()) {
            tvBacklightValue.setText("Indisponível");
            return;
        }
        tvBacklightValue.setText(formatBacklight(prefs.getBacklightTime()));
    }

    private static String formatBacklight(int seconds) {
        switch (seconds) {
            case 60:
                return "60 s (1 min)";
            case 120:
                return "120 s (2 min)";
            case 300:
                return "300 s (5 min)";
            case 10:
            case 30:
            default:
                return seconds + " s";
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
