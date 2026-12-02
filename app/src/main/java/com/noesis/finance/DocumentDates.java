package com.noesis.finance;

import java.time.*;
import java.util.*;
import java.util.regex.*;

/**
 * Receipt dates are document observations, never a selected email-search period or today's guess.
 */
public final class DocumentDates {
  private static final Pattern NUMERIC =
      Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[./]\\d{1,2}[./](?:\\d{4}|\\d{2}))(?!\\d)");

  public static String detect(String text, List<String> issues) {
    Set<String> all = new LinkedHashSet<>(), preferred = new LinkedHashSet<>();
    for (String line : text.split("\\r?\\n")) {
      String lower = line.toLowerCase(Locale.ROOT);
      if (lower.matches(".*(due date|valid until|expiry|expires|rok pla|dospe|доспе|важи до).*"))
        continue;
      boolean labeled = lower.matches(".*(datum|датум|date|issued|vreme|време|transaction).*");
      Matcher dates = NUMERIC.matcher(line);
      while (dates.find())
        try {
          String value = dates.group();
          LocalDate day;
          if (value.contains("-")) day = LocalDate.parse(value);
          else {
            String[] p = value.split("[./]");
            int year = Integer.parseInt(p[2]);
            if (p[2].length() == 2) year += 2000;
            day = LocalDate.of(year, Integer.parseInt(p[1]), Integer.parseInt(p[0]));
          }
          if (!day.isAfter(LocalDate.now())) {
            all.add(day.toString());
            if (labeled) preferred.add(day.toString());
          }
        } catch (DateTimeException | NumberFormatException ignored) {
        }
    }
    Set<String> result = preferred.size() == 1 ? preferred : all;
    if (result.size() == 1) return result.iterator().next();
    issues.add(
        result.isEmpty()
            ? "Date not found; confirm the document date"
            : "Several document dates found; confirm the payment date");
    return "";
  }
}
