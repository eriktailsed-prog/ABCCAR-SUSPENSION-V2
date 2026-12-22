package br.eriktails.abccar.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Small programmatic-UI toolkit used by the app screens (no third-party dependencies). */
public final class Ui {
    private Ui() {}

    public static final int BG = 0xFF0E1420;
    public static final int SURFACE = 0xFF172232;
    public static final int SURFACE_ALT = 0xFF213148;
    public static final int STROKE = 0xFF2E425E;
    public static final int TEXT = 0xFFF2F6FC;
    public static final int MUTED = 0xFF9AA8BC;
    public static final int ACCENT = 0xFF22C7E0;
    public static final int ACCENT_DARK = 0xFF0E5F70;
    public static final int DANGER = 0xFFFF5C5C;
    public static final int SUCCESS = 0xFF36D399;
    public static final int WARN = 0xFFFFB020;
    public static final int BLACK = 0xFF000000;

    public static int dp(Context c, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                c.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable rounded(Context c, int fill, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable roundedStroke(Context c, int fill, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = rounded(c, fill, radiusDp);
        d.setStroke(dp(c, strokeDp), strokeColor);
        return d;
    }

    private static StateListDrawable buttonBackground(Context c, int fill, float radiusDp, int strokeColor) {
        StateListDrawable states = new StateListDrawable();
        int pressed = blend(fill, 0xFFFFFFFF, 0.14f);
        int disabled = blend(fill, BG, 0.55f);
        if (strokeColor != 0) {
            states.addState(new int[]{-android.R.attr.state_enabled}, roundedStroke(c, disabled, radiusDp, blend(strokeColor, BG, 0.5f), 1));
            states.addState(new int[]{android.R.attr.state_pressed}, roundedStroke(c, pressed, radiusDp, strokeColor, 1));
            states.addState(new int[]{}, roundedStroke(c, fill, radiusDp, strokeColor, 1));
        } else {
            states.addState(new int[]{-android.R.attr.state_enabled}, rounded(c, disabled, radiusDp));
            states.addState(new int[]{android.R.attr.state_pressed}, rounded(c, pressed, radiusDp));
            states.addState(new int[]{}, rounded(c, fill, radiusDp));
        }
        return states;
    }

    private static int blend(int a, int b, float t) {
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int ra = Math.round(aa + (ba - aa) * t);
        int rr = Math.round(ar + (br - ar) * t);
        int rg = Math.round(ag + (bg - ag) * t);
        int rb = Math.round(ab + (bb - ab) * t);
        return (ra << 24) | (rr << 16) | (rg << 8) | rb;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout card(Context c, int fillColor, float radiusDp, int padDp) {
        LinearLayout l = column(c);
        l.setBackground(roundedStroke(c, fillColor, radiusDp, STROKE, 1));
        int p = dp(c, padDp);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static TextView text(Context c, String value, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0f, 1.12f);
        return t;
    }

    public static TextView heading(Context c, String value) {
        return text(c, value, 22f, TEXT, true);
    }

    public static TextView sectionLabel(Context c, String value) {
        TextView t = text(c, value, 12.5f, MUTED, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        return t;
    }

    public static Button button(Context c, String label, int fill, int textColor, View.OnClickListener click) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15f);
        b.setTextColor(textColor);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        b.setBackground(buttonBackground(c, fill, 14f, 0));
        b.setStateListAnimator(null);
        if (click != null) b.setOnClickListener(click);
        return b;
    }

    public static Button primaryButton(Context c, String label, View.OnClickListener click) {
        return button(c, label, ACCENT, 0xFF04161C, click);
    }

    public static Button secondaryButton(Context c, String label, View.OnClickListener click) {
        return button(c, label, SURFACE_ALT, TEXT, click);
    }

    public static Button dangerButton(Context c, String label, View.OnClickListener click) {
        return button(c, label, 0xFF4A1F26, DANGER, click);
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(STROKE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
        return v;
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }

    public static View flexibleSpace(Context c, int widthDp) {
        View v = new View(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, widthDp), 1);
        v.setLayoutParams(lp);
        return v;
    }

    public static View swatch(Context c, int color, int sizeDp) {
        View v = new View(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp));
        v.setLayoutParams(lp);
        v.setBackground(roundedStroke(c, color, sizeDp / 2f, STROKE, 1));
        return v;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpWeight(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    public static LinearLayout.LayoutParams lpMatch() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams lpMatchWeight(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
    }

    public static LinearLayout topBar(Activity a, String title, boolean showBack) {
        LinearLayout bar = row(a);
        bar.setPadding(dp(a, 12), dp(a, 14), dp(a, 12), dp(a, 8));
        if (showBack) {
            TextView back = text(a, "‹", 32f, TEXT, false);
            back.setGravity(Gravity.CENTER);
            back.setContentDescription("Voltar");
            back.setPadding(dp(a, 10), 0, dp(a, 14), dp(a, 4));
            back.setOnClickListener(v -> a.finish());
            bar.addView(back);
        } else {
            View gap = new View(a);
            gap.setLayoutParams(lp(dp(a, 8), 1));
            bar.addView(gap);
        }
        TextView heading = heading(a, title);
        heading.setLayoutParams(lpWeight(1f));
        bar.addView(heading);
        return bar;
    }

    public static void applyTheme(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        }
        View decor = w.getDecorView();
        decor.setBackgroundColor(BG);
    }

    public static void applyInsets(Activity a, View root) {
        root.setFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int left, top, right, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = bars.left; top = bars.top; right = bars.right; bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top, right, bottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    public static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }

    public static void infoDialog(Context c, String title, String message) {
        new AlertDialog.Builder(c, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    public static void confirm(Activity a, String title, String message, String positive, Runnable onYes) {
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(positive, (d, w) -> onYes.run())
                .setNegativeButton("Cancelar", null)
                .show();
    }

    public static void confirmDiscard(Activity a, Runnable onDiscard) {
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Descartar alterações?")
                .setMessage("As alturas editadas não foram salvas.")
                .setPositiveButton("Descartar", (d, w) -> onDiscard.run())
                .setNegativeButton("Continuar editando", null)
                .show();
    }
}
