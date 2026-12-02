package com.noesis.finance;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.time.*;
import org.json.*;
import org.junit.Test;

public class CaptureAndAlertsTest {
  @Test
  public void bundledOcrReadsSyntheticReceiptWithoutCloud() throws Exception {
    Bitmap image = Bitmap.createBitmap(1100, 600, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(image);
    canvas.drawColor(Color.WHITE);
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setColor(Color.BLACK);
    paint.setTextSize(48);
    paint.setTypeface(Typeface.MONOSPACE);
    String[] lines = {
      "SYNTHETIC SHOP",
      LocalDate.now().toString(),
      "SUBTOTAL RSD 1000,00",
      "TAX RSD 200,00",
      "TOTAL RSD 1200,00",
      "CASH RSD 5000,00"
    };
    for (int i = 0; i < lines.length; i++) canvas.drawText(lines[i], 40, 70 + i * 75, paint);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    image.compress(Bitmap.CompressFormat.PNG, 100, out);
    image.recycle();
    String text = ReceiptOcr.recognize(out.toByteArray(), 0);
    assertTrue(text.toUpperCase(java.util.Locale.ROOT).contains("TOTAL"));
    ReceiptParser.Draft draft = ReceiptParser.parse(text, "RSD");
    try (OutputStream saved =
        new FileOutputStream(
            new File(
                InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(),
                "synthetic-ocr-result.txt"))) {
      saved.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    assertEquals("Synthetic OCR text: " + text, Long.valueOf(120000), draft.total);
  }

  @Test
  public void budgetNotificationPostsToChannelAndUsesLockedPublicContent() throws Exception {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    NotificationManager manager = context.getSystemService(NotificationManager.class);
    org.junit.Assume.assumeTrue("Device notifications disabled", manager.areNotificationsEnabled());
    if (android.os.Build.VERSION.SDK_INT >= 33)
      org.junit.Assume.assumeTrue(
          context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
              == android.content.pm.PackageManager.PERMISSION_GRANTED);
    Ledger ledger = Ledger.empty();
    String account = ledger.addAccount("Synthetic", "RSD", "Cash", 100000, LocalDate.now());
    JSONObject settings = ledger.settings("RSD");
    for (String key : new String[] {"reserve", "committed", "bills", "pending"})
      settings.put(key, 0);
    settings.put("reviewedOn", LocalDate.now().toString());
    ledger.data.put(
        "preferences",
        new JSONObject().put("budgetNotifications", true).put("quietStart", 0).put("quietEnd", 0));
    Planning.setBudget(ledger, "RSD", YearMonth.now(), "*", 10000, true, 90);
    ledger
        .transactions()
        .put(
            ledger.transaction(
                account,
                "Expense",
                9500,
                LocalDate.now().toString(),
                "Synthetic",
                "Test only",
                "Other",
                "",
                ""));
    java.util.List<BudgetNotifications.Alert> alerts =
        BudgetNotifications.plan(context, ledger, LocalDate.now(), LocalTime.NOON);
    assertEquals(1, alerts.size());
    BudgetNotifications.post(context, alerts);
    try {
      boolean found = false;
      for (android.service.notification.StatusBarNotification item :
          manager.getActiveNotifications())
        if (item.getId() == alerts.get(0).key.hashCode()) {
          found = true;
          assertEquals(Notification.VISIBILITY_PRIVATE, item.getNotification().visibility);
          assertNotNull(item.getNotification().publicVersion);
        }
      assertTrue(found);
      assertEquals(
          0, BudgetNotifications.plan(context, ledger, LocalDate.now(), LocalTime.NOON).size());
    } finally {
      manager.cancel(alerts.get(0).key.hashCode());
    }
  }
}
