package br.eriktails.abccar.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import br.eriktails.abccar.R;
import br.eriktails.abccar.voice.VoiceCommandActivity;

/**
 * Visual kit for the approved black/yellow redesign of the three screens
 * (Controle, Diagnóstico and Configurações). It only builds styling and
 * navigation affordances; protocol, transport, state transitions, commands
 * and listeners remain in the activities that already owned them.
 */
public final class SportUi {

    public static final int SPORT_BG = 0xFF080809;
    public static final int BG = 0xFF050505;
    public static final int CARD_TOP = 0xFF242424;
    public static final int CARD_BOTTOM = 0xFF151515;
    public static final int CARD_STROKE = 0xFF666666;
    public static final int ROW_DIVIDER = 0xFF4F4F51;
    public static final int TEXT = 0xFFFAF9F8;
    public static final int MUTED = 0xFFB8B8B8;
    public static final int MUTED_DIM = 0xFF9A9A9C;

    public static final int YELLOW = 0xFFFFCF00;
    public static final int YELLOW_BRIGHT = 0xFFFFD600;
    public static final int YELLOW_DEEP = 0xFFFFB400;
    public static final int YELLOW_STROKE = 0xFFFFD329;
    public static final int ON_YELLOW = 0xFF120E00;

    public static final int BTN_TOP = 0xFF2B2C2E;
    public static final int BTN_BOTTOM = 0xFF1C1D1E;
    public static final int BTN_STROKE = 0xFF555557;

    public static final int DANGER = 0xFFFF5253;
    public static final int DANGER_BG_TOP = 0xFF3C1517;
    public static final int DANGER_BG_BOTTOM = 0xFF280E11;
    public static final int DANGER_STROKE = 0xFF774143;

    public static final int GREEN = 0xFF44F44A;
    public static final int WHITE = 0xFFFFFFFF;

    private SportUi() {
    }

    public static int dp(Context c, float value) {
        return Ui.dp(c, value);
    }

    public static int blend(int a, int b, float t) {
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int ra = Math.round(aa + (ba - aa) * t);
        int rr = Math.round(ar + (br - ar) * t);
        int rg = Math.round(ag + (bg - ag) * t);
        int rb = Math.round(ab + (bb - ab) * t);
        return (ra << 24) | (rr << 16) | (rg << 8) | rb;
    }

