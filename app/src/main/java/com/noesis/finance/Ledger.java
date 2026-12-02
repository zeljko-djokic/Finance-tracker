package com.noesis.finance;

import java.time.*;
import java.util.*;
import org.json.*;

/** Single authoritative document; repository commits full validated snapshots atomically. */
public final class Ledger {
  public static final int SCHEMA = 2;
  public static final String[] TYPES = {
    "Expense",
    "Income",
    "Transfer",
    "Refund",
    "Reimbursement",
    "Savings transfer",
    "Opening balance",
    "Adjustment"
  };
  public final JSONObject data;

  public Ledger(JSONObject value) throws JSONException {
    data = value;
    if (data.optInt("schema") == 1) {
      data.put("budgets", new JSONObject())
          .put("goals", new JSONArray())
          .put("notificationState", new JSONObject())
          .put("mailAccounts", new JSONArray())
          .put("evidence", new JSONArray());
      boolean savings = false;
      for (int i = 0; i < data.getJSONArray("accounts").length(); i++)
        if ("Savings".equals(data.getJSONArray("accounts").getJSONObject(i).optString("kind")))
          savings = true;
      if (savings) {
        JSONObject s = data.getJSONObject("settings");
        for (String c : new String[] {"RSD", "EUR"})
          if (s.has(c)) s.getJSONObject(c).remove("reviewedOn");
      }
      data.put("schema", SCHEMA);
    }
    validate();
  }

  public static Ledger empty() throws JSONException {
    return new Ledger(
        new JSONObject()
            .put("schema", SCHEMA)
            .put("accounts", new JSONArray())
            .put("transactions", new JSONArray())
            .put(
                "settings",
                new JSONObject().put("EUR", new JSONObject().put("targetIncome", 200000)))
            .put("rules", new JSONObject())
            .put("budgets", new JSONObject())
            .put("goals", new JSONArray())
            .put("notificationState", new JSONObject())
            .put("mailAccounts", new JSONArray())
            .put("evidence", new JSONArray())
            .put("history", new JSONArray()));
  }

  public Ledger copy() throws JSONException {
    return new Ledger(new JSONObject(data.toString()));
  }

  public JSONArray accounts() throws JSONException {
    return data.getJSONArray("accounts");
  }

  public JSONArray transactions() throws JSONException {
    return data.getJSONArray("transactions");
  }

  public JSONObject settings(String currency) throws JSONException {
    JSONObject all = data.getJSONObject("settings");
    if (!all.has(currency)) all.put(currency, new JSONObject());
    return all.getJSONObject(currency);
  }

  public JSONObject account(String id) throws JSONException {
    for (int i = 0; i < accounts().length(); i++)
      if (accounts().getJSONObject(i).getString("id").equals(id))
        return accounts().getJSONObject(i);
    throw new IllegalArgumentException("Unknown account");
  }

  public String addAccount(String name, String currency, String kind, long opening, LocalDate asOf)
      throws JSONException {
    if (name.trim().isEmpty()
        || name.length() > 120
        || !(currency.equals("RSD") || currency.equals("EUR")))
      throw new IllegalArgumentException("Account name and currency required");
    String id = UUID.randomUUID().toString();
    accounts()
        .put(
            new JSONObject()
                .put("id", id)
                .put("name", name.trim())
                .put("currency", currency)
                .put("kind", kind)
                .put("opening", opening)
                .put("asOf", asOf.toString())
                .put("verifiedOn", LocalDate.now().toString()));
    return id;
  }

  public long accountBalance(String id) throws JSONException {
    long sum = account(id).getLong("opening");
    for (int i = 0; i < transactions().length(); i++) {
      JSONObject t = transactions().getJSONObject(i);
      if (id.equals(t.getString("account"))) sum = Math.addExact(sum, effect(t));
      if (id.equals(t.optString("toAccount"))) sum = Math.addExact(sum, t.getLong("amount"));
    }
    return sum;
  }

  public static long effect(JSONObject t) throws JSONException {
    String type = t.getString("type");
    long n = t.getLong("amount");
    return (type.equals("Expense") || type.equals("Transfer") || type.equals("Savings transfer"))
        ? Math.negateExact(n)
        : n;
  }

  public long balance(String currency) throws JSONException {
    long n = 0;
    for (int i = 0; i < accounts().length(); i++) {
      JSONObject a = accounts().getJSONObject(i);
      if (currency.equals(a.getString("currency")))
        n = Math.addExact(n, accountBalance(a.getString("id")));
    }
    return n;
  }

  public long flow(String currency, String type, YearMonth month) throws JSONException {
    long n = 0;
    for (int i = 0; i < transactions().length(); i++) {
      JSONObject t = transactions().getJSONObject(i);
      if (currency.equals(t.getString("currency"))
          && type.equals(t.getString("type"))
          && YearMonth.from(LocalDate.parse(t.getString("date"))).equals(month))
        n = Math.addExact(n, t.getLong("amount"));
    }
    return n;
  }

