package com.noesis.finance;

import static org.junit.Assert.*;

import java.time.*;
import org.junit.Test;

public class DashboardDataTest {
  @Test
  public void chartsKeepCurrencyPeriodsRefundsAndTransfersSeparate() throws Exception {
    Ledger l = Ledger.empty();
    LocalDate today = LocalDate.now();
    String bank = l.addAccount("Bank", "RSD", "Bank", 100000, today.minusMonths(8));
    String savings = l.addAccount("Savings", "RSD", "Savings", 20000, today.minusMonths(8));
    String euro = l.addAccount("Euro", "EUR", "Bank", 10000, today.minusMonths(8));
    l.transactions()
        .put(
            l.transaction(bank, "Income", 10000, today.toString(), "Salary", "", "Income", "", ""));
    l.transactions()
        .put(
            l.transaction(
                bank, "Income", 2000, today.toString(), "Extra lessons", "", "Income", "", ""));
    l.transactions()
        .put(
            l.transaction(
                bank, "Expense", 5000, today.toString(), "Shop", "", "Groceries", "", ""));
    l.transactions()
        .put(l.transaction(bank, "Refund", 800, today.toString(), "Shop", "", "Groceries", "", ""));
    l.transactions()
        .put(
            l.transaction(
                bank, "Savings transfer", 4000, today.toString(), "", "", "Transfer", savings, ""));
    l.transactions()
        .put(
            l.transaction(
                euro, "Income", 9999, today.toString(), "Euro payer", "", "Income", "", ""));
    l.transactions()
        .put(
            l.transaction(
                bank,
                "Income",
                3000,
                today.minusMonths(1).toString(),
                "Earlier",
                "",
                "Income",
                "",
                ""));
    DashboardData data = new DashboardData(l, "RSD", YearMonth.from(today));
    assertEquals(12000, data.income[5]);
    assertEquals(4200, data.spending[5]);
    assertEquals(3000, data.income[4]);
    assertEquals(Long.valueOf(2000), data.incomeSources.get("Extra lessons"));
    assertFalse(data.incomeSources.containsKey("Euro payer"));
    assertEquals(Long.valueOf(4200), data.categories.get("Groceries"));
    assertEquals(24000, data.savings);
    assertEquals(0, data.allocated);
  }

  @Test
  public void refundOnlyPeriodRemainsNegativeAndGoalAllocationIsNotCashFlow() throws Exception {
    Ledger l = Ledger.empty();
    LocalDate today = LocalDate.now();
    String bank = l.addAccount("Bank", "RSD", "Bank", 10000, today);
    String savings = l.addAccount("Savings", "RSD", "Savings", 20000, today);
    l.transactions()
        .put(l.transaction(bank, "Refund", 800, today.toString(), "Shop", "", "Shopping", "", ""));
    Planning.putGoal(l, null, "Reserve", savings, 30000, 15000, "", 1);
    DashboardData data = new DashboardData(l, "RSD", YearMonth.now());
    assertEquals(-800, data.spending[5]);
    assertEquals(0, data.income[5]);
    assertEquals(15000, data.allocated);
    assertEquals(20000, data.savings);
  }
}
