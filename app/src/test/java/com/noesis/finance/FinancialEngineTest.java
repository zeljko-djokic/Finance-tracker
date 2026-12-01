package com.noesis.finance;

import static org.junit.Assert.*;

import java.math.BigDecimal;
import java.time.*;
import org.json.*;
import org.junit.Test;

public class FinancialEngineTest {
  private Ledger sample() throws Exception {
    Ledger l = Ledger.empty();
    l.addAccount("Bank", "RSD", "Bank", 100000, LocalDate.now().minusDays(30));
    return l;
  }

  private String id(Ledger l) throws Exception {
    return l.accounts().getJSONObject(0).getString("id");
  }

  private JSONObject tx(Ledger l, String type, long amount) throws Exception {
    return l.transaction(
        id(l), type, amount, LocalDate.now().toString(), "Merchant", "Synthetic", "Other", "", "");
  }

  @Test
  public void serbianAndEnglishDecimals() {
    assertEquals(123456, Money.parse("1.234,56"));
    assertEquals(123456, Money.parse("1,234.56"));
    assertEquals(1800, Money.parse("18,00"));
    assertEquals(-100, Money.parse("-1"));
  }

  @Test
  public void rejectsFractionalMinorUnits() {
    assertThrows(IllegalArgumentException.class, () -> Money.parse("1.001"));
    assertThrows(IllegalArgumentException.class, () -> Money.parse("NaN"));
    assertThrows(IllegalArgumentException.class, () -> Money.parse("1e4"));
  }

  @Test
  public void exactConversion() {
    assertEquals(117200, Money.convert(1000, new BigDecimal("117.2")));
    assertEquals(0, Money.convert(1, new BigDecimal("0.5")));
    assertThrows(IllegalArgumentException.class, () -> Money.convert(1, BigDecimal.ZERO));
  }

  @Test
  public void adjustableLessonRates() {
    assertEquals(9720, Money.lessonPrice(1800, 60, 6, 10));
    assertEquals(1500, Money.lessonPrice(2000, 45, 1, 0));
  }

  @Test
  public void incomeExpensesRefunds() throws Exception {
    Ledger l = sample();
    l.transactions().put(tx(l, "Income", 20000));
    l.transactions().put(tx(l, "Expense", 3500));
    l.transactions().put(tx(l, "Refund", 500));
    l.transactions().put(tx(l, "Reimbursement", 1000));
    l.validate();
    assertEquals(118000, l.balance("RSD"));
    assertEquals(20000, l.flow("RSD", "Income", YearMonth.now()));
  }

  @Test
  public void transfersConserveBalance() throws Exception {
    Ledger l = sample();
    String to = l.addAccount("Savings", "RSD", "Savings", 0, LocalDate.now());
    JSONObject t = tx(l, "Savings transfer", 20000);
    t.put("toAccount", to);
    l.transactions().put(t);
    l.validate();
    assertEquals(100000, l.balance("RSD"));
    assertEquals(80000, l.accountBalance(id(l)));
    assertEquals(20000, l.accountBalance(to));
    assertEquals(0, l.flow("RSD", "Income", YearMonth.now()));
    assertEquals(0, l.flow("RSD", "Expense", YearMonth.now()));
  }

  @Test
  public void currenciesStaySeparate() throws Exception {
    Ledger l = sample();
    l.addAccount("EUR cash", "EUR", "Cash", 1800, LocalDate.now());
    assertEquals(100000, l.balance("RSD"));
    assertEquals(1800, l.balance("EUR"));
  }

  @Test
  public void crossCurrencyTransferRejected() throws Exception {
    Ledger l = sample();
    String to = l.addAccount("Euro", "EUR", "Bank", 0, LocalDate.now());
    JSONObject t = tx(l, "Transfer", 100);
    t.put("toAccount", to);
    l.transactions().put(t);
    assertThrows(IllegalArgumentException.class, l::validate);
  }

  @Test
  public void reservationsDisjointAndDeficitVisible() throws Exception {
    Ledger l = sample();
    JSONObject s = l.settings("RSD");
    s.put("reserve", 70000).put("committed", 20000).put("bills", 15000).put("pending", 5000);
    assertEquals(-10000, l.safeToSpend("RSD"));
  }

