package br.eriktails.abccar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;

/**
 * Positions the top-view Peugeot 208 illustration and the four wheel height
 * cards around it. Purely visual: click handling stays on the child cards.
 */
public final class MemoryCarStage extends ViewGroup {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int selectedCorner;
    private int carWidth;
    private int carHeight;
    private int cardWidth;
    private int cardHeight;
    private int carLeft;
    private int carTop;

    public MemoryCarStage(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
    }

    public void setSelectedCorner(int index) {
        selectedCorner = Math.max(0, Math.min(3, index));
        invalidate();
    }

    private int dp(float value) {
        return Math.round(value * density);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (width <= 0) width = dp(292);

        carWidth = Math.max(dp(120), Math.min(dp(168), Math.round(width * 0.43f)));
        int availableCard = (width - carWidth) / 2;
        cardWidth = Math.max(dp(72), Math.min(dp(104), availableCard - dp(2)));
        carHeight = Math.round(carWidth * 760f / 350f);
        cardHeight = dp(88);
        int stageHeight = carHeight + dp(16);

        setMeasuredDimension(width, stageHeight);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (i == 0) {
                child.measure(MeasureSpec.makeMeasureSpec(carWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(carHeight, MeasureSpec.EXACTLY));
            } else {
                child.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(cardHeight, MeasureSpec.EXACTLY));
            }
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        carLeft = (width - carWidth) / 2;
        carTop = dp(8);

        if (getChildCount() > 0) {
            getChildAt(0).layout(carLeft, carTop, carLeft + carWidth, carTop + carHeight);
        }
        int topPad = dp(4);
        int bottomTop = height - cardHeight - dp(4);
        layoutCard(1, 0, topPad);
        layoutCard(2, width - cardWidth, topPad);
        layoutCard(3, 0, bottomTop);
        layoutCard(4, width - cardWidth, bottomTop);
    }

    private void layoutCard(int childIndex, int left, int top) {
        if (childIndex >= getChildCount()) return;
        getChildAt(childIndex).layout(left, top, left + cardWidth, top + cardHeight);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (getChildCount() < 5) return;
        float stroke = Math.max(1f, dp(1.5f));
        for (int corner = 0; corner < 4; corner++) {
            View card = getChildAt(corner + 1);
            boolean leftSide = corner == 0 || corner == 2;
            boolean front = corner < 2;
            float cardEdgeX = leftSide ? card.getRight() : card.getLeft();
            float cardCenterY = card.getTop() + card.getHeight() / 2f;
            float dotX = leftSide
                    ? carLeft + carWidth * 0.045f
                    : carLeft + carWidth * 0.955f;
            float dotY = front
                    ? carTop + carHeight * 0.255f
                    : carTop + carHeight * 0.795f;
            int color = corner == selectedCorner ? SportUi.YELLOW : 0xFFB8B8B8;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(color);
            canvas.drawLine(cardEdgeX, cardCenterY, dotX, dotY, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawCircle(dotX, dotY, dp(4.5f), paint);
        }
    }
}
