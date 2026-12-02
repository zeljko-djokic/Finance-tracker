package com.noesis.finance;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Decorative retry affordance. Android's system prompt performs all authentication. */
public final class FingerprintView extends View {
  private final int color;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF oval = new RectF();
  private final Path path = new Path();

  public FingerprintView(Context context) {
    this(context, new DesignTokens(context).teal);
  }

  public FingerprintView(Context context, int color) {
    super(context);
    this.color = color;
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    float scale = Math.min(getWidth(), getHeight()) / 100f;
    canvas.save();
    canvas.translate((getWidth() - 100 * scale) / 2, (getHeight() - 100 * scale) / 2);
    canvas.scale(scale, scale);
    p.setStyle(Paint.Style.FILL);
    p.setColor(color);
    p.setAlpha(24);
    canvas.drawCircle(50, 50, 48, p);
    p.setAlpha(255);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(2.7f);
    p.setStrokeCap(Paint.Cap.ROUND);
    for (int i = 0; i < 5; i++) {
      float inset = i * 6;
      oval.set(20 + inset, 19 + inset, 80 - inset, 81 - inset);
      canvas.drawArc(oval, 195, 300, false, p);
    }
    path.reset();
    path.moveTo(50, 45);
    path.cubicTo(43, 45, 46, 64, 36, 75);
    canvas.drawPath(path, p);
    path.reset();
    path.moveTo(55, 51);
    path.cubicTo(57, 64, 51, 76, 47, 82);
    canvas.drawPath(path, p);
    path.reset();
    path.moveTo(32, 49);
    path.cubicTo(33, 62, 29, 68, 26, 71);
    canvas.drawPath(path, p);
    canvas.restore();
  }
}
