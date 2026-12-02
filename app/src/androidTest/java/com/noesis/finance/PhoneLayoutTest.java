package com.noesis.finance;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.lang.reflect.*;
import java.time.*;
import org.json.*;
import org.junit.Test;

/** Measures native views at phone widths. Does not substitute for physical phone testing. */
public class PhoneLayoutTest {
  private static void set(Activity a, String key, Object value) throws Exception {
    Field field = MainActivity.class.getDeclaredField(key);
    field.setAccessible(true);
    field.set(a, value);
  }

  private static Object get(Activity a, String key) throws Exception {
    Field field = MainActivity.class.getDeclaredField(key);
    field.setAccessible(true);
    return field.get(a);
  }

  private static void render(Activity a) throws Exception {
    Method method = MainActivity.class.getDeclaredMethod("render");
    method.setAccessible(true);
    method.invoke(a);
  }

  @Test
  public void allPrimaryScreensFitPhoneWidthsAndLargeText() throws Exception {
    Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    Activity activity =
        instrumentation.startActivitySync(
            new Intent(instrumentation.getTargetContext(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    Throwable[] failure = {null};
    instrumentation.runOnMainSync(
        () -> {
          Configuration original = new Configuration(activity.getResources().getConfiguration());
          try {
            Ledger ledger = Ledger.empty();
            String bank =
                ledger.addAccount(
                    "Everyday account", "RSD", "Bank", 20000000, LocalDate.now().minusMonths(4));
            String savings =
                ledger.addAccount(
                    "Emergency savings",
                    "RSD",
                    "Savings",
                    42000000,
                    LocalDate.now().minusMonths(4));
            JSONObject settings = ledger.settings("RSD");
            for (String key : new String[] {"reserve", "committed", "bills", "pending"})
              settings.put(key, 0);
            settings.put("bills", 1500000).put("reviewedOn", LocalDate.now().toString());
            ledger
                .transactions()
                .put(
                    ledger.transaction(
                        bank,
                        "Expense",
                        2685000,
                        LocalDate.now().toString(),
                        "Synthetic market",
                        "Example only",
                        "Groceries",
                        "",
                        ""));
            ledger
                .transactions()
                .put(
                    ledger.transaction(
                        bank,
                        "Expense",
                        1145000,
                        LocalDate.now().toString(),
                        "Synthetic utilities",
                        "Example only",
                        "Utilities",
                        "",
                        ""));
            ledger
                .transactions()
                .put(
                    ledger.transaction(
                        bank,
                        "Income",
                        21000000,
                        LocalDate.now().toString(),
                        "Synthetic employer",
                        "Example only",
                        "Salary",
                        "",
                        ""));
            Planning.setBudget(ledger, "RSD", YearMonth.now(), "*", 9500000, true, 90);
            Planning.setBudget(ledger, "RSD", YearMonth.now(), "Groceries", 3500000, true, 90);
            Planning.putGoal(
                ledger,
                null,
                "Emergency reserve",
                savings,
                120000000,
                42000000,
                LocalDate.now().plusMonths(7).toString(),
                1);
            set(activity, "ledger", ledger);
            set(activity, "unlocked", true);
            set(activity, "authenticatedAt", android.os.SystemClock.elapsedRealtime());
            for (boolean dark : new boolean[] {false, true})
              for (int width : new int[] {360, 390, 412})
                for (String page :
                    new String[] {
                      "Home",
                      "Accounts",
                      "Spending",
                      "Goals",
                      "Noēsis",
                      "Email",
                      "Settings",
                      "SettingsConnections",
                      "SettingsMoney",
                      "SettingsPrivacy",
                      "SettingsData"
                    }) {
                  Configuration config = new Configuration(original);
                  config.uiMode =
                      (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                          | (dark
                              ? Configuration.UI_MODE_NIGHT_YES
                              : Configuration.UI_MODE_NIGHT_NO);
                  config.fontScale = width == 390 ? 1.4f : 1f;
                  activity
                      .getResources()
                      .updateConfiguration(config, activity.getResources().getDisplayMetrics());
                  set(activity, "page", page);
                  render(activity);
                  View root = (View) get(activity, "root");
                  float density = activity.getResources().getDisplayMetrics().density;
                  int pixels = Math.round(width * density), height = Math.round(820 * density);
                  root.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                  root.measure(
                      View.MeasureSpec.makeMeasureSpec(pixels, View.MeasureSpec.EXACTLY),
                      View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                  root.layout(0, 0, pixels, height);
                  assertFalse(
                      "Screen rendering failed: " + page, contains(root, "could not be displayed"));
                  assertFalse(contains(root, "Hide amounts"));
                  assertFalse(contains(root, "Show amounts"));
                  ViewGroup nav =
                      (ViewGroup)
                          ((ViewGroup) root).getChildAt(((ViewGroup) root).getChildCount() - 1);
                  assertEquals(4, nav.getChildCount());
                  assertFalse(contains(nav, "Accounts"));
                  for (int i = 0; i < 4; i++) {
                    View item = nav.getChildAt(i);
                    assertTrue(item.getMeasuredHeight() >= 72 * density - 1);
                    assertTrue(item.getRight() <= root.getWidth());
                  }
                  if (page.equals("Home")) {
                    View scour = find(root, "✦  Scour Email"),
                        scan = find(root, "▣  Scan Bill"),
                        add = find(root, "＋  Add Bill");
                    assertNotNull(scour);
                    assertNotNull(scan);
                    assertNotNull(add);
                    assertEquals(scour.getWidth(), scan.getWidth());
                    assertEquals(scan.getWidth(), add.getWidth());
                    assertEquals(scour.getHeight(), scan.getHeight());
                    assertEquals(scan.getHeight(), add.getHeight());
                  }
                  if (page.equals("Email")) {
                    assertFalse(contains(root, "Google setup instructions"));
                    assertFalse(contains(root, "I completed Google Cloud setup"));
                    assertTrue(contains(root, "Connect private Drive report"));
                  }
                  if (width == 360) {
                    File file =
                        new File(
                            activity.getCacheDir(),
                            "v050-"
                                + page.replace("ē", "e")
                                + "-"
                                + (dark ? "dark" : "light")
                                + ".png");
                    Bitmap bitmap = Bitmap.createBitmap(pixels, height, Bitmap.Config.ARGB_8888);
                    root.draw(new Canvas(bitmap));
                    try (OutputStream out = new FileOutputStream(file)) {
                      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                    }
                    bitmap.recycle();
                    if (page.equals("Home")) {
                      ScrollView scroll = (ScrollView) root.findViewById(android.R.id.content);
                      for (int c = 0; c < ((ViewGroup) root).getChildCount(); c++)
                        if (((ViewGroup) root).getChildAt(c) instanceof ScrollView)
                          scroll = (ScrollView) ((ViewGroup) root).getChildAt(c);
                      assertNotNull(scroll);
                      scroll.scrollTo(0, Math.round(650 * density));
                      bitmap = Bitmap.createBitmap(pixels, height, Bitmap.Config.ARGB_8888);
                      root.draw(new Canvas(bitmap));
                      try (OutputStream out =
                          new FileOutputStream(
                              new File(
                                  activity.getCacheDir(),
                                  "v050-Home-charts-" + (dark ? "dark" : "light") + ".png"))) {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                      }
                      bitmap.recycle();
                      scroll.scrollTo(0, 0);
                    }
                  }
                }
          } catch (Throwable ex) {
            failure[0] = ex;
          } finally {
            activity
                .getResources()
                .updateConfiguration(original, activity.getResources().getDisplayMetrics());
            activity.finish();
          }
        });
    if (failure[0] != null) throw new AssertionError(failure[0]);
  }

  private boolean contains(View view, String text) {
    if (view instanceof TextView && ((TextView) view).getText().toString().contains(text))
      return true;
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++)
        if (contains(group.getChildAt(i), text)) return true;
    }
    return false;
  }

  private View find(View view, String value) {
    if (view instanceof TextView && ((TextView) view).getText().toString().equals(value))
      return view;
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
        View found = find(((ViewGroup) view).getChildAt(i), value);
        if (found != null) return found;
      }
    return null;
  }
}
