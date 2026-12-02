package com.noesis.finance;

import static org.junit.Assert.*;

import java.time.*;
import org.json.*;
import org.junit.Test;

public class PlanningTest {
  private Ledger ready() throws Exception {
    Ledger l = Ledger.empty();
    l.addAccount("Bank", "RSD", "Bank", 1000000, LocalDate.now().minusMonths(4));
    JSONObject settings = l.settings("RSD");
    for (String k : new String[] {"reserve", "committed", "bills", "pending"}) settings.put(k, 0);
    settings.put("reviewedOn", LocalDate.now().toString());
    return l;
  }

  private void entry(Ledger l, String type, long amount, String category, LocalDate date)
      throws Exception {
    l.transactions()
        .put(
            l.transaction(
                l.accounts().getJSONObject(0).getString("id"),
                type,
                amount,
                date.toString(),
                "Shop",
                "Synthetic",
                category,
                "",
                ""));
  }

  @Test
  public void budgetStatesDistinguishMissingDisabledAndZero() throws Exception {
    Ledger l = ready();
    YearMonth month = YearMonth.now();
    assertEquals("Not set", Planning.status(l, "RSD", month, "*", LocalDate.now()).state);
    Planning.setBudget(l, "RSD", month, "*", 10000, false, 90);
    assertEquals("Disabled", Planning.status(l, "RSD", month, "*", LocalDate.now()).state);
    Planning.setBudget(l, "RSD", month, "*", 0, true, 90);
    assertEquals("Exhausted", Planning.status(l, "RSD", month, "*", LocalDate.now()).state);
    entry(l, "Expense", 1, "Other", LocalDate.now());
    assertEquals("Over budget", Planning.status(l, "RSD", month, "*", LocalDate.now()).state);
  }

  @Test
  public void thresholdsAndRefundsAreExact() throws Exception {
    Ledger l = ready();
    Planning.setBudget(l, "RSD", YearMonth.now(), "*", 10000, true, 90);
    entry(l, "Expense", 9000, "Other", LocalDate.now());
    assertEquals(
        "Approaching limit",
        Planning.status(l, "RSD", YearMonth.now(), "*", LocalDate.now()).state);
    entry(l, "Expense", 1000, "Other", LocalDate.now());
    assertEquals(
        "Exhausted", Planning.status(l, "RSD", YearMonth.now(), "*", LocalDate.now()).state);
    entry(l, "Refund", 2001, "Other", LocalDate.now());
    assertEquals(7999, Planning.status(l, "RSD", YearMonth.now(), "*", LocalDate.now()).spent);
  }

  @Test
  public void uncategorizedCountsOverallButNotOtherCategory() throws Exception {
    Ledger l = ready();
    entry(l, "Expense", 1200, "Other", LocalDate.now());
    assertEquals(1200, Planning.status(l, "RSD", YearMonth.now(), "*", LocalDate.now()).spent);
    assertEquals(
        0, Planning.status(l, "RSD", YearMonth.now(), "Technology", LocalDate.now()).spent);
  }

  @Test
  public void periodsAndCurrenciesDoNotMix() throws Exception {
    Ledger l = ready();
    entry(l, "Expense", 1200, "Other", LocalDate.now().minusMonths(2));
    assertEquals(0, Planning.status(l, "RSD", YearMonth.now(), "*", LocalDate.now()).spent);
    assertEquals(
        0, Planning.spending(l, "EUR", LocalDate.now().minusYears(1), LocalDate.now(), null, null));
  }