  @Test
  public void missingAndStaleDataNeverReady() throws Exception {
    Ledger l = sample();
    assertFalse(l.complete("RSD", LocalDate.now()));
    JSONObject s = l.settings("RSD");
    for (String k : new String[] {"reserve", "committed", "bills", "pending"}) s.put(k, 0);
    s.put("reviewedOn", LocalDate.now().toString());
    assertTrue(l.complete("RSD", LocalDate.now()));
    assertFalse(l.complete("RSD", LocalDate.now().plusDays(8)));
    assertFalse(l.complete("EUR", LocalDate.now()));
  }

  @Test
  public void speculativeIncomeExcludedFromSpend() throws Exception {
    Ledger l = sample();
    l.settings("RSD").put("expectedIncome", 999999);
    assertEquals(100000, l.safeToSpend("RSD"));
    assertEquals(130000, l.forecast("RSD", 90, 20000, 10000));
  }

  @Test
  public void negativeAdjustment() throws Exception {
    Ledger l = sample();
    l.transactions().put(tx(l, "Adjustment", -100));
    l.validate();
    assertEquals(99900, l.balance("RSD"));
  }

  @Test
  public void malformedMoneyRejectedAtRestoreBoundary() throws Exception {
    Ledger l = sample();
    JSONObject t = tx(l, "Expense", 100);
    t.put("amount", 1.5);
    l.transactions().put(t);
    assertThrows(ArithmeticException.class, l::validate);
  }

  @Test
  public void unsupportedSchemaPreservedByRejection() throws Exception {
    Ledger l = sample();
    JSONObject raw = new JSONObject(l.data.toString()).put("schema", 999);
    assertThrows(IllegalArgumentException.class, () -> new Ledger(raw));
    assertEquals(100000, l.balance("RSD"));
  }

  @Test
  public void duplicatesAreNotAmountOnly() throws Exception {
    Ledger l = sample();
    l.transactions().put(tx(l, "Expense", 100));
    JSONObject t = tx(l, "Expense", 100);
    assertTrue(l.similar(t));
    t.put("merchant", "Another merchant");
    assertFalse(l.similar(t));
  }

  @Test
  public void invalidDateRejected() throws Exception {
    Ledger l = sample();
    JSONObject t = tx(l, "Expense", 100);
    t.put("date", LocalDate.now().plusDays(1).toString());
    l.transactions().put(t);
    assertThrows(IllegalArgumentException.class, l::validate);
  }

  @Test
  public void rememberedCategoryCanBeUndone() throws Exception {
    Ledger l = sample();
    assertEquals("Groceries and essentials", l.category("LIDL RS"));
    l.data.getJSONObject("rules").put(Ledger.normalize("LIDL RS"), "Professional expenses");
    assertEquals("Professional expenses", l.category("Lidl rs"));
    l.data.getJSONObject("rules").remove(Ledger.normalize("LIDL RS"));
    assertEquals("Groceries and essentials", l.category("LIDL RS"));
  }

  @Test
  public void failedCandidateDoesNotMutateOriginal() throws Exception {
    Ledger l = sample();
    Ledger proposal = l.copy();
    proposal.transactions().put(tx(proposal, "Expense", -1));
    assertThrows(IllegalArgumentException.class, proposal::validate);
    assertEquals(0, l.transactions().length());
    assertEquals(100000, l.balance("RSD"));
  }

  @Test
  public void originalValuesAndHistorySurviveSnapshot() throws Exception {
    Ledger l = sample();
    JSONObject t = tx(l, "Expense", 100);
    l.transactions().put(t);
    l.audit("Edit", new JSONObject(t.toString()));
    t.put("amount", 200);
    Ledger restored = new Ledger(new JSONObject(l.data.toString()));
    assertEquals(100, restored.transactions().getJSONObject(0).getLong("originalAmount"));
    assertEquals(1, restored.data.getJSONArray("history").length());
  }
}
