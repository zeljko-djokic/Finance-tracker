package com.noesis.finance;

import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Conservative text observations. A receipt/invoice/payslip is never posted automatically. */
public final class ReceiptParser {
  public static final class Draft {
    public String merchant = "", date = "", currency = "", kind = "Receipt";
    public Long total;
    public final List<String> issues = new ArrayList<>();

    public JSONObject json() throws JSONException {
      return new JSONObject()
          .put("merchant", merchant)
          .put("date", date)
          .put("currency", currency)
          .put("kind", kind)
          .put("total", total == null ? JSONObject.NULL : total)
          .put("issues", new JSONArray(issues));
    }
  }

  private static final Pattern AMOUNT =
      Pattern.compile("(?<![\\d.,])(?:\\d{1,3}(?:[. ,]\\d{3})+|\\d+)[.,]\\d{2}(?!\\d)");

  public static Draft parse(String text, String defaultCurrency) {
    if (text.length() > 200_000) throw new IllegalArgumentException("Document text too long");
    Draft draft = new Draft();
    String normalized = text.toLowerCase(Locale.ROOT);
    if (normalized.matches(
        "(?s).*(platni list|obračun zarad|obracun zarad|платни лист|обрачун"
            + " зарад|payslip|payroll).*")) draft.kind = "Payslip";
    else if (normalized.matches(
        "(?s).*(izvod po|bank statement|izvod računa|izvod racuna|извод).*"))
      draft.kind = "Bank statement";
    else if (normalized.matches("(?s).*(faktura|фактура|invoice).*")
        && !normalized.matches("(?s).*(paid|plaćeno|placeno|плаћено).*"))
      draft.kind = "Unpaid invoice";
    draft.currency =
        normalized.matches("(?s).*(\\beur\\b|€).*")
            ? "EUR"
            : normalized.matches("(?s).*(\\brsd\\b|дин|dinara|dinar).*") ? "RSD" : defaultCurrency;
    if (!normalized.contains("rsd")
        && !normalized.contains("eur")
        && !normalized.contains("€")
        && !normalized.contains("дин")
        && !normalized.contains("din"))
      draft.issues.add("Currency assumed from the selected account; confirm it");
    List<Long> totals = new ArrayList<>();
    String[] lines = text.split("\\r?\\n");
    for (String line : lines) {
      String lower = line.toLowerCase(Locale.ROOT);
      if (draft.merchant.isEmpty()
          && line.trim().length() > 2
          && !lower.matches(
              ".*(receipt|račun|racun|računa|фискални|fiskalni|invoice|datum|date|pib|http).*"))
        draft.merchant = line.trim().substring(0, Math.min(120, line.trim().length()));
      boolean total =
          lower.matches(
              ".*(ukupno|за уплату|za uplatu|za plaćanje|za placanje|total payable|grand"
                  + " total|amount paid|total|укупно).*");
      boolean other =
          lower.matches(
              ".*(subtotal|sub total|porez|порез|pdv|tax|change|kusur|кусур|popust|discount).*");
      if (total && !other) {
        // OCR may insert horizontal whitespace after the decimal separator. Normalize
        // only an exact two-digit fractional part; never join lines or infer digits.
        String amountLine = line.replaceAll("(?<=\\d)([.,])[ \\t\\u00a0]+(?=\\d{2}(?!\\d))", "$1");
        Matcher values = AMOUNT.matcher(amountLine);
        Long last = null;
        while (values.find())
          try {
            long amount = Money.parse(values.group());
            if (amount >= 0) last = amount;
          } catch (IllegalArgumentException ignored) {
          }
        if (last != null && !totals.contains(last)) totals.add(last);
      }
    }
    if (totals.size() == 1) draft.total = totals.get(0);
    else
      draft.issues.add(
          totals.isEmpty()
              ? "Total payable was not found; enter it manually"
              : "Several totals were detected; choose the actual payable total");
    Matcher dates =
        Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[./]\\d{1,2}[./]\\d{4})\\b")
            .matcher(text);
    Set<String> days = new LinkedHashSet<>();
    while (dates.find())
      try {
        String value = dates.group();
        LocalDate date =
            value.contains("-")
                ? LocalDate.parse(value)
                : LocalDate.parse(
                    value.replace('/', '.'),
                    DateTimeFormatter.ofPattern("d.M.uuuu")
                        .withResolverStyle(ResolverStyle.STRICT));
        if (!date.isAfter(LocalDate.now())) days.add(date.toString());
      } catch (DateTimeException ignored) {
      }
    if (days.size() == 1) draft.date = days.iterator().next();
    else
      draft.issues.add(
          days.isEmpty()
              ? "Date was not found; enter it manually"
              : "Multiple dates found; confirm the transaction date");
    if (draft.merchant.isEmpty()) draft.issues.add("Merchant needs confirmation");
    if (!draft.kind.equals("Receipt")) {
      draft.total = null;
      draft.issues.add("This document is supporting evidence, not proof of a cash payment");
    }
    return draft;
  }
}
