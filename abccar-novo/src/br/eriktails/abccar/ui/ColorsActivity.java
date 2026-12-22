package br.eriktails.abccar.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import br.eriktails.abccar.R;
import br.eriktails.abccar.core.ColorLight;

/**
 * Lighting overview: shows the persisted color for the backlight and for the
 * special commands, with the control illustration highlighting the active
 * lighting areas, and opens {@link SelectColorActivity} for the chosen target.
 */
public class ColorsActivity extends BaseActivity {

    private static final ColorLight.Command[] TARGETS = {
            ColorLight.Command.BACKLIGHT,
            ColorLight.Command.SPECIAL
    };

    private static final class RowRefs {
        final ColorLight.Command command;
        final LinearLayout row;
        final LightUi.ColorSwatchView swatch;
        final TextView subtitle;

        RowRefs(ColorLight.Command command, LinearLayout row,
                LightUi.ColorSwatchView swatch, TextView subtitle) {
            this.command = command;
            this.row = row;
            this.swatch = swatch;
            this.subtitle = subtitle;
        }
    }

    private final List<RowRefs> rows = new ArrayList<>();
    private LightUi.LightingPreviewView lightingPreview;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setScreen(buildRoot());
        refreshRows();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshRows();
    }

    private View buildRoot() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(SportUi.BG);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = Ui.column(this);
        content.setBackgroundColor(SportUi.BG);
        content.setPadding(0, 0, 0, Ui.dp(this, 24));
        content.addView(SportUi.screenHeader(this, "Iluminação", v -> finish()));

        LinearLayout body = Ui.column(this);
        int padH = Ui.dp(this, 14);
        body.setPadding(padH, 0, padH, 0);

        TextView intro = Ui.text(this, "Escolha a luz que deseja personalizar.",
                16f, SportUi.TEXT, true);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        introLp.topMargin = Ui.dp(this, 4);
        introLp.bottomMargin = Ui.dp(this, 8);
        body.addView(intro, introLp);

        lightingPreview = new LightUi.LightingPreviewView(this);
        body.addView(lightingPreview, Ui.lpMatch());

        body.addView(Ui.spacer(this, 10));
        rows.clear();
        for (int i = 0; i < TARGETS.length; i++) {
            LinearLayout row = buildRow(TARGETS[i], i + 1);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = i == 0 ? 0 : Ui.dp(this, 10);
            body.addView(row, rowLp);
        }

        LinearLayout hintRow = Ui.row(this);
        hintRow.setGravity(Gravity.TOP);
        hintRow.setPadding(0, Ui.dp(this, 6), 0, 0);
        hintRow.addView(SportUi.icon(this, R.drawable.ic_info, 20, 20, SportUi.YELLOW));
        TextView hint = Ui.text(this,
                "A cor só é enviada ao módulo quando você toca em Salvar na tela de escolha.",
                12.5f, SportUi.MUTED, false);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hintLp.setMarginStart(Ui.dp(this, 8));
        hintRow.addView(hint, hintLp);
        LinearLayout.LayoutParams hintRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintRowLp.topMargin = Ui.dp(this, 14);
        body.addView(hintRow, hintRowLp);

        content.addView(body, Ui.lpMatch());
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private LinearLayout buildRow(final ColorLight.Command command, int number) {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 74)));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        row.setBackground(SportUi.clickablePanel(this, 0xFF242424, 0xFF151515, 14f,
                SportUi.CARD_STROKE, 1f, false));
        row.setClickable(true);
        row.setFocusable(true);

        TextView badge = Ui.text(this, String.valueOf(number), 15f, SportUi.YELLOW, true);
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        badge.setBackground(Ui.roundedStroke(this, 0xFF221A00, 17f, SportUi.YELLOW, 1.5f));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));

        View line = new View(this);
        line.setBackgroundColor(0xFF5A5A5A);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 34));
        lineLp.setMarginStart(Ui.dp(this, 10));
        lineLp.setMarginEnd(Ui.dp(this, 10));
        row.addView(line, lineLp);

        LinearLayout texts = Ui.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(Ui.text(this, titleFor(command), 15.5f, SportUi.TEXT, true));
        TextView subtitle = Ui.text(this, "", 12.5f, SportUi.MUTED, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(this, 2);
        texts.addView(subtitle, subLp);
        row.addView(texts);

        LightUi.ColorSwatchView swatch = new LightUi.ColorSwatchView(this);
        swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams swatchLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 34), Ui.dp(this, 34));
        swatchLp.setMarginEnd(Ui.dp(this, 6));
        row.addView(swatch, swatchLp);

        TextView chevron = Ui.text(this, "›", 24f, SportUi.MUTED, false);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron);

        row.setOnClickListener(v -> openPicker(command));
        rows.add(new RowRefs(command, row, swatch, subtitle));
        return row;
    }

    private void refreshRows() {
        ColorLight.Colors backlight = prefs.getColor(ColorLight.Command.BACKLIGHT);
        if (backlight == null) backlight = ColorLight.Colors.BLACK;
        ColorLight.Colors special = prefs.getColor(ColorLight.Command.SPECIAL);
        if (special == null) special = ColorLight.Colors.BLACK;
        if (lightingPreview != null) {
            lightingPreview.setColors(backlight, special);
        }
        for (RowRefs ref : rows) {
            ColorLight.Colors color = ref.command == ColorLight.Command.SPECIAL ? special : backlight;
            ref.swatch.setColor(color);
            String label = SelectColorActivity.colorLabel(color);
            ref.subtitle.setText(label);
            ref.row.setContentDescription(titleFor(ref.command) + ", " + label + ". Toque para alterar.");
        }
    }

    private void openPicker(ColorLight.Command command) {
        ColorLight.Colors color = prefs.getColor(command);
        if (color == null) color = ColorLight.Colors.BLACK;
        Intent intent = new Intent(this, SelectColorActivity.class);
        intent.putExtra(SelectColorActivity.EXTRA_COMMAND, command.name());
        intent.putExtra(SelectColorActivity.EXTRA_COLOR, color.value());
        startActivity(intent);
    }

    private static String titleFor(ColorLight.Command command) {
        if (command == ColorLight.Command.SPECIAL) return "Comandos especiais";
        return "Luz de fundo";
    }
}
