package com.noesis.finance;

import java.math.BigInteger;
import java.time.*;
import java.util.*;
import org.json.*;

/** Deterministic, persistent threshold crossing and rearming rules. No Android dependency. */
public final class BudgetPolicy {
  public static final class Signal {
    public final String key, currency, category;
    public final Planning.BudgetStatus status;

    Signal(String k, String c, String name, Planning.BudgetStatus s) {
      key = k;
      currency = c;
      category = name;
      status = s;
    }
  }

  public static List<Signal> evaluate(Ledger ledger, LocalDate today, LocalTime time)
      throws JSONException {
    List<Signal> signals = new ArrayList<>();
    JSONObject prefs = ledger.data.optJSONObject("preferences");
    if (prefs == null || !prefs.optBoolean("budgetNotifications")) return signals;
    int start = prefs.optInt("quietStart", 22),
        end = prefs.optInt("quietEnd", 8),
        hour = time.getHour();
    if (start != end && (start < end ? hour >= start && hour < end : hour >= start || hour < end))
      return signals;
    JSONObject states = ledger.data.getJSONObject("notificationState");
    YearMonth month = YearMonth.from(today);
    for (String currency : new String[] {"RSD", "EUR"}) {
      if (!ledger.complete(currency, today)) continue;
      JSONObject budget = Planning.budget(ledger, currency, month);
      if (budget == null) continue;
      Iterator<String> categories = budget.getJSONObject("limits").keys();
      while (categories.hasNext()) {
        String category = categories.next();
        Planning.BudgetStatus state = Planning.status(ledger, currency, month, category, today);
        String key = currency + ":" + month + ":" + category;
        int previous = states.optInt(key);
        if (state.state.equals("Disabled")
            || state.spent <= 0
            || state.limit > 0
                && BigInteger.valueOf(state.spent)
                        .multiply(BigInteger.valueOf(100))
                        .compareTo(
                            BigInteger.valueOf(state.limit)
                                .multiply(BigInteger.valueOf(Math.min(80, state.warning))))
                    < 0) {
          states.put(key, 0);
          continue;
        }
        if (state.level > previous) {
          states.put(key, state.level);
          signals.add(new Signal(key, currency, category, state));
        }
      }
    }
    return signals;
  }
}
