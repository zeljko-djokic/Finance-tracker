package com.noesis.finance;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.lang.reflect.*;
import java.time.LocalDate;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Synthetic UI previews inject in-memory test data only. They do not claim successful
 * authentication.
 */
public class InterfaceTest {
  private void field(Activity activity, String name, Object value) throws Exception {
    Field f = MainActivity.class.getDeclaredField(name);
    f.setAccessible(true);
    f.set(activity, value);
  }

  private void call(Activity activity, String name) throws Exception {
    Method m = MainActivity.class.getDeclaredMethod(name);
    m.setAccessible(true);
    m.invoke(activity);
  }

  private Object field(Activity activity, String name) throws Exception {
    Field f = MainActivity.class.getDeclaredField(name);
    f.setAccessible(true);
    return f.get(activity);
  }

  @Test
  public void syntheticPhoneLayoutAndLock() throws Exception {
    android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    Activity activity =
        instrumentation.startActivitySync(
            new Intent(instrumentation.getTargetContext(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    Throwable[] failure = {null};
    instrumentation.runOnMainSync(
        () -> {
          try {
            assertTrue(
                (activity.getWindow().getAttributes().flags
                        & WindowManager.LayoutParams.FLAG_SECURE)
                    != 0);
            assertNull(field(activity, "ledger"));
            assertEquals(false, field(activity, "unlocked"));
            Ledger ledger = Ledger.empty();
            ledger.addAccount("Synthetic account", "RSD", "Bank", 15000000, LocalDate.now());
            JSONObject settings = ledger.settings("RSD");
            settings
                .put("reserve", 5000000)
                .put("bills", 1000000)
                .put("pending", 0)
                .put("committed", 1000000)
                .put("reviewedOn", LocalDate.now().toString());
            field(activity, "ledger", ledger);
            field(activity, "unlocked", true);

            call(activity, "render");
            View root = (View) field(activity, "root");
            assertTrue(contains(root, "SAFE TO SPEND"));
            assertTrue(contains(root, "Scour Email"));
            render(root, new File(activity.getCacheDir(), "synthetic-overview.png"));
            ViewGroup navigation =
                (ViewGroup) ((ViewGroup) root).getChildAt(((ViewGroup) root).getChildCount() - 1);
            assertEquals(4, navigation.getChildCount());
            for (int i = 0; i < 4; i++)
              assertTrue(navigation.getChildAt(i).getRight() <= root.getWidth());
            android.content.res.Configuration original =
                new android.content.res.Configuration(activity.getResources().getConfiguration());
            android.content.res.Configuration dark =
                new android.content.res.Configuration(original);
            dark.uiMode =
                (dark.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    | android.content.res.Configuration.UI_MODE_NIGHT_YES;
            activity
                .getResources()
                .updateConfiguration(dark, activity.getResources().getDisplayMetrics());
            call(activity, "render");
            render(
                (View) field(activity, "root"),
                new File(activity.getCacheDir(), "synthetic-overview-dark.png"));
            activity
                .getResources()
                .updateConfiguration(original, activity.getResources().getDisplayMetrics());
            field(activity, "page", "Goals");
            call(activity, "render");
            assertTrue(contains((View) field(activity, "root"), "Goals"));
            call(activity, "lock");
            assertEquals(false, field(activity, "unlocked"));
            assertNull(field(activity, "ledger"));
            assertTrue(hasScanner((View) field(activity, "root")));
            assertFalse(contains((View) field(activity, "root"), "Unlock"));
          } catch (Throwable ex) {
            failure[0] = ex;
          } finally {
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

  private boolean hasScanner(View view) {
    if (view instanceof FingerprintView) return true;
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
        if (hasScanner(((ViewGroup) view).getChildAt(i))) return true;
    return false;
  }

  private void render(View view, File output) throws Exception {
    int width = Math.round(360 * view.getResources().getDisplayMetrics().density),
        height = Math.round(720 * view.getResources().getDisplayMetrics().density);
    view.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
    view.layout(0, 0, width, height);
    Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    view.draw(new Canvas(image));
    try (OutputStream out = new FileOutputStream(output)) {
      image.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
    image.recycle();
  }
}
