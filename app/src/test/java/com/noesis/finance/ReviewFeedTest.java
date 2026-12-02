package com.noesis.finance;

import static org.junit.Assert.*;

import java.time.*;
import org.json.*;
import org.junit.Test;

public class ReviewFeedTest {
  @Test
  public void batchHoldsUncertainAndSimilarPaymentsWithoutMutatingTheOriginal() throws Exception {
    Ledger original = ReviewFeed.approveAccount(Ledger.empty(), account());
    JSONArray proposals =
        new JSONArray()
            .put(payment())
            .put(payment().put("id", "similar-payment"))
            .put(
                payment()
                    .put("id", "uncertain-payment")
                    .put("uncertainties", new JSONArray().put("Account source unresolved")));
    ReviewFeed.Batch batch = ReviewFeed.prepareBatch(original, proposals);
    assertEquals(0, original.transactions().length());
    assertEquals(1, batch.approved);
    assertEquals(2, batch.held);
    assertEquals(98800, batch.candidate.balance("RSD"));
    assertEquals(0, ReviewFeed.prepareBatch(batch.candidate, proposals).approved);
  }

  private JSONObject source() throws Exception {
    return new JSONObject()
        .put("id", "synthetic:statement:1")
        .put("summary", "Synthetic explicit statement opening balance and payment evidence");
  }

  private JSONObject account() throws Exception {
    return new JSONObject()
        .put("id", "synthetic-account")
        .put("name", "Synthetic bank")
        .put("kind", "Bank")
        .put("currency", "RSD")
        .put("openingMinor", 100000)
        .put("openingDate", LocalDate.now().minusMonths(1).withDayOfMonth(1).toString())
        .put("sources", new JSONArray().put(source()))
        .put("uncertainties", new JSONArray());
  }

  private JSONObject payment() throws Exception {
    return new JSONObject()
        .put("id", "synthetic-payment")
        .put("accountId", "synthetic-account")
        .put("currency", "RSD")
        .put("type", "Expense")
        .put("amountMinor", 1200)
        .put("date", LocalDate.now().toString())
        .put("merchant", "Synthetic shop")
        .put("category", "Groceries")
        .put("settled", true)
        .put("sources", new JSONArray().put(source()))
        .put("uncertainties", new JSONArray());
  }

  private JSONObject feed() throws Exception {
    return new JSONObject()
        .put("schema", ReviewFeed.SCHEMA)
        .put("generatedAt", Instant.now().minusSeconds(2).toString())
        .put("accounts", new JSONArray().put(account()))
        .put("transactions", new JSONArray().put(payment()));
  }

  @Test
  public void discoveriesDoNotChangeMoneyUntilApproved() throws Exception {
    Ledger l = Ledger.empty();
    JSONObject f = ReviewFeed.parse(feed().toString());
    assertEquals(0, l.accounts().length());
    Ledger a = ReviewFeed.approveAccount(l, f.getJSONArray("accounts").getJSONObject(0));
    assertEquals(0, l.accounts().length());
    assertEquals(100000, a.balance("RSD"));
    assertFalse(a.complete("RSD", LocalDate.now()));
    Ledger b = ReviewFeed.approveTransaction(a, payment());
    assertEquals(98800, b.balance("RSD"));
    assertEquals(0, a.transactions().length());
  }

  @Test
  public void missingOpeningBalanceIsNeverInvented() throws Exception {
    JSONObject p = account().put("openingMinor", JSONObject.NULL);
    ReviewFeed.parse(feed().put("accounts", new JSONArray().put(p)).toString());
    assertThrows(
        IllegalArgumentException.class, () -> ReviewFeed.approveAccount(Ledger.empty(), p));
  }

  @Test
  public void uncertainAndUnsettledDocumentsCannotBecomePayments() throws Exception {
    Ledger l = ReviewFeed.approveAccount(Ledger.empty(), account());
    assertThrows(
        IllegalArgumentException.class,
        () -> ReviewFeed.approveTransaction(l, payment().put("settled", false)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            ReviewFeed.approveTransaction(
                l,
                payment()
                    .put(
                        "uncertainties",
                        new JSONArray().put("Payslip is not proof of bank deposit"))));
  }

  @Test
  public void repeatedApprovalAndSimilarPaymentsAreBlocked() throws Exception {
    Ledger l = ReviewFeed.approveAccount(Ledger.empty(), account());
    Ledger paid = ReviewFeed.approveTransaction(l, payment());
    assertThrows(
        IllegalArgumentException.class, () -> ReviewFeed.approveTransaction(paid, payment()));
    assertThrows(
        IllegalArgumentException.class,
        () -> ReviewFeed.approveTransaction(paid, payment().put("id", "different-source")));
    assertThrows(IllegalArgumentException.class, () -> ReviewFeed.approveAccount(l, account()));
  }

  @Test
  public void fractionalMoneyAndWrongCurrenciesFailClosed() throws Exception {
    assertThrows(
        ArithmeticException.class,
        () ->
            ReviewFeed.parse(
                feed()
                    .put("accounts", new JSONArray().put(account().put("openingMinor", 1.25)))
                    .toString()));
    Ledger l = ReviewFeed.approveAccount(Ledger.empty(), account());
    assertThrows(
        IllegalArgumentException.class,
        () -> ReviewFeed.approveTransaction(l, payment().put("currency", "EUR")));
  }

  @Test
  public void linkingPreservesExistingAccountAndOpeningBalance() throws Exception {
    Ledger l = Ledger.empty();
    String id = l.addAccount("Existing", "RSD", "Bank", 55500, LocalDate.now().minusMonths(2));
    Ledger linked = ReviewFeed.linkAccount(l, account(), id);
    assertEquals(1, linked.accounts().length());
    assertEquals(55500, linked.balance("RSD"));
    assertNotNull(ReviewFeed.accountFor(linked, "synthetic-account"));
  }

  @Test
  public void mergeRetainsEarlierUnresolvedItemsAndRejectsSourceChanges() throws Exception {
    JSONObject old = feed(),
        incoming =
            feed()
                .put("generatedAt", Instant.now().toString())
                .put("transactions", new JSONArray());
    assertEquals(1, ReviewFeed.merge(old, incoming).getJSONArray("transactions").length());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            ReviewFeed.merge(
                old,
                feed()
                    .put("generatedAt", Instant.now().toString())
                    .put("transactions", new JSONArray().put(payment().put("amountMinor", 1300)))));
  }

  @Test
  public void unsupportedSchemaAndFutureDatesAreRejected() throws Exception {
    assertThrows(
        IllegalArgumentException.class,
        () -> ReviewFeed.parse(feed().put("schema", "other").toString()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            ReviewFeed.parse(
                feed()
                    .put(
                        "accounts",
                        new JSONArray()
                            .put(
                                account()
                                    .put("openingDate", LocalDate.now().plusDays(1).toString())))
                    .toString()));
  }

  @Test
  public void receiptDateUsesPrintedDateAndNotDueDateOrToday() {
    ReceiptParser.Draft d =
        ReceiptParser.parse(
            "Synthetic shop\nDatum: 15.11.26 14:20\nDue date: 2026-12-15\nTOTAL RSD 120,00", "RSD");
    assertEquals("2026-11-15", d.date);
    assertEquals("", ReceiptParser.parse("Synthetic shop\nTOTAL RSD 120,00", "RSD").date);
  }
}
