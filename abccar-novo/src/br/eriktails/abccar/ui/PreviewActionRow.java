package br.eriktails.abccar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

/**
 * Horizontal action row that draws the preview's slim vertical separators
 * between Auto / Tudo baixo / Pulso over the gaps.
 */
public final class PreviewActionRow extends LinearLayout {

    private final Paint separatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int separatorOffsetPx;

    public PreviewActionRow(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        separatorPaint.setColor(0xFF777777);
        separatorPaint.setStrokeWidth(Math.max(1f, context.getResources().getDisplayMetrics().density));
        // CSS: button+button::before { left:-.95cqw } with container width 384dp -> 3.65dp.
        separatorOffsetPx = Math.round(3.65f * context.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        for (int i = 1; i < getChildCount(); i++) {
            View previous = getChildAt(i - 1);
            View current = getChildAt(i);
            if (previous.getVisibility() != VISIBLE || current.getVisibility() != VISIBLE) continue;
            float x = current.getLeft() - separatorOffsetPx;
            float top = current.getTop() + current.getHeight() * 0.26f;
            float bottom = top + current.getHeight() * 0.48f;
            canvas.drawLine(x, top, x, bottom, separatorPaint);
        }
    }
}
