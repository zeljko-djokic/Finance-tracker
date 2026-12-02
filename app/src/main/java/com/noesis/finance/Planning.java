package com.noesis.finance;

import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.json.*;

/** Exact budget, analytics and savings calculations. No Android, network or AI dependency. */
public final class Planning {
  private Planning() {}

  public static final String OVERALL = "*";

  public static JSONObject budget(Ledger l, String currency, YearMonth month) throws JSONException {
    return l.data.getJSONObject("budgets").optJSONObject(currency + ":" + month);
  }

  public static void setBudget(
      Ledger l,
      String currency,
      YearMonth month,
      String category,
      long limit,
      boolean enabled,
      int warning)
      throws JSONException {
    if (limit < 0 || warning < 1 || warning > 99)
      throw new IllegalArgumentException(
          "Use a nonnegative limit and a warning between 1 and 99 percent");
    String key = currency + ":" + month;
    JSONObject budgets = l.data.getJSONObject("budgets");
    JSONObject b = budgets.optJSONObject(key);
    if (b == null) {
      b = new JSONObject().put("limits", new JSONObject());
      budgets.put(key, b);
    }
    b.getJSONObject("limits")
        .put(
            category,
            new JSONObject().put("limit", limit).put("enabled", enabled).put("warning", warning));
  }

  public static JSONObject limit(Ledger l, String currency, YearMonth month, String category)
      throws JSONException {
    JSONObject b = budget(l, currency, month);
    return b == null ? null : b.getJSONObject("limits").optJSONObject(category);
  }

  public static long spending(
      Ledger l, String currency, LocalDate from, LocalDate to, String category, String merchant)
      throws JSONException {
    long total = 0;
    for (int i = 0; i < l.transactions().length(); i++) {
      JSONObject t = l.transactions().getJSONObject(i);
      LocalDate date = LocalDate.parse(t.getString("date"));
      if (!currency.equals(t.getString("currency")) || date.isBefore(from) || date.isAfter(to))
        continue;
      if (category != null && !category.equals(t.getString("category"))) continue;
      if (merchant != null && !merchant.equals(t.getString("merchant"))) continue;
      String kind = t.getString("type");
      if (kind.equals("Expense")) total = Math.addExact(total, t.getLong("amount"));
      else if (kind.equals("Refund") || kind.equals("Reimbursement"))
        total = Math.subtractExact(total, t.getLong("amount"));
    }
    return total;
  }

  public static Map<String, Long> breakdown(
      Ledger l, String currency, LocalDate from, LocalDate to, boolean merchants)
      throws JSONException {
    Map<String, Long> result = new HashMap<>();
    for (int i = 0; i < l.transactions().length(); i++) {
      JSONObject t = l.transactions().getJSONObject(i);
      LocalDate date = LocalDate.parse(t.getString("date"));
      if (!currency.equals(t.getString("currency")) || date.isBefore(from) || date.isAfter(to))
        continue;
      String type = t.getString("type");
      if (!Arrays.asList("Expense", "Refund", "Reimbursement").contains(type)) continue;
      String key = t.getString(merchants ? "merchant" : "category");
      long value =
          type.equals("Expense") ? t.getLong("amount") : Math.negateExact(t.getLong("amount"));
      result.put(key, Math.addExact(result.getOrDefault(key, 0L), value));
    }
    List<Map.Entry<String, Long>> ordered = new ArrayList<>(result.entrySet());
    ordered.sort(
        Map.Entry.<String, Long>comparingByValue()
            .reversed()
            .thenComparing(Map.Entry.comparingByKey()));
    Map<String, Long> out = new LinkedHashMap<>();
    for (Map.Entry<String, Long> row : ordered) out.put(row.getKey(), row.getValue());
    return out;
  }

  public static final class BudgetStatus {
    public final long spent, limit, remaining;
    public final String state;
    public final int level, warning;

    BudgetStatus(long spent, long limit, String state, int level, int warning) {
      this.spent = spent;
      this.limit = limit;
      this.remaining = Math.subtractExact(limit, spent);
      this.state = state;
      this.level = level;
      this.warning = warning;
    }

