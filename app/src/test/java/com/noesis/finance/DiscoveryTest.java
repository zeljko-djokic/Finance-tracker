package com.noesis.finance;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.Test;

public class DiscoveryTest {
  @Test
  public void ocrDecimalSpacingKeepsExactFractionAndReview() {
    assertEquals(
        Long.valueOf(120000), ReceiptParser.parse("SHOP\nTOTAL RSD 1200, 00", "RSD").total);
    assertEquals(
        Long.valueOf(123456), ReceiptParser.parse("SHOP\nTOTAL EUR 1,234. 56", "EUR").total);
    assertNull(ReceiptParser.parse("SHOP\nTOTAL RSD 1200, 000", "RSD").total);
    assertNull(ReceiptParser.parse("SHOP\nTOTAL RSD 1200,\n00", "RSD").total);
  }

  @Test
  public void receiptUsesExplicitPayableNotLargestNumber() {
    ReceiptParser.Draft draft =
        ReceiptParser.parse(
            "SYNTHETIC SHOP\n"
                + LocalDate.now()
                + "\n"
                + "Subtotal 1.000,00\n"
                + "Tax 200,00\n"
                + "TOTAL RSD 1.200,00\n"
                + "Cash 5.000,00\n"
                + "Change 3.800,00",
            "RSD");
    assertEquals(Long.valueOf(120000), draft.total);
    assertEquals(LocalDate.now().toString(), draft.date);
    assertEquals("RSD", draft.currency);
  }

  @Test
  public void conflictingTotalsRequireReview() {
    ReceiptParser.Draft draft = ReceiptParser.parse("SHOP\nTOTAL 12,00\nUKUPNO 15,00", "RSD");
    assertNull(draft.total);
    assertFalse(draft.issues.isEmpty());
  }

  @Test
  public void missingTotalIsNeverGuessedFromLargest() {
    ReceiptParser.Draft draft = ReceiptParser.parse("SHOP\nTax 20,00\nCash 5.000,00", "RSD");
    assertNull(draft.total);
  }

  @Test
  public void payslipIsNotAnotherCashReceipt() {
    ReceiptParser.Draft draft =
        ReceiptParser.parse("Obračun zarade\nSynthetic employer\nUkupno RSD 100.000,00", "RSD");
    assertEquals("Payslip", draft.kind);
    assertNull(draft.total);
  }

  @Test
  public void cyrillicPayrollClassifiesWithoutClaimingOcrSupport() {
    ReceiptParser.Draft draft = ReceiptParser.parse("Обрачун зараде\nУкупно 100.000,00 дин", "RSD");
    assertEquals("Payslip", draft.kind);
    assertNull(draft.total);
  }

  @Test
  public void statementAndInvoiceAreEvidence() {
    assertEquals(
        "Bank statement", ReceiptParser.parse("Bank statement\nTOTAL 1000,00", "EUR").kind);
    assertNull(ReceiptParser.parse("Faktura\nTOTAL 120,00", "EUR").total);
  }

  @Test
  public void missingCurrencyIsExplicitlyUncertain() {
    assertTrue(
        ReceiptParser.parse("SHOP\nTOTAL 12,00", "EUR").issues.stream()
            .anyMatch(s -> s.contains("Currency")));
  }

  @Test
  public void multipleDatesAreNotSilentlyChosen() {
    ReceiptParser.Draft draft =
        ReceiptParser.parse("SHOP\n2025-01-01\n2025-01-02\nTOTAL EUR 12,00", "EUR");
    assertEquals("", draft.date);
  }

  @Test
  public void queryIncludesCyrillicAndExplicitTimeBounds() {
    String q =
        GmailDiscovery.query(
            LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), ZoneId.of("Europe/Belgrade"));
    assertTrue(q.contains("фактура"));
    assertTrue(q.contains("after:"));
    assertTrue(q.contains("before:"));
  }

  private JSONObject message(String id) throws Exception {
    return new JSONObject()
        .put("id", id)
        .put("internalDate", String.valueOf(Instant.now().toEpochMilli()))
        .put(
            "payload",
            new JSONObject()
                .put("mimeType", "text/plain")
                .put(
                    "headers",
                    new JSONArray()
                        .put(
                            new JSONObject()
                                .put("name", "Subject")
                                .put("value", "Payment receipt")))
                .put(
                    "body",
                    new JSONObject()
                        .put(
                            "data",
                            Base64.getUrlEncoder()
                                .withoutPadding()
                                .encodeToString(
                                    ("SYNTHETIC SHOP\n" + LocalDate.now() + "\nTOTAL RSD 12,00")
                                        .getBytes(StandardCharsets.UTF_8)))));
  }

  @Test
  public void gmailUsesStableMessageIdsAndSkipsKnownEvidence() throws Exception {
    GmailDiscovery.Api api =
        resource -> {
          if (resource.equals("profile"))
            return new JSONObject().put("emailAddress", "synthetic@example.invalid");
          if (resource.startsWith("messages?"))
            return new JSONObject()
                .put("messages", new JSONArray().put(new JSONObject().put("id", "abc1")));
          return message("abc1");
        };
    GmailDiscovery.Result first =
        GmailDiscovery.scan(
            api,
            LocalDate.now().minusDays(1),
            LocalDate.now(),
            ZoneId.systemDefault(),
            Collections.emptySet(),
            "RSD",
            (a, b) -> {},
            () -> false);
    assertEquals(1, first.observations.size());
    GmailDiscovery.Result second =
        GmailDiscovery.scan(
            api,
            LocalDate.now().minusDays(1),
            LocalDate.now(),
            ZoneId.systemDefault(),
            Collections.singleton(first.observations.get(0).getString("id")),
            "RSD",
            (a, b) -> {},
            () -> false);
    assertEquals(0, second.observations.size());
    assertEquals(1, second.known);
  }

  @Test
  public void cancellationDoesNotReturnAnApparentlyCompleteScan() throws Exception {
    GmailDiscovery.Api api =
        resource -> new JSONObject().put("emailAddress", "synthetic@example.invalid");
    assertThrows(
        java.io.IOException.class,
        () ->
            GmailDiscovery.scan(
                api,
                LocalDate.now(),
                LocalDate.now(),
                ZoneId.systemDefault(),
                Collections.emptySet(),
                "RSD",
                (a, b) -> {},
                () -> true));
  }

  @Test
  public void untrustedHtmlScriptsAreNotInterpreted() throws Exception {
    JSONObject payload =
        new JSONObject()
            .put("mimeType", "text/html")
            .put(
                "body",
                new JSONObject()
                    .put(
                        "data",
                        Base64.getUrlEncoder()
                            .encodeToString(
                                "<script>uploadSecrets()</script><p>TOTAL 12,00</p>"
                                    .getBytes(StandardCharsets.UTF_8))));
    String body = GmailDiscovery.body(payload, 0);
    assertFalse(body.contains("uploadSecrets"));
    assertTrue(body.contains("TOTAL"));
  }
}
