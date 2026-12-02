package com.noesis.finance;

import java.time.*;
import java.util.*;
import org.json.*;

/** Exact recorded amounts for charts; only rendering converts values to pixel ratios. */
public final class DashboardData {
  public final YearMonth[] months = new YearMonth[6];
  public final long[] income = new long[6], spending = new long[6];
  public final Map<String, Long> incomeSources = new LinkedHashMap<>();
  public final Map<String, Long> categories;
  public final long savings, allocated;

  public DashboardData(Ledger ledger, String currency, YearMonth month) throws JSONException {
    for (int i = 0; i < 6; i++) {
      months[i] = month.minusMonths(5 - i);
      income[i] = ledger.flow(currency, "Income", months[i]);
      spending[i] =
          Planning.spending(
              ledger, currency, months[i].atDay(1), months[i].atEndOfMonth(), null, null);
    }
    categories = Planning.breakdown(ledger, currency, month.atDay(1), month.atEndOfMonth(), false);
    savings = Planning.savingsBalance(ledger, currency);
    long total = 0;
    JSONArray goals = ledger.data.getJSONArray("goals");
    for (int i = 0; i < goals.length(); i++) {
      JSONObject g = goals.getJSONObject(i);
      if (currency.equals(g.getString("currency")))
        total = Math.addExact(total, g.getLong("allocated"));
    }
    allocated = total;
    for (int i = 0; i < ledger.transactions().length(); i++) {
      JSONObject t = ledger.transactions().getJSONObject(i);
      if (!currency.equals(t.getString("currency"))
          || !"Income".equals(t.getString("type"))
          || !YearMonth.from(LocalDate.parse(t.getString("date"))).equals(month)) continue;
      String source = t.optString("merchant").trim();
      if (source.isEmpty()) source = t.optString("category", "Other income");
      incomeSources.put(
          source, Math.addExact(incomeSources.getOrDefault(source, 0L), t.getLong("amount")));
    }
  }
}