    public int progress() {
      if (limit == 0) return spent > 0 ? 100 : 0;
      return BigInteger.valueOf(Math.max(0, spent))
          .multiply(BigInteger.valueOf(100))
          .divide(BigInteger.valueOf(limit))
          .min(BigInteger.valueOf(100))
          .intValue();
    }
  }

  public static BudgetStatus status(
      Ledger l, String currency, YearMonth month, String category, LocalDate today)
      throws JSONException {
    long spent =
        spending(
            l,
            currency,
            month.atDay(1),
            month.atEndOfMonth(),
            OVERALL.equals(category) ? null : category,
            null);
    JSONObject config = limit(l, currency, month, category);
    if (config == null) return new BudgetStatus(spent, 0, "Not set", 0, 90);
    long cap = config.getLong("limit");
    int warning = config.getInt("warning");
    if (!config.getBoolean("enabled")) return new BudgetStatus(spent, cap, "Disabled", 0, warning);
    int level =
        spent > cap
            ? 2
            : spent == cap
                ? 2
                : BigInteger.valueOf(spent)
                            .multiply(BigInteger.valueOf(100))
                            .compareTo(
                                BigInteger.valueOf(cap).multiply(BigInteger.valueOf(warning)))
                        >= 0
                    ? 1
                    : 0;
    String state =
        spent > cap
            ? "Over budget"
            : spent == cap ? "Exhausted" : level == 1 ? "Approaching limit" : "Within budget";
    if (!l.complete(currency, today)) state = "Insufficient data";
    return new BudgetStatus(spent, cap, state, level, warning);
  }

  public static long monthEndProjection(long spent, YearMonth month, LocalDate today) {
    if (!YearMonth.from(today).equals(month))
      throw new IllegalArgumentException("Projection is only available for the current month");
    return BigDecimal.valueOf(spent)
        .multiply(BigDecimal.valueOf(month.lengthOfMonth()))
        .divide(BigDecimal.valueOf(today.getDayOfMonth()), 0, RoundingMode.HALF_EVEN)
        .longValueExact();
  }

  public static long savingsBalance(Ledger l, String currency) throws JSONException {
    long total = 0;
    for (int i = 0; i < l.accounts().length(); i++) {
      JSONObject a = l.accounts().getJSONObject(i);
      if (currency.equals(a.getString("currency")) && "Savings".equals(a.getString("kind")))
        total = Math.addExact(total, Math.max(0, l.accountBalance(a.getString("id"))));
    }
    return total;
  }

  public static long allocated(Ledger l, String account) throws JSONException {
    long n = 0;
    JSONArray goals = l.data.getJSONArray("goals");
    for (int i = 0; i < goals.length(); i++) {
      JSONObject g = goals.getJSONObject(i);
      if (account == null || account.equals(g.getString("account")))
        n = Math.addExact(n, g.getLong("allocated"));
    }
    return n;
  }

  public static JSONObject goal(Ledger l, String id) throws JSONException {
    JSONArray goals = l.data.getJSONArray("goals");
    for (int i = 0; i < goals.length(); i++)
      if (id.equals(goals.getJSONObject(i).getString("id"))) return goals.getJSONObject(i);
    throw new IllegalArgumentException("Unknown goal");
  }

