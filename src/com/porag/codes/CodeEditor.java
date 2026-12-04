package com.porag.codes;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.widget.EditText;

/**
 * EditText with a line-number gutter and current-line highlight.
 * All drawing is done in view coordinates (canvas origin = view top-left),
 * compensating for the internal text scroll with getScrollY().
 */
public class CodeEditor extends EditText {

    private final Paint gutterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gutterBgPaint = new Paint();
    private final Paint currentLinePaint = new Paint();
    public boolean showLineNumbers = true;
    public Runnable onSelectionChangedCallback = null;
    private int gutterWidth = 0;

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        invalidate();
        if (onSelectionChangedCallback != null) onSelectionChangedCallback.run();
    }

    public CodeEditor(Context ctx) {
        super(ctx);
        gutterPaint.setTypeface(android.graphics.Typeface.MONOSPACE);
        gutterPaint.setTextAlign(Paint.Align.RIGHT);
        gutterBgPaint.setColor(0xFF0B0F14);
        currentLinePaint.setColor(0xFF1A2330);
    }

    public int computeGutterWidth() {
        int lines = Math.max(1, getLineCount());
        int digits = String.valueOf(lines).length();
        gutterPaint.setTextSize(getTextSize());
        return (int) (gutterPaint.measureText("9") * digits + getTextSize() * 1.0f);
    }

    public void refreshPadding() {
        gutterWidth = showLineNumbers ? computeGutterWidth() : 0;
        int left = gutterWidth + (int) (getTextSize() * 0.6f);
        if (getPaddingLeft() != left)
            setPadding(left, getPaddingTop(), (int) (getTextSize() * 0.8f), getPaddingBottom());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Layout layout = getLayout();
        if (layout != null && showLineNumbers) {
            int scrollY = getScrollY();
            int topPad = getTotalPaddingTop();
            int width = getWidth();
            int height = getHeight();
            int selLine = layout.getLineForOffset(getSelectionStart());
            // current-line highlight (view coordinates), under the text
            int clTop = layout.getLineTop(selLine) + topPad - scrollY;
            int clBottom = layout.getLineBottom(selLine) + topPad - scrollY;
            canvas.drawRect(0, clTop, width, clBottom, currentLinePaint);
        }
        super.onDraw(canvas);
        // gutter painted after the text so it stays on top when the text
        // scrolls horizontally underneath it
        if (layout != null && showLineNumbers) {
            int scrollY = getScrollY();
            int topPad = getTotalPaddingTop();
            int height = getHeight();
            int selLine = layout.getLineForOffset(getSelectionStart());
            canvas.drawRect(0, 0, gutterWidth, height, gutterBgPaint);
            gutterPaint.setColor(0xFF232E3D);
            canvas.drawRect(gutterWidth - 1, 0, gutterWidth, height, gutterPaint);
            gutterPaint.setTextSize(getTextSize() * 0.92f);
            int firstLine = layout.getLineForVertical(Math.max(0, scrollY));
            int lastLine = layout.getLineForVertical(scrollY + height);
            if (lastLine >= getLineCount()) lastLine = getLineCount() - 1;
            for (int ln = firstLine; ln <= lastLine; ln++) {
                int baseline = layout.getLineBaseline(ln) + topPad - scrollY;
                gutterPaint.setColor(ln == selLine ? 0xFFE6EDF3 : 0xFF5B6B7A);
                canvas.drawText(String.valueOf(ln + 1),
                        gutterWidth - getTextSize() * 0.45f, baseline, gutterPaint);
            }
        }
    }
}