  public boolean complete(String currency, LocalDate today) throws JSONException {
    boolean any = false;
    for (int i = 0; i < accounts().length(); i++) {
      JSONObject a = accounts().getJSONObject(i);
      if (currency.equals(a.getString("currency"))) {
        any = true;
        if (LocalDate.parse(a.getString("verifiedOn")).isBefore(today.minusDays(7))) return false;
      }
    }
    JSONObject s = settings(currency);
    return any
        && s.has("reserve")
        && s.has("bills")
        && s.has("pending")
        && s.has("committed")
        && s.has("reviewedOn")
        && !LocalDate.parse(s.getString("reviewedOn")).isBefore(today.minusDays(7));
  }

  public long safeToSpend(String currency) throws JSONException {
    JSONObject s = settings(currency);
    long available = balance(currency);
    available = Math.subtractExact(available, Planning.savingsBalance(this, currency));
    for (int i = 0; i < accounts().length(); i++) {
      JSONObject a = accounts().getJSONObject(i);
      if (currency.equals(a.getString("currency")) && "Credit card".equals(a.optString("kind")))
        available = Math.subtractExact(available, Math.max(0, accountBalance(a.getString("id"))));
    }
    for (String k : new String[] {"reserve", "bills", "pending", "committed"})
      available = Math.subtractExact(available, s.optLong(k));
    return available; // Preserve deficits. Inputs must represent disjoint, unposted reservations.
  }

  public long forecast(String currency, int days, long monthlyConfirmedIncome, long monthlyExpenses)
      throws JSONException {
    if (days < 0 || monthlyConfirmedIncome < 0 || monthlyExpenses < 0)
      throw new IllegalArgumentException();
    long monthlyNet = Math.subtractExact(monthlyConfirmedIncome, monthlyExpenses);
    long delta =
        java.math.BigDecimal.valueOf(monthlyNet)
            .multiply(java.math.BigDecimal.valueOf(days))
            .divide(java.math.BigDecimal.valueOf(30), 0, java.math.RoundingMode.HALF_EVEN)
            .longValueExact();
    return Math.addExact(balance(currency), delta);
  }

  public boolean hasSource(String sourceId) throws JSONException {
    if (sourceId.isEmpty()) return false;
    for (int i = 0; i < transactions().length(); i++)
      if (sourceId.equals(transactions().getJSONObject(i).optString("sourceId"))) return true;
    return false;
  }

  public boolean similar(JSONObject t) throws JSONException {
    for (int i = 0; i < transactions().length(); i++) {
      JSONObject old = transactions().getJSONObject(i);
      if (old.getString("account").equals(t.getString("account"))
          && old.getLong("amount") == t.getLong("amount")
          && old.getString("type").equals(t.getString("type"))
          && Math.abs(
                  java.time.temporal.ChronoUnit.DAYS.between(
                      LocalDate.parse(old.getString("date")), LocalDate.parse(t.getString("date"))))
              <= 3
          && normalize(old.optString("merchant")).equals(normalize(t.optString("merchant"))))
        return true;
    }
    return false;
  }

  public static String normalize(String s) {
    return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
  }

  public String category(String merchant) throws JSONException {
    JSONObject rules = data.getJSONObject("rules");
    String learned = rules.optString(normalize(merchant));
    if (!learned.isEmpty()) return learned;
    String m = normalize(merchant);
    if (m.contains("lidl") || m.contains("maxi") || m.contains("idea"))
      return "Groceries and essentials";
    if (m.contains("netflix") || m.contains("spotify")) return "Subscriptions";
    return "Other";
  }

  public JSONObject transaction(
      String accountId,
      String type,
      long amount,
      String date,
      String merchant,
      String description,
      String category,
      String toAccount,
      String sourceId)
      throws JSONException {
    JSONObject a = account(accountId);
    return new JSONObject()
        .put("id", UUID.randomUUID().toString())
        .put("account", accountId)
        .put("type", type)
        .put("amount", amount)
        .put("currency", a.getString("currency"))
        .put("date", date)
        .put("merchant", merchant)
        .put("description", description)
        .put("category", category)
        .put("toAccount", toAccount)
        .put("sourceId", sourceId)
        .put("originalAmount", amount)
        .put("originalCurrency", a.getString("currency"))
        .put("importedAt", Instant.now().toString())
        .put("verification", "User confirmed")
        .put("reconciliation", "Unmatched")
        .put("sources", new JSONArray().put(sourceId.isEmpty() ? "Manual entry" : sourceId));
  }

  public void audit(String action, JSONObject previous) throws JSONException {
    data.getJSONArray("history")
        .put(
            new JSONObject()
                .put("at", Instant.now().toString())
                .put("action", action)
                .put("previous", previous));
  }