  public static void putGoal(
      Ledger l,
      String id,
      String name,
      String account,
      long target,
      long amount,
      String deadline,
      int priority)
      throws JSONException {
    JSONObject source = l.account(account);
    if (!"Savings".equals(source.getString("kind")))
      throw new IllegalArgumentException("Link a real savings account");
    if (name.trim().isEmpty() || target <= 0 || amount < 0 || priority < 1 || priority > 5)
      throw new IllegalArgumentException(
          "Enter a name, positive target and nonnegative allocation");
    if (!deadline.isEmpty()) LocalDate.parse(deadline);
    JSONObject g;
    if (id == null) {
      g = new JSONObject().put("id", UUID.randomUUID().toString()).put("history", new JSONArray());
      l.data.getJSONArray("goals").put(g);
    } else g = goal(l, id);
    long old = g.optLong("allocated");
    String oldAccount = g.optString("account");
    g.put("name", name.trim())
        .put("account", account)
        .put("currency", source.getString("currency"))
        .put("target", target)
        .put("allocated", amount)
        .put("deadline", deadline)
        .put("priority", priority);
    if (old != amount || !oldAccount.equals(account))
      g.getJSONArray("history")
          .put(
              new JSONObject()
                  .put("date", LocalDate.now().toString())
                  .put("before", old)
                  .put("after", amount)
                  .put("account", account));
    validate(l);
  }

  public static long requiredMonthly(JSONObject goal, LocalDate today) throws JSONException {
    long remaining =
        Math.max(0, Math.subtractExact(goal.getLong("target"), goal.getLong("allocated")));
    String deadline = goal.optString("deadline");
    if (deadline.isEmpty()) throw new IllegalArgumentException("Set a deadline first");
    long months =
        Math.max(
            1,
            ChronoUnit.MONTHS.between(
                    YearMonth.from(today), YearMonth.from(LocalDate.parse(deadline)))
                + 1);
    return BigDecimal.valueOf(remaining)
        .divide(BigDecimal.valueOf(months), 0, RoundingMode.CEILING)
        .longValueExact();
  }

  public static void validate(Ledger l) throws JSONException {
    JSONObject budgets = l.data.getJSONObject("budgets");
    Iterator<String> keys = budgets.keys();
    while (keys.hasNext()) {
      String key = keys.next();
      if (!key.matches("(RSD|EUR):\\d{4}-\\d{2}"))
        throw new IllegalArgumentException("Invalid budget period");
      YearMonth.parse(key.substring(4));
      JSONObject limits = budgets.getJSONObject(key).getJSONObject("limits");
      Iterator<String> names = limits.keys();
      while (names.hasNext()) {
        JSONObject b = limits.getJSONObject(names.next());
        exact(b, "limit");
        long n = b.getLong("limit");
        if (n < 0 || n > 100_000_000_000_00L || b.getInt("warning") < 1 || b.getInt("warning") > 99)
          throw new IllegalArgumentException("Invalid budget limit");
        b.getBoolean("enabled");
      }
    }
    Set<String> ids = new HashSet<>();
    JSONArray goals = l.data.getJSONArray("goals");
    for (int i = 0; i < goals.length(); i++) {
      JSONObject g = goals.getJSONObject(i);
      if (!ids.add(g.getString("id")) || g.getString("name").trim().isEmpty())
        throw new IllegalArgumentException("Invalid goal");
      JSONObject a = l.account(g.getString("account"));
      if (!a.getString("kind").equals("Savings")
          || !a.getString("currency").equals(g.getString("currency")))
        throw new IllegalArgumentException("Goal currency/account mismatch");
      exact(g, "target");
      exact(g, "allocated");
      if (g.getLong("target") <= 0
          || g.getLong("allocated") < 0
          || g.getInt("priority") < 1
          || g.getInt("priority") > 5) throw new IllegalArgumentException("Invalid goal amounts");
      if (!g.getString("deadline").isEmpty()) LocalDate.parse(g.getString("deadline"));
      g.getJSONArray("history");
    }
    for (int i = 0; i < l.accounts().length(); i++) {
      JSONObject a = l.accounts().getJSONObject(i);
      if (allocated(l, a.getString("id")) > Math.max(0, l.accountBalance(a.getString("id"))))
        throw new IllegalArgumentException(
            "Goal allocations exceed this savings balance. Reduce allocations before withdrawing"
                + " funds.");
    }
  }

  private static void exact(JSONObject o, String k) throws JSONException {
    Object value = o.get(k);
    if (!(value instanceof Number))
      throw new IllegalArgumentException("Expected integer minor units");
    new BigDecimal(value.toString()).longValueExact();
  }
}
