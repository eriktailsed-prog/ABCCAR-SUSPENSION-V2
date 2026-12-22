package br.eriktails.abccar.watch;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import br.eriktails.abccar.R;
import br.eriktails.abccar.watch.core.Command;

/**
 * Native round Wear OS face. It only draws and dispatches taps; connection,
 * feedback and command transport stay in MainActivity / WatchCommandRunner.
 */
final class WatchFaceView extends ViewGroup {

    interface Listener {
        void onCommand(Command command);
    }

    private final Listener listener;

    private final TextView connectionView;
    private final WatchBrandView brandView;
    private final TextView titleView;
    private final TextView[] memoryViews = new TextView[3];
    private final TextView downView;
    private final TextView hintView;
    private final TextView feedbackView;

    private WatchScreenSpec.Layout layout;

    WatchFaceView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setBackgroundColor(WatchScreenSpec.COLOR_BG);

        connectionView = new TextView(context);
        connectionView.setText(WatchScreenSpec.CONNECTION_FALLBACK);
        connectionView.setTextColor(WatchScreenSpec.COLOR_DISCONNECTED);
        connectionView.setTypeface(Typeface.DEFAULT_BOLD);
        connectionView.setGravity(Gravity.CENTER);
        connectionView.setSingleLine(true);
        connectionView.setEllipsize(TextUtils.TruncateAt.END);
        connectionView.setIncludeFontPadding(false);
        addView(connectionView);

        brandView = new WatchBrandView(context);
        addView(brandView);

        titleView = new TextView(context);
        titleView.setText(WatchScreenSpec.TITLE);
        titleView.setTextColor(WatchScreenSpec.COLOR_TITLE);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine(true);
        titleView.setIncludeFontPadding(false);
        addView(titleView);

        final Command[] memoryCommands = {
                Command.MEMORY_ONE, Command.MEMORY_TWO, Command.MEMORY_THREE
        };
        for (int i = 0; i < memoryViews.length; i++) {
            final Command command = memoryCommands[i];
            TextView button = new TextView(context);
            button.setText(WatchScreenSpec.MEMORY_LABELS[i]);
            button.setTextColor(WatchScreenSpec.COLOR_MEM_TEXT);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setGravity(Gravity.CENTER);
            button.setSingleLine(true);
            button.setIncludeFontPadding(false);
            button.setPadding(0, 0, 0, 0);
            button.setClickable(true);
            button.setFocusable(true);
            button.setContentDescription(WatchConfig.label(command));
            button.setOnClickListener(v -> {
                if (this.listener != null) this.listener.onCommand(command);
            });
            memoryViews[i] = button;
            addView(button);
        }

        downView = new TextView(context);
        downView.setText(WatchScreenSpec.DOWN_LABEL);
        downView.setTextColor(WatchScreenSpec.COLOR_DOWN_TEXT);
        downView.setTypeface(Typeface.DEFAULT_BOLD);
        downView.setGravity(Gravity.CENTER);
        downView.setSingleLine(true);
        downView.setIncludeFontPadding(false);
        downView.setPadding(0, 0, 0, 0);
        downView.setClickable(true);
        downView.setFocusable(true);
        downView.setContentDescription(WatchConfig.label(Command.FULL_DOWN));
        downView.setOnClickListener(v -> {
            if (this.listener != null) this.listener.onCommand(Command.FULL_DOWN);
        });
        addView(downView);

        hintView = new TextView(context);
        hintView.setText(WatchScreenSpec.HINT_TAP);
        hintView.setTextColor(WatchScreenSpec.COLOR_HINT);
        hintView.setGravity(Gravity.CENTER);
        hintView.setSingleLine(true);
        hintView.setIncludeFontPadding(false);
        addView(hintView);

