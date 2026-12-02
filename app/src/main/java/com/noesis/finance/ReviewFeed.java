package com.noesis.finance;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.json.*;

/**
 * Untrusted AI observations are proposals; exact validation and explicit approval create records.
 */
public final class ReviewFeed {
  public static final class Batch {
    public final Ledger candidate;
    public final int approved, held;

    Batch(Ledger candidate, int approved, int held) {
      this.candidate = candidate;
      this.approved = approved;
      this.held = held;
    }
  }

  public static Batch prepareBatch(Ledger ledger, JSONArray proposals) throws JSONException {
    Ledger candidate = ledger.copy();
    int approved = 0, held = 0;
    for (int i = 0; i < proposals.length(); i++) {
      JSONObject proposal = proposals.getJSONObject(i);
      if (candidate.hasSource("ai-feed:" + proposal.getString("id"))) continue;
      try {
        candidate = approveTransaction(candidate, proposal);
        approved++;
      } catch (IllegalArgumentException | ArithmeticException ex) {
        held++;
      }
    }
    return new Batch(candidate, approved, held);
  }

  public static final String SCHEMA = "noesis-review-feed/v1";

  public static JSONObject parse(String text) throws JSONException {
    if (text.length() > 1_000_000) throw new IllegalArgumentException("Report is too large");
    JSONObject feed = new JSONObject(text);
    if (!SCHEMA.equals(feed.getString("schema")))
      throw new IllegalArgumentException("Unsupported AI report format");
    Instant generated = Instant.parse(feed.getString("generatedAt"));
    if (generated.isAfter(Instant.now().plusSeconds(86400)))
      throw new IllegalArgumentException("Report date is in the future");
    JSONArray accounts = feed.getJSONArray("accounts"),
        transactions = feed.getJSONArray("transactions");
    if (accounts.length() > 100 || transactions.length() > 2000)
      throw new IllegalArgumentException("Report exceeds review limits");
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < accounts.length(); i++) {
      JSONObject a = accounts.getJSONObject(i);
      identity(a, ids);
      bounded(a.getString("name"), 120);
      currency(a);
      if (!Arrays.asList("Bank", "Savings", "Cash", "Credit card").contains(a.getString("kind")))
        throw new IllegalArgumentException("Unknown account type");
      amount(a, "openingMinor", true);
      date(a, "openingDate", true);
      evidence(a);
    }
    ids.clear();
    for (int i = 0; i < transactions.length(); i++) {
      JSONObject t = transactions.getJSONObject(i);
      identity(t, ids);
      bounded(t.getString("accountId"), 200);
      currency(t);
      if (!Arrays.asList("Income", "Expense", "Refund", "Reimbursement")
          .contains(t.getString("type")))
        throw new IllegalArgumentException("Unsupported transaction proposal");
      amount(t, "amountMinor", true);
      date(t, "date", true);
      bounded(t.getString("merchant"), 200);
      bounded(t.getString("category"), 120);
      evidence(t);
      if (t.has("settled") && !(t.get("settled") instanceof Boolean))
        throw new IllegalArgumentException("Invalid payment evidence flag");
    }
    return feed;
  }

  private static void identity(JSONObject value, Set<String> ids) throws JSONException {
    String id = value.getString("id");
    bounded(id, 200);
    if (!ids.add(id)) throw new IllegalArgumentException("Duplicate report identifier");
  }

  private static void bounded(String s, int max) {
    if (s.trim().isEmpty() || s.length() > max)
      throw new IllegalArgumentException("Missing or oversized report field");
  }

  private static void currency(JSONObject o) throws JSONException {
    if (!Arrays.asList("RSD", "EUR").contains(o.getString("currency")))
      throw new IllegalArgumentException("Unsupported currency");
  }

  private static Long amount(JSONObject o, String key, boolean nullable) throws JSONException {
    if (o.isNull(key) && nullable) return null;
    Object value = o.get(key);
    if (!(value instanceof Number))
      throw new IllegalArgumentException("Minor units must be exact integers");
    long amount = new BigDecimal(value.toString()).longValueExact();
    if (amount > 10_000_000_000_000L || amount < -10_000_000_000_000L)
      throw new IllegalArgumentException("Amount out of bounds");
    return amount;
  }

  private static LocalDate date(JSONObject o, String key, boolean nullable) throws JSONException {
    if (o.isNull(key) && nullable) return null;
    LocalDate day = LocalDate.parse(o.getString(key));
    if (day.isAfter(LocalDate.now()))
      throw new IllegalArgumentException("Future financial date requires review");
    return day;
  }

  private static void evidence(JSONObject o) throws JSONException {
    JSONArray sources = o.getJSONArray("sources"), issues = o.getJSONArray("uncertainties");
    if (sources.length() > 30 || issues.length() > 30)
      throw new IllegalArgumentException("Too many report references");
    for (int i = 0; i < sources.length(); i++) {
      JSONObject s = sources.getJSONObject(i);
      bounded(s.getString("id"), 500);
      bounded(s.getString("summary"), 1000);
    }
    for (int i = 0; i < issues.length(); i++) bounded(issues.getString(i), 1000);
  }

  private static void ready(JSONObject o) throws JSONException {
    if (o.getJSONArray("sources").length() == 0 || o.getJSONArray("uncertainties").length() > 0)
      throw new IllegalArgumentException("Source evidence or uncertainty needs review first");
  }

  public static Ledger approveAccount(Ledger ledger, JSONObject proposal) throws JSONException {
    validateProposal(proposal, true);
    ready(proposal);
    Long opening = amount(proposal, "openingMinor", true);
    LocalDate day = date(proposal, "openingDate", true);
    if (opening == null || day == null)
      throw new IllegalArgumentException(
          "A statement opening balance and its date have not been established");
    if (accountFor(ledger, proposal.getString("id")) != null)
      throw new IllegalArgumentException("Account already approved");
    Ledger next = ledger.copy();
    String id =
        next.addAccount(
            proposal.getString("name"),
            proposal.getString("currency"),
            proposal.getString("kind"),
            opening,
            day);
    next.account(id)
        .put("feedAccountId", proposal.getString("id"))
        .put("openingEvidence", proposal.getJSONArray("sources"))
        .put("verifiedOn", day.toString());
    next.audit("Approve discovered account", proposal);
    next.validate();
    return next;
  }

  public static JSONObject accountFor(Ledger ledger, String feedId) throws JSONException {
    for (int i = 0; i < ledger.accounts().length(); i++) {
      JSONObject a = ledger.accounts().getJSONObject(i);
      if (feedId.equals(a.optString("feedAccountId"))) return a;
    }
    return null;
  }

  public static Ledger linkAccount(Ledger ledger, JSONObject proposal, String existingId)
      throws JSONException {
    validateProposal(proposal, true);
    if (accountFor(ledger, proposal.getString("id")) != null)
      throw new IllegalArgumentException("Account already linked");
    Ledger next = ledger.copy();
    JSONObject a = next.account(existingId);
    if (!a.getString("currency").equals(proposal.getString("currency"))
        || !a.optString("feedAccountId").isEmpty())
      throw new IllegalArgumentException("Account currency or existing link does not match");
    a.put("feedAccountId", proposal.getString("id"));
    next.audit("Link discovered account; retain existing opening balance", proposal);
    next.validate();
    return next;
  }

  public static Ledger approveTransaction(Ledger ledger, JSONObject proposal) throws JSONException {
    validateProposal(proposal, false);
    ready(proposal);
    Long amount = amount(proposal, "amountMinor", true);
    LocalDate day = date(proposal, "date", true);
    if (amount == null || amount <= 0 || day == null || !proposal.optBoolean("settled"))
      throw new IllegalArgumentException(
          "Actual payment, amount and transaction date must be supported");
    JSONObject account = accountFor(ledger, proposal.getString("accountId"));
    if (account == null)
      throw new IllegalArgumentException("Approve or link the discovered account first");
    if (!account.getString("currency").equals(proposal.getString("currency")))
      throw new IllegalArgumentException("Currency mismatch");
    String source = "ai-feed:" + proposal.getString("id");
    if (ledger.hasSource(source)) throw new IllegalArgumentException("Proposal already approved");
    Ledger next = ledger.copy();
    JSONObject t =
        next.transaction(
            account.getString("id"),
            proposal.getString("type"),
            amount,
            day.toString(),
            proposal.getString("merchant"),
            "Reviewed AI evidence",
            proposal.getString("category"),
            "",
            source);
    if (ledger.similar(t))
      throw new IllegalArgumentException(
          "A similar recorded payment needs reconciliation before approval");
    t.put("evidence", proposal.getJSONArray("sources"));
    next.transactions().put(t);
    next.audit("Approve AI transaction", proposal);
    next.validate();
    return next;
  }

  private static void validateProposal(JSONObject proposal, boolean account) throws JSONException {
    parse(
        new JSONObject()
            .put("schema", SCHEMA)
            .put("generatedAt", Instant.now().toString())
            .put("accounts", account ? new JSONArray().put(proposal) : new JSONArray())
            .put("transactions", account ? new JSONArray() : new JSONArray().put(proposal))
            .toString());
  }

  public static JSONObject merge(JSONObject previous, JSONObject incoming) throws JSONException {
    JSONObject next = parse(incoming.toString());
    if (previous == null) return next;
    JSONObject old = parse(previous.toString());
    if (Instant.parse(next.getString("generatedAt"))
        .isBefore(Instant.parse(old.getString("generatedAt"))))
      throw new IllegalArgumentException("An older report cannot replace the current review queue");
    for (String collection : new String[] {"accounts", "transactions"}) {
      LinkedHashMap<String, JSONObject> records = new LinkedHashMap<>();
      JSONArray before = old.getJSONArray(collection), after = next.getJSONArray(collection);
      for (int i = 0; i < before.length(); i++)
        records.put(before.getJSONObject(i).getString("id"), before.getJSONObject(i));
      for (int i = 0; i < after.length(); i++) {
        JSONObject value = after.getJSONObject(i), existing = records.get(value.getString("id"));
        if (existing != null) {
          String[] keys =
              collection.equals("accounts")
                  ? new String[] {"name", "currency", "kind", "openingMinor", "openingDate"}
                  : new String[] {
                    "accountId",
                    "type",
                    "currency",
                    "amountMinor",
                    "date",
                    "merchant",
                    "category",
                    "settled"
                  };
          for (String key : keys)
            if (!Objects.equals(existing.opt(key), value.opt(key)))
              throw new IllegalArgumentException(
                  "A source changed; reconcile it before replacing an earlier proposal");
        }
        records.put(value.getString("id"), value);
      }
      next.put(collection, new JSONArray(records.values()));
    }
    return parse(next.toString());
  }
}