  @Test
  public void staleDataChangesStateAndSuppressesAlerts() throws Exception {
    Ledger l = ready();
    Planning.setBudget(l, "RSD", YearMonth.now(), "*", 100, true, 90);
    entry(l, "Expense", 200, "Other", LocalDate.now());
    l.settings("RSD").remove("reviewedOn");
    assertEquals(
        "Insufficient data",
        Planning.status(l, "RSD", YearMonth.now(), "*", LocalDate.now()).state);
    assertTrue(BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).isEmpty());
  }

  @Test
  public void transfersDoNotSpendOrAllocateTwice() throws Exception {
    Ledger l = ready();
    String savings = l.addAccount("Savings", "RSD", "Savings", 0, LocalDate.now());
    JSONObject transfer =
        l.transaction(
            l.accounts().getJSONObject(0).getString("id"),
            "Savings transfer",
            200000,
            LocalDate.now().toString(),
            "Own funds",
            "",
            "Savings",
            savings,
            "");
    l.transactions().put(transfer);
    Planning.putGoal(l, null, "Reserve", savings, 400000, 150000, "", 1);
    l.validate();
    assertEquals(1000000, l.balance("RSD"));
    assertEquals(800000, l.safeToSpend("RSD"));
    assertEquals(0, Planning.status(l, "RSD", YearMonth.now(), "*", LocalDate.now()).spent);
  }

  @Test
  public void allocationsAcrossGoalsCannotExceedSavings() throws Exception {
    Ledger l = ready();
    String savings = l.addAccount("Savings", "RSD", "Savings", 10000, LocalDate.now());
    Planning.putGoal(l, null, "A", savings, 20000, 8000, "", 1);
    assertThrows(
        IllegalArgumentException.class,
        () -> Planning.putGoal(l, null, "B", savings, 20000, 3000, "", 2));
  }

  @Test
  public void spendingAllocatedSavingsRequiresReview() throws Exception {
    Ledger l = ready();
    String savings = l.addAccount("Savings", "RSD", "Savings", 10000, LocalDate.now());
    Planning.putGoal(l, null, "A", savings, 20000, 8000, "", 1);
    l.transactions()
        .put(
            l.transaction(
                savings, "Expense", 3000, LocalDate.now().toString(), "Shop", "", "Other", "", ""));
    assertThrows(IllegalArgumentException.class, l::validate);
  }

  @Test
  public void goalPaceUsesCeilingMinorUnits() throws Exception {
    Ledger l = ready();
    String savings = l.addAccount("Savings", "RSD", "Savings", 1, LocalDate.now());
    Planning.putGoal(
        l, null, "Goal", savings, 10000, 1, LocalDate.now().plusMonths(2).toString(), 1);
    assertEquals(
        3333,
        Planning.requiredMonthly(l.data.getJSONArray("goals").getJSONObject(0), LocalDate.now()));
  }

  @Test
  public void savingsPlusOutsideReservationsAreDisjoint() throws Exception {
    Ledger l = ready();
    l.addAccount("Savings", "RSD", "Savings", 100000, LocalDate.now());
    l.settings("RSD").put("reserve", 50000).put("bills", 30000);
    assertEquals(920000, l.safeToSpend("RSD"));
  }

  @Test
  public void schemaOneMigratesWithoutChangingBalances() throws Exception {
    Ledger original = ready();
    original.addAccount("Savings", "RSD", "Savings", 10000, LocalDate.now());
    JSONObject old = new JSONObject(original.data.toString()).put("schema", 1);
    for (String key :
        new String[] {"budgets", "goals", "notificationState", "mailAccounts", "evidence"})
      old.remove(key);
    Ledger migrated = new Ledger(old);
    assertEquals(2, migrated.data.getInt("schema"));
    assertEquals(1010000, migrated.balance("RSD"));
    assertFalse(migrated.complete("RSD", LocalDate.now()));
    assertEquals(0, migrated.data.getJSONArray("goals").length());
  }

  private void enable(Ledger l) throws Exception {
    l.data.put(
        "preferences",
        new JSONObject().put("budgetNotifications", true).put("quietStart", 22).put("quietEnd", 8));
    Planning.setBudget(l, "RSD", YearMonth.now(), "*", 10000, true, 90);
  }

  @Test
  public void alertsDeduplicateAndRearmAfterRefund() throws Exception {
    Ledger l = ready();
    enable(l);
    entry(l, "Expense", 9000, "Other", LocalDate.now());
    assertEquals(1, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
    assertEquals(0, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
    entry(l, "Expense", 1100, "Other", LocalDate.now());
    assertEquals(1, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
    entry(l, "Refund", 2200, "Other", LocalDate.now());
    assertEquals(0, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
    entry(l, "Expense", 1200, "Other", LocalDate.now());
    assertEquals(1, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
  }

  @Test
  public void quietHoursDoNotConsumeTheCrossing() throws Exception {
    Ledger l = ready();
    enable(l);
    entry(l, "Expense", 9500, "Other", LocalDate.now());
    assertEquals(0, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.of(23, 0)).size());
    assertEquals(1, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
  }

  @Test
  public void customLowWarningDoesNotRepeatUntilSpendingFallsBelowIt() throws Exception {
    Ledger l = ready();
    enable(l);
    Planning.setBudget(l, "RSD", YearMonth.now(), "*", 10000, true, 50);
    entry(l, "Expense", 6000, "Other", LocalDate.now());
    assertEquals(1, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
    assertEquals(0, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
    entry(l, "Refund", 2000, "Other", LocalDate.now());
    assertEquals(0, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
    entry(l, "Expense", 2000, "Other", LocalDate.now());
    assertEquals(1, BudgetPolicy.evaluate(l, LocalDate.now(), LocalTime.NOON).size());
  }

  @Test
  public void forecastRunRateHandlesLeapDayExactly() {
    assertEquals(
        29000, Planning.monthEndProjection(1000, YearMonth.of(2024, 2), LocalDate.of(2024, 2, 1)));
    assertEquals(
        1000, Planning.monthEndProjection(1000, YearMonth.of(2024, 2), LocalDate.of(2024, 2, 29)));
  }

  @Test
  public void backupRoundTripPreservesBudgetGoalsAndHistory() throws Exception {
    Ledger l = ready();
    String savings = l.addAccount("Savings", "EUR", "Savings", 50000, LocalDate.now());
    Planning.putGoal(l, null, "Device", savings, 100000, 30000, "", 2);
    Planning.setBudget(l, "RSD", YearMonth.now(), "*", 500000, true, 90);
    byte[] bytes =
        BackupCodec.encrypt(
            l.data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),
            "synthetic-password-123".toCharArray());
    Ledger restored =
        new Ledger(
            new JSONObject(
                new String(
                    BackupCodec.decrypt(bytes, "synthetic-password-123".toCharArray()),
                    java.nio.charset.StandardCharsets.UTF_8)));
    assertEquals(30000, restored.data.getJSONArray("goals").getJSONObject(0).getLong("allocated"));
    assertEquals(500000, Planning.limit(restored, "RSD", YearMonth.now(), "*").getLong("limit"));
  }
}
