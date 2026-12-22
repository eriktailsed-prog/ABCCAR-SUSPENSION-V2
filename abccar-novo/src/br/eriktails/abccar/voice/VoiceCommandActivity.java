package br.eriktails.abccar.voice;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.eriktails.abccar.R;
import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Protocol;
import br.eriktails.abccar.ui.BaseActivity;
import br.eriktails.abccar.ui.MainActivity;
import br.eriktails.abccar.ui.Ui;

/**
 * Fulfillment screen for Google Assistant App Actions (OPEN_APP_FEATURE) and
 * other external automation (deep link abccarvoice://command?feature=...).
 * Only whitelisted commands are accepted; the module must already be READY and
 * FULL_DOWN always asks for explicit on-screen confirmation before sending.
 */
public class VoiceCommandActivity extends BaseActivity {

    public static final String EXTRA_FEATURE = "feature";
    public static final String EXTRA_COMMAND = "command";
    private static final String ACTION_VOICE_COMMAND = "br.eriktails.abccar.action.VOICE_COMMAND";

    private BleManager ble;
    private TextView tvTitle;
    private TextView tvMessage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ble = BleManager.getInstance(this);
        setScreen(buildRoot());
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private ScrollView buildRoot() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);

        LinearLayout content = Ui.column(this);
        int padH = Ui.dp(this, 16);
        content.setPadding(padH, Ui.dp(this, 8), padH, Ui.dp(this, 24));

        content.addView(Ui.topBar(this, "Comando de voz", false));
        content.addView(Ui.spacer(this, 12));

        LinearLayout card = Ui.card(this, Ui.SURFACE, 16f, 16);
        card.setLayoutParams(Ui.lpMatch());

        tvTitle = Ui.heading(this, "ABC Car+");
        card.addView(tvTitle);
        card.addView(Ui.spacer(this, 8));

        tvMessage = Ui.text(this, getString(R.string.voice_sending), 15f, Ui.TEXT, false);
        tvMessage.setGravity(Gravity.START);
        tvMessage.setLineSpacing(0f, 1.15f);
        card.addView(tvMessage);

        content.addView(card);
        content.addView(Ui.spacer(this, 12));

        LinearLayout buttons = Ui.row(this);
        buttons.setLayoutParams(Ui.lpMatch());
        android.widget.Button open = Ui.secondaryButton(this, getString(R.string.voice_open_app), v -> {
            startActivity(new Intent(this, MainActivity.class));
            finish();
        });
        buttons.addView(open, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f));
        android.view.View gap = new android.view.View(this);
        buttons.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        android.widget.Button close = Ui.primaryButton(this, getString(R.string.voice_close), v -> finish());
        buttons.addView(close, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f));
        content.addView(buttons);

        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void handleIntent(Intent intent) {
        if (intent == null) {
            showMessage("ABC Car+", getString(R.string.voice_unknown), false);
            return;
        }
        String value = intent.getStringExtra(EXTRA_FEATURE);
        if (value == null || value.trim().isEmpty()) {
            value = intent.getStringExtra(EXTRA_COMMAND);
        }
        Uri data = intent.getData();
        if ((value == null || value.trim().isEmpty()) && data != null) {
            value = data.getQueryParameter(EXTRA_FEATURE);
            if (value == null || value.trim().isEmpty()) {
                value = data.getQueryParameter(EXTRA_COMMAND);
            }
            if ((value == null || value.trim().isEmpty()) && data.getLastPathSegment() != null) {
                value = data.getLastPathSegment();
            }
        }
        Diag.i(this, "VOICE", "activity recebida action=" + intent.getAction()
                + " feature=" + (value == null ? "-" : value));
        Command command = VoiceCommand.parseFeature(value);
        if (command == null) {
            showMessage("Comando de voz", getString(R.string.voice_unknown), false);
            return;
        }
        if (command == Command.FULL_DOWN) {
            showMessage("Descer tudo", "Confirme o comando antes de enviar.", false);
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Descer tudo?")
                    .setMessage("O veículo precisa estar parado. Confirma o envio do comando de descer tudo?")
                    .setPositiveButton("Acionar", (d, w) -> executeVoiceCommand(command))
                    .setNegativeButton("Cancelar", (d, w) -> {
                        Diag.i(this, "VOICE", "comando FULL_DOWN cancelado na confirmação");
                        showMessage("Descer tudo", getString(R.string.voice_cancelled), false);
                    })
                    .show();
            return;
        }
        executeVoiceCommand(command);
    }

    private void executeVoiceCommand(Command command) {
        if (!VoiceCommand.isSupported(command)) {
            showMessage("ABC Car+", getString(R.string.voice_unknown), false);
            return;
        }
        String label = VoiceCommand.label(command);
        if (!ble.hasRequiredPermissions(this)) {
            Diag.w(this, "VOICE", "comando=" + command.name() + " recusado: permissão BLE ausente");
            showMessage(label, "Permita o Bluetooth no ABC Car+ e conecte ao módulo primeiro. Nenhum comando foi enviado.", true);
            return;
        }
        if (!ble.isReady()) {
            Diag.w(this, "VOICE", "comando=" + command.name() + " recusado: estado=" + ble.getState());
            showMessage(label, getString(R.string.voice_not_connected), true);
            return;
        }
        boolean ok;
        try {
            ok = ble.write(Protocol.commandFrame(prefs.getDeviceIdentifier(), command));
        } catch (RuntimeException e) {
            ok = false;
        }
        Diag.i(this, "VOICE", "comando=" + command.name() + " origem=voz ok=" + ok);
        if (!ok) {
            showMessage(label, "Falha ao enviar o comando ao módulo.", true);
            return;
        }
        if (command.isMemoryCommand()) {
            prefs.setLastMemorySelected((int) command.value());
        }
        vibrate();
        String result = command == Command.FULL_DOWN
                ? "Descida total enviada."
                : label + " acionada.";
        showMessage(label, result, false);
    }

    private void showMessage(String title, String message, boolean danger) {
        if (tvTitle == null || tvMessage == null) return;
        tvTitle.setText(title);
        tvTitle.setTextColor(danger ? Ui.DANGER : Ui.TEXT);
        tvMessage.setText(message);
        tvMessage.setTextColor(danger ? Ui.DANGER : Ui.TEXT);
    }
}
