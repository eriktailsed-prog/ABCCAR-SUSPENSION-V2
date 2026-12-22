package br.eriktails.abccar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import br.eriktails.abccar.R;
import br.eriktails.abccar.core.ColorLight;

/**
 * Local illustration helpers for the lighting screen. The preview only
 * renders persisted/draft colors in the UI; it never sends anything over BLE.
 */
public final class LightUi {

    private LightUi() {
    }

    /**
     * Approximate ABCCAR control illustration with yellow/selected-color glow
     * spots over the upper (backlight) and lower (special commands) buttons.
     */
    public static final class LightingPreviewView extends FrameLayout {
        private static final float[][] BG_GLOWS = {
                {0.400f, 0.290f}, {0.510f, 0.280f}, {0.620f, 0.280f},
                {0.375f, 0.480f}, {0.490f, 0.480f}, {0.600f, 0.480f}
        };
        private static final float[][] SPECIAL_GLOWS = {
                {0.350f, 0.700f}, {0.465f, 0.700f}, {0.585f, 0.700f}
        };
        private static final float ILLUSTRATION_ASPECT = 715f / 934f;

        private final ImageView image;
        private final View[] bgGlowViews = new View[BG_GLOWS.length];
        private final View[] specialGlowViews = new View[SPECIAL_GLOWS.length];
        private final int glowSize;

        public LightingPreviewView(Context context) {
            super(context);
            setBackgroundColor(0xFF000000);
            glowSize = SportUi.dp(context, 30);

            image = new ImageView(context);
            image.setImageResource(R.drawable.lighting_control);
            image.setScaleType(ImageView.ScaleType.FIT_XY);
            image.setContentDescription("Controle ABCCAR ilustrativo, com áreas 1 e 2 destacadas");
            addView(image);

            for (int i = 0; i < bgGlowViews.length; i++) {
                bgGlowViews[i] = createGlowView(context);
                addView(bgGlowViews[i]);
            }
            for (int i = 0; i < specialGlowViews.length; i++) {
                specialGlowViews[i] = createGlowView(context);
                addView(specialGlowViews[i]);
            }
            setColors(ColorLight.Colors.BLACK, ColorLight.Colors.BLACK);
        }

        private static View createGlowView(Context context) {
            View view = new View(context);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            return view;
        }

        public void setColors(ColorLight.Colors backlight, ColorLight.Colors special) {
            applyGroup(bgGlowViews, backlight);
            applyGroup(specialGlowViews, special);
        }

        private void applyGroup(View[] views, ColorLight.Colors color) {
            boolean visible = color != null && color != ColorLight.Colors.BLACK;
            for (View view : views) {
                view.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
                if (visible) view.setBackground(glowDrawable(color));
            }
        }

        private GradientDrawable glowDrawable(ColorLight.Colors color) {
            int argb = color.uiColor() | 0xFF000000;
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            int cr = Math.min(255, Math.round(r + (255 - r) * 0.18f));
            int cg = Math.min(255, Math.round(g + (255 - g) * 0.18f));
            int cb = Math.min(255, Math.round(b + (255 - b) * 0.18f));
            GradientDrawable d = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.argb(235, cr, cg, cb), Color.argb(120, r, g, b), Color.argb(0, r, g, b)});
            d.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            d.setGradientCenter(0.5f, 0.5f);
            d.setGradientRadius(glowSize / 2f);
            d.setShape(GradientDrawable.OVAL);
            return d;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            if (width <= 0) width = SportUi.dp(getContext(), 340);
            int height = Math.round(width * ILLUSTRATION_ASPECT);
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left;
            int height = bottom - top;
            image.layout(0, 0, width, height);
            layoutGlows(bgGlowViews, BG_GLOWS, width, height);
            layoutGlows(specialGlowViews, SPECIAL_GLOWS, width, height);
        }

        private void layoutGlows(View[] views, float[][] positions, int width, int height) {
            for (int i = 0; i < views.length; i++) {
                int cx = Math.round(positions[i][0] * width);
                int cy = Math.round(positions[i][1] * height);
                int half = glowSize / 2;
                int l = Math.max(0, Math.min(width - glowSize, cx - half));
                int t = Math.max(0, Math.min(height - glowSize, cy - half));
                views[i].layout(l, t, l + glowSize, t + glowSize);
            }
        }
    }

    /** Circular color swatch; black means "Sem cor" and is drawn as a slashed circle. */
    public static final class ColorSwatchView extends View {
        private ColorLight.Colors color = ColorLight.Colors.BLACK;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public ColorSwatchView(Context context) {
            super(context);
        }

        public void setColor(ColorLight.Colors value) {
            color = value == null ? ColorLight.Colors.BLACK : value;
            invalidate();
        }

        public ColorLight.Colors getColor() {
            return color;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;
            float stroke = Math.max(1f, SportUi.dp(getContext(), 1.5f));
            float pad = stroke / 2f;
            float cx = width / 2f;
            float cy = height / 2f;
            float radius = Math.min(width, height) / 2f - pad;
            if (radius <= 0f) return;

            boolean noColor = color == null || color == ColorLight.Colors.BLACK;
            if (noColor) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setColor(0xFF979797);
                canvas.drawCircle(cx, cy, radius, paint);
                float d = (float) (radius * 0.7071f);
                canvas.drawLine(cx - d, cy + d, cx + d, cy - d, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color.uiColor());
                canvas.drawCircle(cx, cy, radius, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setColor(0xFFB0B0B0);
                canvas.drawCircle(cx, cy, radius, paint);
            }
        }
    }

    /** Contrasting check color for the selected palette swatch. */
    public static int checkColorFor(ColorLight.Colors color) {
        if (color == null) return SportUi.ON_YELLOW;
        switch (color) {
            case RED:
            case BLUE:
            case MAGENTA:
            case BLACK:
                return 0xFFFFFFFF;
            case GREEN:
            case YELLOW:
            case CYAN:
            case WHITE:
            default:
                return 0xFF0B1118;
        }
    }
}
