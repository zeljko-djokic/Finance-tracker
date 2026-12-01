package com.noesis.finance;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Arrays;
import org.json.*;
import org.junit.Test;

public class ImportAndBackupTest {
  private Ledger sample() throws Exception {
    Ledger l = Ledger.empty();
    l.addAccount("Synthetic", "EUR", "Bank", 50000, LocalDate.now().minusDays(30));
    return l;
  }

  private String account(Ledger l) throws Exception {
    return l.accounts().getJSONObject(0).getString("id");
  }

  private String row(String id, String amount) {
    return id + "," + LocalDate.now() + ",Expense," + amount + ",Shop,Example,Other\n";
  }

  @Test
  public void repeatedImportIsIdempotent() throws Exception {
    Ledger l = sample();
    String csv = StatementCsv.HEADER + "\n" + row("one", "18.00");
    StatementCsv.Result first = StatementCsv.parse(csv, l, account(l));
    for (JSONObject t : first.rows) l.transactions().put(t);
    StatementCsv.Result second = StatementCsv.parse(csv, l, account(l));
    assertEquals(0, second.rows.size());
    assertEquals(1, second.repeats);
    assertEquals(48200, l.balance("EUR"));
  }

  @Test
  public void identicalPurchasesWithDifferentIdsSurvive() throws Exception {
    Ledger l = sample();
    StatementCsv.Result result =
        StatementCsv.parse(
            StatementCsv.HEADER + "\n" + row("one", "18.00") + row("two", "18.00"), l, account(l));
    assertEquals(2, result.rows.size());
    assertEquals(1, result.possibleDuplicates);
  }

  @Test
  public void duplicateWithinFileIsIdempotent() throws Exception {
    Ledger l = sample();
    StatementCsv.Result r =
        StatementCsv.parse(
            StatementCsv.HEADER + "\n" + row("one", "18.00") + row("one", "18.00"), l, account(l));
    assertEquals(1, r.rows.size());
    assertEquals(1, r.repeats);
  }

  @Test
  public void conflictingSourceIdFailsClosed() throws Exception {
    Ledger l = sample();
    assertThrows(
        IOException.class,
        () ->
            StatementCsv.parse(
                StatementCsv.HEADER + "\n" + row("one", "18.00") + row("one", "19.00"),
                l,
                account(l)));
    assertEquals(0, l.transactions().length());
  }

  @Test
  public void remoteConflictWithExistingSourceRejected() throws Exception {
    Ledger l = sample();
    String csv = StatementCsv.HEADER + "\n" + row("one", "18.00");
    for (JSONObject t : StatementCsv.parse(csv, l, account(l)).rows) l.transactions().put(t);
    assertThrows(
        IOException.class,
        () -> StatementCsv.parse(StatementCsv.HEADER + "\n" + row("one", "20.00"), l, account(l)));
    assertEquals(48200, l.balance("EUR"));
  }

  @Test
  public void quotedSerbianAmountAndDate() throws Exception {
    Ledger l = sample();
    String date =
        LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu."));
    StatementCsv.Result r =
        StatementCsv.parse(
            StatementCsv.HEADER
                + "\nabc,"
                + date
                + ",Expense,\"1.234,56\",\"Shop, RS\",\"two\nlines\",Other",
            l,
            account(l));
    assertEquals(123456, r.rows.get(0).getLong("amount"));
    assertEquals("two\nlines", r.rows.get(0).getString("description"));
  }

  @Test
  public void malformedImportNeverPartiallyMutatesLedger() throws Exception {
    Ledger l = sample();
    assertThrows(
        Exception.class,
        () ->
            StatementCsv.parse(
                StatementCsv.HEADER + "\n" + row("one", "18.00") + "bad,row", l, account(l)));
    assertEquals(0, l.transactions().length());
  }

  @Test
  public void unclosedQuoteRejected() throws Exception {
    Ledger l = sample();
    assertThrows(
        IOException.class,
        () -> StatementCsv.parse(StatementCsv.HEADER + "\n\"broken", l, account(l)));
  }

  @Test
  public void portableRestoreRoundTrip() throws Exception {
    Ledger l = sample();
    l.transactions()
        .put(
            l.transaction(
                account(l),
                "Income",
                1800,
                LocalDate.now().toString(),
                "Student",
                "Synthetic",
                "Other",
                "",
                ""));
    byte[] original = l.data.toString().getBytes(StandardCharsets.UTF_8);
    char[] password = "synthetic-test-password".toCharArray();
    byte[] backup = BackupCodec.encrypt(original, password);
    assertFalse(new String(backup, StandardCharsets.ISO_8859_1).contains("Student"));
    Ledger restored =
        new Ledger(
            new JSONObject(
                new String(BackupCodec.decrypt(backup, password), StandardCharsets.UTF_8)));
    assertEquals(51800, restored.balance("EUR"));
    assertEquals(l.data.toString(), restored.data.toString());
  }

  @Test
  public void passwordAndTamperChecks() throws Exception {
    byte[] backup =
        BackupCodec.encrypt(
            "{}".getBytes(StandardCharsets.UTF_8), "test-password-123".toCharArray());
    assertThrows(
        java.security.GeneralSecurityException.class,
        () -> BackupCodec.decrypt(backup, "wrong-password-123".toCharArray()));
    backup[backup.length - 1] ^= 1;
    assertThrows(
        java.security.GeneralSecurityException.class,
        () -> BackupCodec.decrypt(backup, "test-password-123".toCharArray()));
  }

  @Test
  public void randomSaltAndNonce() throws Exception {
    char[] p = "test-password-123".toCharArray();
    assertFalse(
        Arrays.equals(
            BackupCodec.encrypt(new byte[] {1}, p), BackupCodec.encrypt(new byte[] {1}, p)));
  }

  @Test
  public void truncatedBackupRejected() {
    assertThrows(
        Exception.class,
        () -> BackupCodec.decrypt(new byte[] {1, 2}, "test-password-123".toCharArray()));
  }

  @Test
  public void weakPasswordRejected() {
    assertThrows(
        IllegalArgumentException.class,
        () -> BackupCodec.encrypt(new byte[] {1}, "short".toCharArray()));
  }

  @Test
  public void inputLimitEnforced() {
    InputStream in =
        new InputStream() {
          int count;

          public int read() {
            return count++ < BackupCodec.MAX_BYTES + 200 ? 0 : -1;
          }
        };
    assertThrows(IOException.class, () -> BackupCodec.readLimited(in));
  }
}
