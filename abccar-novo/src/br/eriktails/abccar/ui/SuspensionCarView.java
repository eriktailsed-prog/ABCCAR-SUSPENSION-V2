package br.eriktails.abccar.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.PathInterpolator;

import br.eriktails.abccar.R;

/**
 * Native (Canvas) renderer for the approved suspension preview.
 *
 * <p>Layer order matches the SVG: fixed wheels/ground, moving body inside the
 * exact HTML matrix, then the original combined image that fades in at rest.
 * The body bitmap is never cropped again; its transparent arches reveal the
 * fixed wheels and the rear arch keeps the preview geometry.</p>
 */
public final class SuspensionCarView extends View {

    private static final float SOURCE_WIDTH = 851f;
    private static final float SOURCE_HEIGHT = 360f;

    private final Bitmap wheels;
    private final Bitmap body;
    private final Bitmap original;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint originalPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private final PathInterpolator bodyInterpolator = new PathInterpolator(
            SuspensionCarMath.BEZIER_X1, SuspensionCarMath.BEZIER_Y1,
            SuspensionCarMath.BEZIER_X2, SuspensionCarMath.BEZIER_Y2);
    private final PathInterpolator originalInterpolator = new PathInterpolator(
            0.25f, 0.1f, 0.25f, 1f);

    private int targetState = SuspensionCarMath.STATE_TUDO_BAIXO;
    private ValueAnimator bodyAnimator;
    private ValueAnimator originalAnimator;
    private final Runnable fadeInOriginal = new Runnable() {
        @Override
        public void run() {
            if (targetState == SuspensionCarMath.STATE_TUDO_BAIXO) {
                animateOriginalTo(1f);
            }
        }
    };

    private float currentAngle;
    private float currentTx;
    private float currentTy;
    private float originalAlpha = 1f;

    public SuspensionCarView(Context context) {
        super(context);
        wheels = BitmapFactory.decodeResource(getResources(), R.drawable.car_scene_wheels);
        body = BitmapFactory.decodeResource(getResources(), R.drawable.car_scene_body);
        original = BitmapFactory.decodeResource(getResources(), R.drawable.car_scene_original);
        setBackgroundColor(0xFF000000);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        updateContentDescription();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (width <= 0) {
            width = getSuggestedMinimumWidth();
        }
        int height = Math.round(width * SOURCE_HEIGHT / SOURCE_WIDTH);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(fadeInOriginal);
        if (bodyAnimator != null) {
            bodyAnimator.cancel();
            bodyAnimator = null;
        }
        if (originalAnimator != null) {
            originalAnimator.cancel();
            originalAnimator = null;
        }
    }

    public int getTargetState() {
        return targetState;
    }

    public float getOriginalAlpha() {
        return originalAlpha;
    }

    /**
     * Changes the illustrative visual state. The body starts from the
     * currently displayed matrix components, so quick consecutive selections
     * continue smoothly instead of jumping.
     */
    public void setState(int state, boolean animate) {
        if (state < 0 || state >= SuspensionCarMath.STATE_COUNT) return;
        targetState = state;
        SuspensionCarMath.Transform target = SuspensionCarMath.forState(state);
        updateContentDescription();
        removeCallbacks(fadeInOriginal);
        if (originalAnimator != null) {
            originalAnimator.cancel();
            originalAnimator = null;
        }
        if (bodyAnimator != null) {
            bodyAnimator.cancel();
            bodyAnimator = null;
        }

        if (!animate) {
            applyBodyFrame(target.angleRad, target.tx, target.ty);
            setOriginalAlphaImmediate(state == SuspensionCarMath.STATE_TUDO_BAIXO ? 1f : 0f);
            return;
        }

        final float startAngle = currentAngle;
        final float startTx = currentTx;
        final float startTy = currentTy;
        final float targetAngle = target.angleRad;
        final float targetTx = target.tx;
        final float targetTy = target.ty;
        bodyAnimator = ValueAnimator.ofFloat(0f, 1f);
        bodyAnimator.setDuration(SuspensionCarMath.DURATION_MS);
        bodyAnimator.setInterpolator(bodyInterpolator);
        bodyAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = (Float) animation.getAnimatedValue();
                applyBodyFrame(
                        startAngle + (targetAngle - startAngle) * t,
                        startTx + (targetTx - startTx) * t,
                        startTy + (targetTy - startTy) * t);
            }
        });
        bodyAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (targetState == state) {
                    applyBodyFrame(targetAngle, targetTx, targetTy);
                }
            }
        });
        bodyAnimator.start();

        if (state != SuspensionCarMath.STATE_TUDO_BAIXO) {
            animateOriginalTo(0f);
        } else {
            postDelayed(fadeInOriginal, SuspensionCarMath.ORIGINAL_FADE_IN_DELAY_MS);
        }
    }

    private void applyBodyFrame(float angleRad, float tx, float ty) {
        currentAngle = angleRad;
        currentTx = tx;
        currentTy = ty;
        invalidate();
    }

    private void setOriginalAlphaImmediate(float alpha) {
        originalAlpha = alpha;
        originalPaint.setAlpha(Math.round(alpha * 255f));
        invalidate();
    }

    private void animateOriginalTo(final float targetAlpha) {
        if (originalAnimator != null) {
            originalAnimator.cancel();
            originalAnimator = null;
        }
        final float startAlpha = originalAlpha;
        if (startAlpha == targetAlpha) {
            setOriginalAlphaImmediate(targetAlpha);
            return;
        }
        originalAnimator = ValueAnimator.ofFloat(0f, 1f);
        originalAnimator.setDuration(SuspensionCarMath.ORIGINAL_FADE_MS);
        originalAnimator.setInterpolator(originalInterpolator);
        originalAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = (Float) animation.getAnimatedValue();
                setOriginalAlphaImmediate(startAlpha + (targetAlpha - startAlpha) * t);
            }
        });
        originalAnimator.start();
    }

    private void updateContentDescription() {
        float front = SuspensionCarMath.frontCm(targetState);
        float rear = SuspensionCarMath.rearCm(targetState);
        String prefix = targetState == SuspensionCarMath.STATE_TUDO_BAIXO
                ? "Tudo baixo"
                : "Memória " + targetState;
        setContentDescription("Ilustração visual do Peugeot 208 prata (não é telemetria): "
                + prefix + ", dianteira " + formatCm(front) + " centímetros, traseira "
                + formatCm(rear) + " centímetros.");
    }

    private static String formatCm(float value) {
        if (value == Math.round(value)) {
            return String.valueOf(Math.round(value));
        }
        return String.valueOf(value);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        float scale = width / SOURCE_WIDTH;

        canvas.save();
        canvas.clipRect(0, 0, width, height);
        canvas.save();
        canvas.scale(scale, scale);
        canvas.drawBitmap(wheels, 0f, 0f, bitmapPaint);
        canvas.restore();

        // SVG matrix(cos, sin, -sin, cos, tx, ty) == translate(tx,ty) rotate(angle) in device px,
        // followed by the uniform view scale (851x360 source scene).
        canvas.save();
        canvas.translate(currentTx * scale, currentTy * scale);
        canvas.rotate((float) Math.toDegrees(currentAngle));
        canvas.scale(scale, scale);
        canvas.drawBitmap(body, 0f, 0f, bitmapPaint);
        canvas.restore();

        if (originalAlpha > 0f) {
            originalPaint.setAlpha(Math.round(originalAlpha * 255f));
            canvas.save();
            canvas.scale(scale, scale);
            canvas.drawBitmap(original, 0f, 0f, originalPaint);
            canvas.restore();
        }
        canvas.restore();
    }
}
