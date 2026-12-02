package com.noesis.finance;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.*;
import java.util.*;
import org.json.*;

/** Plan deduplicated alerts in the same encrypted commit as the financial change. */
public final class BudgetNotifications {
  public static final String CHANNEL = "budget_warnings";

  public static final class Alert {
    final String key, title, text;

    Alert(String k, String t, String body) {
      key = k;
      title = t;
      text = body;
    }
  }

  public static List<Alert> plan(Context context, Ledger ledger, LocalDate today, LocalTime time)
      throws JSONException {
    List<Alert> out = new ArrayList<>();
    JSONObject prefs = ledger.data.optJSONObject("preferences");
    if (prefs == null || !prefs.optBoolean("budgetNotifications", false)) return out;
    if (Build.VERSION.SDK_INT >= 33
        && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return out;
    NotificationManager manager = context.getSystemService(NotificationManager.class);
    if (!manager.areNotificationsEnabled()) return out;
    NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
    if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE)
      return out;
    for (BudgetPolicy.Signal signal : BudgetPolicy.evaluate(ledger, today, time)) {
      String label =
          signal.category.equals(Planning.OVERALL) ? "Monthly budget" : signal.category + " budget";
      out.add(
          new Alert(
              signal.key,
              label + " · " + signal.status.state,
              Money.format(signal.status.spent, signal.currency)
                  + " spent of "
                  + Money.format(signal.status.limit, signal.currency)
                  + ". Based on manually confirmed records."));
    }
    return out;
  }

  public static void post(Context context, List<Alert> alerts) {
    NotificationManager manager = context.getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel(
            CHANNEL, "Budget warnings", NotificationManager.IMPORTANCE_DEFAULT));
    for (Alert alert : alerts) {
      Intent intent =
          new Intent(context, MainActivity.class)
              .putExtra("destination", "Spending")
              .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
      PendingIntent pending =
          PendingIntent.getActivity(
              context,
              alert.key.hashCode(),
              intent,
              PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
      Notification publicView =
          new Notification.Builder(context, CHANNEL)
              .setSmallIcon(R.drawable.ic_notification)
              .setContentTitle("Noēsis Finance")
              .setContentText("A budget needs review. Unlock to view.")
              .build();
      Notification notification =
          new Notification.Builder(context, CHANNEL)
              .setSmallIcon(R.drawable.ic_notification)
              .setContentTitle(alert.title)
              .setContentText(alert.text)
              .setStyle(new Notification.BigTextStyle().bigText(alert.text))
              .setContentIntent(pending)
              .setAutoCancel(true)
              .setOnlyAlertOnce(true)
              .setVisibility(Notification.VISIBILITY_PRIVATE)
              .setPublicVersion(publicView)
              .build();
      try {
        manager.notify(alert.key.hashCode(), notification);
      } catch (SecurityException ignored) {
        /* Permission may be revoked between planning and delivery. No sensitive logging. */
      }
    }
  }
}
