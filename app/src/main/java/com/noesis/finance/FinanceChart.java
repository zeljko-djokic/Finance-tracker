package com.noesis.finance;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.*;

/** Local native charts with native text legends supplied by the screen for accessibility. */
public final class FinanceChart extends View {
  public static final int[] COLORS = {
    0xff299e86, 0xffe37759, 0xff6179dc, 0xffce8c1d, 0xffae68b4, 0xff259ab0
  };
  private final boolean bars;
  private final long[] first, second;
  private final String[] labels;
  private final DesignTokens tokens;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF ring = new RectF();

  public FinanceChart(Context c) {
    this(c, new DesignTokens(c), new long[0], "Financial chart");
  }

  public FinanceChart(Context c, DesignTokens tokens, long[] values, String description) {
    super(c);
    this.tokens = tokens;
    bars = false;
    first = values.clone();
    second = null;
    labels = null;
    setContentDescription(description);
    setFocusable(true);
  }

  public FinanceChart(
      Context c,
      DesignTokens tokens,
      long[] income,
      long[] spending,
      String[] labels,
      String description) {
    super(c);
    this.tokens = tokens;
    bars = true;
    first = income.clone();
    second = spending.clone();
    this.labels = labels.clone();
    setContentDescription(description);
    setFocusable(true);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (bars) drawBars(canvas);
    else drawRing(canvas);
  }

  private void drawRing(Canvas c) {
    p.setStyle(Paint.Style.STROKE);
    float r = Math.min(getWidth(), getHeight()) * .34f, x = getWidth() / 2f, y = getHeight() / 2f;
    p.setStrokeWidth(r * .34f);
    p.setColor(tokens.border);
    c.drawCircle(x, y, r, p);
    double sum = 0;
    for (long n : first) if (n > 0) sum += n;
    if (sum <= 0) return;
    float angle = -90;
    ring.set(x - r, y - r, x + r, y + r);
    for (int i = 0; i < first.length; i++)
      if (first[i] > 0) {
        float sweep = (float) (first[i] / sum * 360);
        p.setColor(COLORS[i % COLORS.length]);
        c.drawArc(ring, angle, sweep, false, p);
        angle += sweep;
      }
  }

  private void drawBars(Canvas c) {
    p.setStyle(Paint.Style.FILL);
    float d = getResources().getDisplayMetrics().density;
    float top = 12 * d, bottom = getHeight() - 32 * d, left = 8 * d, right = getWidth() - 8 * d;
    double high = 1, low = 0;
    for (long n : first) {
      high = Math.max(high, n);
      low = Math.min(low, n);
    }
    for (long n : second) {
      high = Math.max(high, n);
      low = Math.min(low, n);
    }
    float range = bottom - top, zero = top + (float) (high / (high - low) * range);
    p.setStrokeWidth(d);
    p.setColor(tokens.border);
    c.drawLine(left, zero, right, zero, p);
    float cell = (right - left) / first.length, width = cell * .26f;
    for (int i = 0; i < first.length; i++) {
      for (int j = 0; j < 2; j++) {
        long value = j == 0 ? first[i] : second[i];
        float end = zero - (float) (value / (high - low) * range);
        p.setColor(COLORS[j]);
        float x = left + cell * i + cell * .18f + j * (width + 3 * d);
        c.drawRoundRect(x, Math.min(zero, end), x + width, Math.max(zero, end), 3 * d, 3 * d, p);
      }
      p.setColor(tokens.secondary);
      p.setTextAlign(Paint.Align.CENTER);
      p.setTextSize(10 * getResources().getDisplayMetrics().scaledDensity);
      c.drawText(labels[i], left + cell * (i + .5f), getHeight() - 8 * d, p);
    }
  }
}
