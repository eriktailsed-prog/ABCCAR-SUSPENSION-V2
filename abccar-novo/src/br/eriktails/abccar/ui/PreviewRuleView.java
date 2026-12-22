package br.eriktails.abccar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Thin rounded rule from the approved preview: grey on the sides with a
 * short yellow centre segment (CSS actions::before / actions::after).
 */
public final class PreviewRuleView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public PreviewRuleView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (paint.getShader() == null) {
            int grey = 0xFF777777;
            int transparent = 0x00FFFFFF;
            int yellow = 0xFFFFCE00;
            int[] colors = new int[]{
                    grey, grey, transparent, transparent, yellow, yellow,
                    transparent, transparent, grey, grey
            };
            float[] stops = new float[]{
                    0f, 0.454f, 0.4541f, 0.459f, 0.4591f, 0.541f,
                    0.5411f, 0.546f, 0.5461f, 1f
            };
            paint.setShader(new LinearGradient(0f, 0f, w, 0f, colors, stops, Shader.TileMode.CLAMP));
        }
        rect.set(0f, 0f, w, h);
        canvas.drawRoundRect(rect, h / 2f, h / 2f, paint);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        paint.setShader(null);
    }
}