        feedbackView = new TextView(context);
        feedbackView.setText(WatchScreenSpec.FEEDBACK_FALLBACK);
        feedbackView.setTextColor(WatchScreenSpec.COLOR_FEEDBACK_MUTED);
        feedbackView.setGravity(Gravity.CENTER);
        feedbackView.setSingleLine(true);
        feedbackView.setEllipsize(TextUtils.TruncateAt.END);
        feedbackView.setIncludeFontPadding(false);
        addView(feedbackView);
    }

    void setConnection(String text, int color) {
        if (connectionView == null) return;
        connectionView.setText(text == null || text.trim().isEmpty()
                ? WatchScreenSpec.CONNECTION_FALLBACK : text);
        connectionView.setTextColor(color);
    }

    void setFeedback(String text, int color) {
        if (feedbackView == null) return;
        feedbackView.setText(text == null || text.trim().isEmpty()
                ? WatchScreenSpec.FEEDBACK_FALLBACK : text);
        feedbackView.setTextColor(color);
    }

    private void applyMetrics(WatchScreenSpec.Layout next) {
        connectionView.setTextSize(TypedValue.COMPLEX_UNIT_PX, next.connectionText);
        brandView.applyMetrics(next);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, next.titleText);
        for (TextView button : memoryViews) {
            button.setTextSize(TypedValue.COMPLEX_UNIT_PX, next.memoryText);
            button.setBackground(memoryBackground(next));
        }
        downView.setTextSize(TypedValue.COMPLEX_UNIT_PX, next.downText);
        downView.setCompoundDrawablePadding(Math.round(next.downGap));
        Drawable icon = getContext().getDrawable(R.drawable.ic_watch_double_down);
        if (icon != null) {
            int iconSize = Math.round(next.downIcon);
            icon.setBounds(0, 0, iconSize, iconSize);
        }
        downView.setCompoundDrawables(icon, null, null, null);
        downView.setBackground(downBackground(next));
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_PX, next.hintText);
        feedbackView.setTextSize(TypedValue.COMPLEX_UNIT_PX, next.feedbackText);
    }

    private Drawable memoryBackground(WatchScreenSpec.Layout next) {
        GradientDrawable normal = oval(next, WatchScreenSpec.COLOR_MEM_TOP,
                WatchScreenSpec.COLOR_MEM_BOTTOM, next.memoryStroke, WatchScreenSpec.COLOR_MEM_BORDER);
        GradientDrawable activeOuter = oval(next, WatchScreenSpec.COLOR_MEM_ACTIVE_TOP,
                WatchScreenSpec.COLOR_MEM_ACTIVE_BOTTOM, next.memoryActiveStroke,
                WatchScreenSpec.COLOR_MEM_ACTIVE_BORDER);
        GradientDrawable activeInner = new GradientDrawable();
        activeInner.setShape(GradientDrawable.OVAL);
        activeInner.setColor(Color.TRANSPARENT);
        activeInner.setStroke(Math.max(1, Math.round(next.memoryActiveStroke * 0.55f)),
                WatchScreenSpec.COLOR_MEM_ACTIVE_BORDER);
        LayerDrawable active = new LayerDrawable(new Drawable[]{activeOuter, activeInner});
        int inset = Math.max(1, Math.round(next.memoryActiveStroke));
        active.setLayerInset(1, inset, inset, inset, inset);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, active);
        states.addState(new int[]{android.R.attr.state_focused}, active);
        states.addState(new int[]{}, normal);
        return states;
    }

    private GradientDrawable oval(WatchScreenSpec.Layout next, int topColor, int bottomColor,
                                  float strokeWidth, int strokeColor) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{topColor, bottomColor});
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(Math.max(1, Math.round(strokeWidth)), strokeColor);
        return d;
    }

    private Drawable downBackground(WatchScreenSpec.Layout next) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                pill(next, WatchScreenSpec.COLOR_DOWN_PRESSED));
        states.addState(new int[]{android.R.attr.state_focused},
                pill(next, WatchScreenSpec.COLOR_DOWN_PRESSED));
        states.addState(new int[]{}, pill(next, WatchScreenSpec.COLOR_DOWN_BG));
        return states;
    }

    private GradientDrawable pill(WatchScreenSpec.Layout next, int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(next.downRadius);
        d.setStroke(Math.max(1, Math.round(next.downStroke)), WatchScreenSpec.COLOR_DOWN_BORDER);
        return d;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        WatchScreenSpec.Layout next = WatchScreenSpec.compute(width, height);
        if (layout == null || layout.width != next.width || layout.height != next.height) {
            layout = next;
            applyMetrics(layout);
        }

        measureExact(connectionView, layout.connection);
        measureExact(brandView, layout.brand);
        measureExact(titleView, layout.title);
        measureExact(memoryViews[0], layout.memoryOne);
        measureExact(memoryViews[1], layout.memoryTwo);
        measureExact(memoryViews[2], layout.memoryThree);
        measureExact(downView, layout.down);
        measureExact(hintView, layout.hint);
        measureExact(feedbackView, layout.feedback);

        setMeasuredDimension(width, height);
    }

    private void measureExact(View child, WatchScreenSpec.Box box) {
        child.measure(
                MeasureSpec.makeMeasureSpec(Math.max(1, Math.round(box.width())), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(1, Math.round(box.height())), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (layout == null) return;
        place(connectionView, layout.connection);
        place(brandView, layout.brand);
        place(titleView, layout.title);
        place(memoryViews[0], layout.memoryOne);
        place(memoryViews[1], layout.memoryTwo);
        place(memoryViews[2], layout.memoryThree);
        place(downView, layout.down);
        place(hintView, layout.hint);
        place(feedbackView, layout.feedback);
    }

    private void place(View child, WatchScreenSpec.Box box) {
        child.layout(Math.round(box.left), Math.round(box.top),
                Math.round(box.right), Math.round(box.bottom));
    }
}
