package com.noesis.finance;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import org.json.*;
import org.junit.Test;

/**
 * Real local content-provider IO, synthetic data and isolated storage/key. Not live Drive consent.
 */
public class FeedInterfaceTest {
  private Object get(Activity a, String name) throws Exception {
    Field f = MainActivity.class.getDeclaredField(name);
    f.setAccessible(true);
    return f.get(a);
  }

  private void set(Activity a, String name, Object value) throws Exception {
    Field f = MainActivity.class.getDeclaredField(name);
    f.setAccessible(true);
    f.set(a, value);
  }

  private void call(Activity a, String name) throws Exception {
    Method m = MainActivity.class.getDeclaredMethod(name);
    m.setAccessible(true);
    m.invoke(a);
  }

  private int edits(View v) {
    int count = v instanceof EditText ? 1 : 0;
    if (v instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++)
        count += edits(((ViewGroup) v).getChildAt(i));
    return count;
  }

  private void await(Instrumentation i, Activity a) throws Exception {
    for (int n = 0; n < 150; n++) {
      i.waitForIdleSync();
      boolean[] busy = {true};
      i.runOnMainSync(
          () -> {
            try {
              busy[0] = (Boolean) get(a, "busy");
            } catch (Exception e) {
              throw new RuntimeException(e);
            }
          });
      if (!busy[0]) return;
      Thread.sleep(100);
    }
    fail("Feed operation did not finish");
  }

  @Test
  public void privateFeedRefreshApprovalScreenAndManualRequestRoundTrip() throws Exception {
    Instrumentation i = InstrumentationRegistry.getInstrumentation();
    Context target = i.getTargetContext();
    File base = new File(target.getNoBackupFilesDir(), "instrumentation-feed-ui");
    base.mkdirs();
    Context isolated =
        new ContextWrapper(target) {
          @Override
          public File getNoBackupFilesDir() {
            return base;
          }

          @Override
          public SharedPreferences getSharedPreferences(String name, int mode) {
            return target.getSharedPreferences("synthetic-feed-ui-" + name, mode);
          }
        };
    LedgerRepository repository =
        new LedgerRepository(isolated, "noesis.finance.feed-ui-test", false);
    repository.delete();
    File directory = new File(target.getCacheDir(), "receipt-capture");
    directory.mkdirs();
    File source = new File(directory, "synthetic-ai-feed.json");
    JSONObject account =
        new JSONObject()
            .put("id", "synthetic-account")
            .put("name", "Synthetic discovered bank")
            .put("currency", "RSD")
            .put("kind", "Bank")
            .put("openingMinor", 100000)
            .put("openingDate", LocalDate.now().minusDays(2).toString())
            .put(
                "sources",
                new JSONArray()
                    .put(
                        new JSONObject()
                            .put("id", "synthetic:statement")
                            .put("summary", "Explicit synthetic opening balance")))
            .put("uncertainties", new JSONArray());
    JSONObject feed =
        new JSONObject()
            .put("schema", ReviewFeed.SCHEMA)
            .put("generatedAt", Instant.now().toString())
            .put("accounts", new JSONArray().put(account))
            .put("transactions", new JSONArray());
    try (OutputStream out = new FileOutputStream(source)) {
      out.write(feed.toString().getBytes(StandardCharsets.UTF_8));
    }
    android.net.Uri uri =
        androidx.core.content.FileProvider.getUriForFile(
            target, "com.noesis.finance.capture", source);
    Activity a =
        i.startActivitySync(
            new Intent(target, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    Throwable[] error = {null};
    try {
      i.runOnMainSync(
          () -> {
            try {
              set(a, "ledger", Ledger.empty());
              set(a, "repository", repository);
              set(a, "unlocked", true);
              set(a, "authenticatedAt", android.os.SystemClock.elapsedRealtime());
              call(a, "render");
              Method m =
                  MainActivity.class.getDeclaredMethod(
                      "refreshAiFeed", android.net.Uri.class, boolean.class);
              m.setAccessible(true);
              m.invoke(a, uri, false);
            } catch (Throwable e) {
              error[0] = e;
            }
          });
      if (error[0] != null) throw new AssertionError(error[0]);
      await(i, a);
      i.runOnMainSync(
          () -> {
            try {
              Ledger l = (Ledger) get(a, "ledger");
              assertNotNull(l.data.optJSONObject("aiFeed"));
              assertEquals(0, l.accounts().length());
              call(a, "accountForm");
              assertEquals(0, edits((View) get(a, "root")));
              call(a, "scourEmail");
            } catch (Throwable e) {
              error[0] = e;
            }
          });
      if (error[0] != null) throw new AssertionError(error[0]);
      await(i, a);
      JSONObject written;
      try (InputStream in = new FileInputStream(source)) {
        written = new JSONObject(new String(BackupCodec.readLimited(in), StandardCharsets.UTF_8));
      }
      assertEquals("pending", written.getJSONObject("scanRequest").getString("status"));
      assertEquals(
          100000, written.getJSONArray("accounts").getJSONObject(0).getLong("openingMinor"));
      assertEquals(0, repository.load().accounts().length());
    } finally {
      i.runOnMainSync(a::finish);
      repository.delete();
      source.delete();
    }
  }
}