    private static GradientDrawable shape(Context c, int top, int bottom, float radiusDp,
                                          int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        d.setColors(new int[]{top, bottom});
        d.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0f && strokeColor != 0) {
            d.setStroke(Math.max(1, Math.round(dp(c, strokeDp))), strokeColor);
        }
        return d;
    }

    public static Drawable buttonBackground(Context c, int top, int bottom, int stroke,
                                            float radiusDp, boolean lightFocus) {
        int disabledTop = blend(top, BG, 0.42f);
        int disabledBottom = blend(bottom, BG, 0.42f);
        int disabledStroke = blend(stroke, BG, 0.5f);
        int pressedTop = blend(top, WHITE, 0.15f);
        int pressedBottom = blend(bottom, WHITE, 0.15f);
        int focus = lightFocus ? WHITE : YELLOW;

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},
                shape(c, disabledTop, disabledBottom, radiusDp, disabledStroke, 1f));
        states.addState(new int[]{android.R.attr.state_pressed},
                shape(c, pressedTop, pressedBottom, radiusDp, stroke, 1f));
        states.addState(new int[]{android.R.attr.state_focused},
                shape(c, top, bottom, radiusDp, focus, 2f));
        states.addState(new int[]{},
                shape(c, top, bottom, radiusDp, stroke, 1f));
        return states;
    }

    public static void styleButton(Button button, int top, int bottom, int stroke,
                                   int textColor, float radiusDp, boolean lightFocus) {
        button.setBackground(buttonBackground(button.getContext(), top, bottom, stroke, radiusDp, lightFocus));
        button.setTextColor(textColor);
    }

    public static Button newButton(Context c) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(14.5f);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setIncludeFontPadding(false);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        b.setStateListAnimator(null);
        return b;
    }

    public static void setIcon(Button button, int iconRes, int tintColor) {
        if (iconRes == 0) {
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
            return;
        }
        Drawable d = button.getContext().getDrawable(iconRes);
        if (d != null) {
            d = d.mutate();
            d.setTint(tintColor);
        }
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        button.setCompoundDrawablePadding(dp(button.getContext(), 6));
    }

    public static ImageView icon(Context c, int resId, int widthDp, int heightDp, int tint) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(resId);
        if (tint != 0) iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, widthDp), dp(c, heightDp)));
        return iv;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(shape(c, CARD_TOP, CARD_BOTTOM, 14f, CARD_STROKE, 1f));
        return l;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(ROW_DIVIDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
        return v;
    }

    public static GradientDrawable panel(Context c, int top, int bottom, float radiusDp,
                                         int strokeColor, float strokeDp) {
        return shape(c, top, bottom, radiusDp, strokeColor, strokeDp);
    }

    public static StateListDrawable clickablePanel(Context c, int top, int bottom, float radiusDp,
                                                  int strokeColor, float strokeDp, boolean lightFocus) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                shape(c, blend(top, WHITE, 0.12f), blend(bottom, WHITE, 0.12f), radiusDp, strokeColor, strokeDp));
        states.addState(new int[]{android.R.attr.state_focused},
                shape(c, top, bottom, radiusDp, lightFocus ? WHITE : YELLOW, 2f));
        states.addState(new int[]{}, shape(c, top, bottom, radiusDp, strokeColor, strokeDp));
        return states;
    }

    public static LinearLayout screenHeader(Activity a, String title, View.OnClickListener onBack) {
        LinearLayout header = Ui.row(a);
        header.setBackgroundColor(BG);
        header.setPadding(dp(a, 6), dp(a, 8), dp(a, 12), dp(a, 6));

        Button back = iconButton(a, R.drawable.ic_back, "Voltar", 48, TEXT, onBack);
        header.addView(back);

        TextView titleView = Ui.text(a, title, 19f, TEXT, true);
        titleView.setMaxLines(2);
        titleView.setIncludeFontPadding(false);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(a, 2));
        header.addView(titleView, titleLp);

        ImageView brand = new ImageView(a);
        brand.setImageResource(R.drawable.brand_abccar);
        brand.setScaleType(ImageView.ScaleType.FIT_END);
        brand.setBackgroundColor(0xFF000000);
        brand.setContentDescription("ABC Car+ Air Suspension");
        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                dp(a, 84), dp(a, 34));
        brandLp.setMarginStart(dp(a, 4));
        header.addView(brand, brandLp);
        return header;
    }

    public static void setEndIcon(Button button, int iconRes, int tintColor) {
        if (iconRes == 0) {
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
            return;
        }
        Drawable d = button.getContext().getDrawable(iconRes);
        if (d != null) {
            d = d.mutate();
            d.setTint(tintColor);
        }
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, d, null);
        button.setCompoundDrawablePadding(dp(button.getContext(), 6));
    }

    public static StateListDrawable selectableBackground(Context c, float radiusDp, int focusColor) {
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0x33FFFFFF);
        pressed.setCornerRadius(dp(c, radiusDp));
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(0x00000000);
        focused.setCornerRadius(dp(c, radiusDp));
        focused.setStroke(Math.max(1, dp(c, 2)), focusColor);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(0x00000000);
        normal.setCornerRadius(dp(c, radiusDp));

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    public static Drawable pillBackground(int tone) {
        int fill = blend(0xFF1D1D1E, tone, 0.16f);
        int stroke = blend(0xFF626264, tone, 0.55f);
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(999f);
        d.setStroke(1, stroke);
        return d;
    }

    public static int toneColor(ConnectionStatusText.Tone tone) {
        if (tone == ConnectionStatusText.Tone.SUCCESS) return GREEN;
        if (tone == ConnectionStatusText.Tone.WARN) return YELLOW;
        if (tone == ConnectionStatusText.Tone.DANGER) return DANGER;
        return MUTED;
    }

    public static Button iconButton(Context c, int iconRes, String contentDescription,
                                    int sizeDp, int tintColor, View.OnClickListener click) {
        Button b = newButton(c);
        b.setText("");
        b.setBackground(selectableBackground(c, 12f, YELLOW));
        b.setPadding(0, 0, 0, 0);
        b.setCompoundDrawablePadding(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        Drawable d = c.getDrawable(iconRes);
        if (d != null) {
            d = d.mutate();
            d.setTint(tintColor);
        }
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        b.setContentDescription(contentDescription);
        b.setOnClickListener(click);
        return b;
    }

    public static void styleSwitch(Switch toggle) {
        ColorStateList thumb = new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{0xFF1B1600, 0xFFFFFFFF});
        ColorStateList track = new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{YELLOW, 0xFF474747});
        toggle.setThumbTintList(thumb);
        toggle.setTrackTintList(track);
        toggle.setShowText(false);
    }

    /**
     * Shared fixed bottom navigation. Only navigates between existing screens;
     * the Voz item opens the existing VoiceCommandActivity without extras, so
     * it never triggers a command or movement.
     */
    public static LinearLayout bottomNav(final Activity activity, final String active) {
        LinearLayout wrapper = new LinearLayout(activity);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setBackgroundColor(BG);

        View line = new View(activity);
        line.setBackgroundColor(0xFF4B4B4D);
        wrapper.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 1))));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 6), dp(activity, 3), dp(activity, 6), dp(activity, 4));

        boolean onMain = "controle".equals(active);
        boolean onDiag = "diagnostico".equals(active);

        addNavItem(activity, row, R.drawable.ic_nav_controls, "Controle",
                onMain ? "Controle, tela atual" : "Controle", onMain,
                v -> {
                    if (onMain) return;
                    Intent open = new Intent(activity, MainActivity.class);
                    open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    activity.startActivity(open);
                    activity.finish();
                });
        addNavItem(activity, row, R.drawable.ic_nav_diag, "Diagnóstico",
                onDiag ? "Diagnóstico, tela atual: ver logs de diagnóstico da conexão"
                        : "Diagnóstico: ver logs de diagnóstico da conexão",
                onDiag,
                v -> {
                    if (onDiag) return;
                    activity.startActivity(new Intent(activity, DiagnosticsActivity.class));
                });
        addNavItem(activity, row, R.drawable.ic_mic, "Voz", "Voz: comandos de voz", false,
                v -> activity.startActivity(new Intent(activity, VoiceCommandActivity.class)));

        wrapper.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrapper;
    }

    private static void addNavItem(Activity activity, LinearLayout row, int iconRes,
                                   String labelText, String description, boolean current,
                                   View.OnClickListener click) {
        int color = current ? YELLOW : 0xFFC6C6C6;
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setClickable(true);
        item.setFocusable(true);
        item.setMinimumHeight(dp(activity, 58));
        item.setPadding(dp(activity, 4), dp(activity, 6), dp(activity, 4), dp(activity, 4));
        item.setBackground(selectableBackground(activity, 12f, YELLOW));
        item.setContentDescription(description);
        item.setSelected(current);

        ImageView icon = icon(activity, iconRes, 26, 24, color);
        item.addView(icon, new LinearLayout.LayoutParams(dp(activity, 26), dp(activity, 24)));

        TextView label = Ui.text(activity, labelText, 11.5f, color, true);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = dp(activity, 3);
        item.addView(label, labelLp);

        item.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(item, lp);
    }
}
