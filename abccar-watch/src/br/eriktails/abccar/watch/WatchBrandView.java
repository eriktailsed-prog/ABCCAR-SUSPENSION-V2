package br.eriktails.abccar.watch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;

import br.eriktails.abccar.R;

/** Yellow ABCcar wordmark and leaf mark, drawn at the top of the round face. */
final class WatchBrandView extends View {

    private final Drawable mark;
    private final Paint wordPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

    private float markSize;
    private float gap;
    private float subGap;

    WatchBrandView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mark = context.getDrawable(R.drawable.ic_watch_brand_mark);
        wordPaint.setColor(WatchScreenSpec.COLOR_BRAND);
        wordPaint.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        wordPaint.setTextSkewX(-0.18f);
        wordPaint.setLetterSpacing(-0.055f);
        subPaint.setColor(WatchScreenSpec.COLOR_BRAND);
        subPaint.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        subPaint.setLetterSpacing(0.13f);
    }

    void applyMetrics(WatchScreenSpec.Layout layout) {
        markSize = layout.brandMark;
        gap = layout.brandGap;
        subGap = layout.brandSubGap;
        wordPaint.setTextSize(layout.brandWord);
        subPaint.setTextSize(layout.brandSub);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float wordWidth = wordPaint.measureText(WatchScreenSpec.BRAND_WORD);
        float subWidth = subPaint.measureText(WatchScreenSpec.BRAND_SUB);
        float columnWidth = Math.max(wordWidth, subWidth);
        float totalWidth = markSize + gap + columnWidth;
        float left = (getWidth() - totalWidth) / 2f;
        float centerY = getHeight() / 2f;

        if (mark != null) {
            int markLeft = Math.round(left);
            int markTop = Math.round(centerY - markSize / 2f);
            mark.setBounds(markLeft, markTop, Math.round(left + markSize), Math.round(centerY + markSize / 2f));
            mark.draw(canvas);
        }

        float wordLine = 0.9f * wordPaint.getTextSize();
        float subLine = 1.15f * subPaint.getTextSize();
        float blockHeight = wordLine + subGap + subLine;
        float blockTop = centerY - blockHeight / 2f;
        float columnLeft = left + markSize + gap;

        Paint.FontMetrics wordMetrics = wordPaint.getFontMetrics();
        float wordBaseline = blockTop + wordLine / 2f - (wordMetrics.ascent + wordMetrics.descent) / 2f;
        canvas.drawText(WatchScreenSpec.BRAND_WORD, columnLeft + columnWidth - wordWidth,
                wordBaseline, wordPaint);

        float subTop = blockTop + wordLine + subGap;
        Paint.FontMetrics subMetrics = subPaint.getFontMetrics();
        float subBaseline = subTop + subLine / 2f - (subMetrics.ascent + subMetrics.descent) / 2f;
        canvas.drawText(WatchScreenSpec.BRAND_SUB, columnLeft + columnWidth - subWidth,
                subBaseline, subPaint);
    }
}
