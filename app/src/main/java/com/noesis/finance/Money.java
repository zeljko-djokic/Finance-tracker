package com.noesis.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Monetary boundary: all stored values are signed 64-bit minor units. */
public final class Money {
  private Money() {}

  public static long parse(String text) {
    String s = text.trim().replace("\u00a0", "").replace(" ", "");
    // Serbian 1.234,56 and English 1,234.56; a single separator is decimal.
    if (s.contains(",") && s.contains(".")) {
      s =
          s.lastIndexOf(',') > s.lastIndexOf('.')
              ? s.replace(".", "").replace(',', '.')
              : s.replace(",", "");
    } else s = s.replace(',', '.');
    if (!s.matches("[+-]?\\d+(\\.\\d{1,2})?"))
      throw new IllegalArgumentException("Use up to two decimals");
    long amount = new BigDecimal(s).movePointRight(2).longValueExact();
    if (amount > 100_000_000_000_00L || amount < -100_000_000_000_00L)
      throw new IllegalArgumentException("Amount too large");
    return amount;
  }

  public static String decimal(long amount) {
    return BigDecimal.valueOf(amount, 2).toPlainString();
  }

  public static String format(long amount, String currency) {
    return String.format(Locale.GERMANY, "%,.2f %s", BigDecimal.valueOf(amount, 2), currency);
  }

  public static long convert(long minor, BigDecimal targetPerSource) {
    if (targetPerSource.signum() <= 0) throw new IllegalArgumentException("Rate must be positive");
    return BigDecimal.valueOf(minor)
        .multiply(targetPerSource)
        .setScale(0, RoundingMode.HALF_EVEN)
        .longValueExact();
  }

  public static long lessonPrice(long hourlyRate, int minutes, int count, int discountPercent) {
    if (hourlyRate < 0
        || minutes <= 0
        || count <= 0
        || discountPercent < 0
        || discountPercent > 100) throw new IllegalArgumentException();
    return BigDecimal.valueOf(hourlyRate)
        .multiply(BigDecimal.valueOf(minutes))
        .multiply(BigDecimal.valueOf(count))
        .multiply(BigDecimal.valueOf(100 - discountPercent))
        .divide(BigDecimal.valueOf(6000), 0, RoundingMode.HALF_EVEN)
        .longValueExact();
  }
}