  public void validate() throws JSONException {
    if (data.has("lockMinutes") && !Arrays.asList(1, 2, 5).contains(data.getInt("lockMinutes")))
      throw new IllegalArgumentException("Invalid lock timeout");
    if (data.getInt("schema") != SCHEMA)
      throw new IllegalArgumentException("Unsupported schema; original data preserved");
    if (accounts().length() > 1000 || transactions().length() > 20000)
      throw new IllegalArgumentException("Ledger size limit exceeded");
    data.getJSONObject("settings");
    data.getJSONObject("rules");
    data.getJSONArray("history");
    data.getJSONObject("notificationState");
    data.getJSONArray("mailAccounts");
    data.getJSONArray("evidence");
    Set<String> ids = new HashSet<>(), sources = new HashSet<>();
    for (int i = 0; i < accounts().length(); i++) {
      JSONObject a = accounts().getJSONObject(i);
      if (!ids.add(a.getString("id"))
          || a.getString("id").isEmpty()
          || a.getString("name").trim().isEmpty())
        throw new IllegalArgumentException("Invalid account");
      if (!Arrays.asList("RSD", "EUR").contains(a.getString("currency")))
        throw new IllegalArgumentException("Unsupported currency");
      bounded(exactLong(a, "opening"));
      LocalDate asOf = LocalDate.parse(a.getString("asOf")),
          verified = LocalDate.parse(a.getString("verifiedOn"));
      if (asOf.isAfter(LocalDate.now()) || verified.isAfter(LocalDate.now()))
        throw new IllegalArgumentException("Future account date");
    }
    ids.clear();
    for (int i = 0; i < transactions().length(); i++) {
      JSONObject t = transactions().getJSONObject(i);
      if (!ids.add(t.getString("id")))
        throw new IllegalArgumentException("Duplicate transaction ID");
      String source = t.optString("sourceId");
      if (!source.isEmpty() && !sources.add(source))
        throw new IllegalArgumentException("Duplicate source reference");
      JSONObject a = account(t.getString("account"));
      if (!a.getString("currency").equals(t.getString("currency")))
        throw new IllegalArgumentException("Account currency mismatch");
      long amount = exactLong(t, "amount");
      bounded(amount);
      bounded(exactLong(t, "originalAmount"));
      if (!t.getString("currency").equals(t.getString("originalCurrency")))
        throw new IllegalArgumentException("Original currency mismatch");
      String type = t.getString("type");
      if (!Arrays.asList(TYPES).contains(type)
          || amount == 0
          || amount < 0 && !type.equals("Adjustment") && !type.equals("Opening balance"))
        throw new IllegalArgumentException("Invalid transaction");
      for (String field :
          new String[] {
            "merchant", "description", "category", "sourceId", "verification", "reconciliation"
          })
        if (t.getString(field).length() > 4000)
          throw new IllegalArgumentException("Field too long");
      t.getJSONArray("sources");
      Instant.parse(t.getString("importedAt"));
      LocalDate day = LocalDate.parse(t.getString("date"));
      if (day.isAfter(LocalDate.now()) || day.isBefore(LocalDate.parse(a.getString("asOf"))))
        throw new IllegalArgumentException("Transaction outside account period");
      if (type.equals("Transfer") || type.equals("Savings transfer")) {
        JSONObject to = account(t.getString("toAccount"));
        if (to.getString("id").equals(a.getString("id"))
            || !to.getString("currency").equals(a.getString("currency"))
            || day.isBefore(LocalDate.parse(to.getString("asOf"))))
          throw new IllegalArgumentException("Transfer requires another same-currency account");
      } else if (!t.optString("toAccount").isEmpty())
        throw new IllegalArgumentException("Unexpected transfer destination");
    }
    for (String c : new String[] {"RSD", "EUR"}) {
      JSONObject s = settings(c);
      for (String k :
          new String[] {
            "reserve",
            "bills",
            "pending",
            "committed",
            "goal",
            "essential",
            "alternative",
            "expectedIncome",
            "targetIncome"
          })
        if (s.has(k)) {
          long n = exactLong(s, k);
          bounded(n);
          if (n < 0) throw new IllegalArgumentException("Negative reservation");
        }
      if (s.has("reviewedOn")
          && LocalDate.parse(s.getString("reviewedOn")).isAfter(LocalDate.now()))
        throw new IllegalArgumentException("Future review date");
      balance(c);
      safeToSpend(c);
    }
    Planning.validate(this);
  }

  private static long exactLong(JSONObject o, String k) throws JSONException {
    Object n = o.get(k);
    if (!(n instanceof Number)) throw new IllegalArgumentException("Expected integer minor units");
    return new java.math.BigDecimal(n.toString()).longValueExact();
  }

  private static void bounded(long n) {
    if (n > 100_000_000_000_00L || n < -100_000_000_000_00L)
      throw new IllegalArgumentException("Amount outside supported range");
  }
}
