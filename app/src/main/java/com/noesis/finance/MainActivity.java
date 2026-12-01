package com.noesis.finance;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricPrompt;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Native UI. Financial calculations, parsing, crypto and storage live outside this Activity. */
public class MainActivity extends Activity {
  private LedgerRepository repository;
  private Ledger ledger;
  private LinearLayout root, body;
  private String page = "Overview", currency = "RSD", importAccount = "";
  private boolean hidden = true,
      unlocked = false,
      authenticating = false,
      picker = false,
      busy = false;
  private long authenticatedAt;
  private android.net.Uri deferredUri;
  private int deferredRequest;
  private int bg, panel, fg, muted, accent, warning;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private CancellationSignal biometricCancel;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable expire = () -> lock();
  private static final int AUTH = 100, EXPORT = 11, BACKUP = 12, RESTORE = 13, IMPORT = 14;

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    repository = new LedgerRepository(this);
    colors();
    lockedScreen("Unlock your private financial ledger");
  }

  private void colors() {
    boolean dark =
        (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    bg = dark ? 0xff101820 : 0xfff2f5f6;
    panel = dark ? 0xff1d2b36 : 0xffffffff;
    fg = dark ? 0xffedf4f6 : 0xff172b38;
    muted = dark ? 0xffb6c8d0 : 0xff4c626e;
    accent = dark ? 0xff75d8bc : 0xff006e58;
    warning = dark ? 0xffffc27b : 0xff865000;
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (unlocked && SystemClock.elapsedRealtime() - authenticatedAt >= sessionLimit()) lock();
    if (!unlocked && !authenticating) lockedScreen("Unlock your private financial ledger");
  }

  @Override
  protected void onStop() {
    super.onStop();
    if (!picker && !authenticating) lock();
  }

  @Override
  protected void onDestroy() {
    handler.removeCallbacks(expire);
    if (biometricCancel != null) biometricCancel.cancel();
    worker.shutdown();
    super.onDestroy();
  }

  private final java.util.List<Dialog> dialogs = new java.util.ArrayList<>();

  private AlertDialog.Builder alert() {
    return new AlertDialog.Builder(this) {
      @Override
      public AlertDialog create() {
        AlertDialog d = super.create();
        dialogs.add(d);
        return d;
      }
    };
  }

  private void lock() {
    for (Dialog d : dialogs) if (d.isShowing()) d.dismiss();
    dialogs.clear();
    unlocked = false;
    ledger = null;
    hidden = true;
    handler.removeCallbacks(expire);
    if (!isFinishing())
      lockedScreen(
          "Ledger locked. Authentication is required again after leaving the app or the configured"
              + " timeout.");
  }

  private long sessionLimit() {
    return (ledger == null ? 5 : ledger.data.optInt("lockMinutes", 5)) * 60_000L;
  }

  private void lockedScreen(String message) {
    colors();
    root = column();
    root.setPadding(dp(24), dp(40), dp(24), dp(24));
    root.setBackgroundColor(bg);
    root.addView(text("NOĒSIS FINANCE", 27, fg));
    root.addView(text(message, 16, muted));
    root.addView(button("Unlock", this::authenticate));
    setContentView(root);
  }

  private void authenticate() {
    KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
    if (!km.isDeviceSecure()) {
      lockedScreen(
          "Set a secure device PIN, password or pattern in Android settings before storing"
              + " financial data.");
      return;
    }
    authenticating = true;
    if (Build.VERSION.SDK_INT >= 30) {
      biometricCancel = new CancellationSignal();
      new BiometricPrompt.Builder(this)
          .setTitle("Unlock Noēsis Finance")
          .setSubtitle("Device authentication protects your ledger")
          .setAllowedAuthenticators(
              android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
                  | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
          .build()
          .authenticate(
              biometricCancel,
              getMainExecutor(),
              new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                  authenticated();
                }

                @Override
                public void onAuthenticationError(int code, CharSequence message) {
                  authenticating = false;
                  lockedScreen("Authentication was not completed. Your ledger remains locked.");
                }
              });
    } else {
      Intent intent =
          km.createConfirmDeviceCredentialIntent("Noēsis Finance", "Unlock your financial ledger");
      if (intent != null) startActivityForResult(intent, AUTH);
      else {
        authenticating = false;
        lockedScreen("Device authentication is unavailable.");
      }
    }
  }

  private void authenticated() {
    authenticating = false;
    try {
      ledger = repository.load();
      unlocked = true;
      authenticatedAt = SystemClock.elapsedRealtime();
      handler.postDelayed(expire, sessionLimit());
      render();
      if (deferredUri != null) {
        android.net.Uri uri = deferredUri;
        int request = deferredRequest;
        deferredUri = null;
        handleDocument(request, uri);
      }
    } catch (Exception ex) {
      ledger = null;
      unlocked = true;
      authenticatedAt = SystemClock.elapsedRealtime();
      handler.postDelayed(expire, 300_000);
      lockedScreen("Ledger could not be opened. Data preserved. " + safeMessage(ex));
      root.addView(button("Restore portable encrypted backup", () -> document(RESTORE)));
    }
  }

  private String safeMessage(Exception ex) {
    if (ex instanceof android.security.keystore.UserNotAuthenticatedException)
      return "Authenticate again to access the encryption key.";
    if (ex instanceof javax.crypto.AEADBadTagException)
      return "Integrity validation failed. Restore a verified backup.";
    return ex instanceof IllegalArgumentException || ex instanceof IOException
        ? Objects.toString(ex.getMessage(), "Operation failed")
        : "Operation failed; no financial content was logged.";
  }

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private LinearLayout column() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  private TextView text(String value, int size, int color) {
    TextView v = new TextView(this);
    v.setText(value);
    v.setTextSize(size);
    v.setTextColor(color);
    v.setPadding(0, dp(5), 0, dp(5));
    return v;
  }

  private Button button(String label, Runnable run) {
    Button v = new Button(this);
    v.setText(label);
    v.setAllCaps(false);
    v.setTextSize(14);
    v.setTextColor(fg);
    v.setPadding(dp(8), dp(4), dp(8), dp(4));
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(panel);
    shape.setCornerRadius(dp(12));
    v.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3075d8bc), shape, null));
    v.setMinHeight(dp(48));
    v.setOnClickListener(
        x -> {
          if (!busy || label.equals("Lock") || label.equals("Unlock")) run.run();
        });
    return v;
  }

  private EditText input(String hint, String value, boolean number) {
    EditText v = new EditText(this);
    v.setHint(hint);
    v.setSaveEnabled(false);
    v.setContentDescription(hint);
    v.setText(value);
    v.setTextColor(fg);
    v.setHintTextColor(muted);
    if (number)
      v.setInputType(
          InputType.TYPE_CLASS_NUMBER
              | InputType.TYPE_NUMBER_FLAG_DECIMAL
              | InputType.TYPE_NUMBER_FLAG_SIGNED);
    return v;
  }

  private Spinner spinner(String[] values) {
    Spinner v = new Spinner(this);
    v.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, values));
    v.setMinimumHeight(dp(48));
    return v;
  }

  private String money(long amount) {
    return hidden ? "•••• " + currency : Money.format(amount, currency);
  }

  private void card(String label, String value, String note) {
    LinearLayout box = column();
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(panel);
    shape.setCornerRadius(dp(16));
    box.setBackground(shape);
    box.setPadding(dp(16), dp(12), dp(16), dp(12));
    box.addView(text(label, 15, muted));
    int stateColor =
        value.equals("Important financial issue")
            ? (bg == 0xff101820 ? 0xffffb4ab : 0xffb3261e)
            : value.contains("Insufficient")
                    || value.equals("Financial review recommended")
                    || value.startsWith("-")
                ? warning
                : accent;
    TextView primary = text(value, label.equals("Financial status") ? 20 : 26, stateColor);
    primary.setTypeface(null, Typeface.BOLD);
    box.addView(primary);
    box.addView(text(note, 14, muted));
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = dp(12);
    body.addView(box, p);
  }

  private void render() {
    if (!unlocked || ledger == null) return;
    colors();
    root = column();
    root.setBackgroundColor(bg);
    root.setPadding(dp(16), dp(12), dp(16), dp(8));
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets a = i.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(dp(16) + a.left, dp(12) + a.top, dp(16) + a.right, dp(8) + a.bottom);
          }
          return i;
        });
    root.addView(text("NOĒSIS  /  FINANCE", 23, fg));
    LinearLayout top = new LinearLayout(this);
    top.addView(
        button(
            currency,
            () -> {
              currency = currency.equals("RSD") ? "EUR" : "RSD";
              render();
            }),
        new LinearLayout.LayoutParams(0, -2, 1));
    top.addView(
        button(
            hidden ? "Show amounts" : "Hide amounts",
            () -> {
              hidden = !hidden;
              render();
            }),
        new LinearLayout.LayoutParams(0, -2, 1));
    top.addView(button("Lock", this::lock), new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(top);
    ScrollView scroll = new ScrollView(this);
    body = column();
    scroll.addView(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    try {
      switch (page) {
        case "Ledger":
          showLedger();
          break;
        case "Actions":
          showActions();
          break;
        case "Future":
          showFuture();
          break;
        case "Noēsis":
          showNoesis();
          break;
        default:
          overview();
      }
    } catch (Exception ex) {
      body.addView(text("Data could not be displayed. " + safeMessage(ex), 16, warning));
    }
    LinearLayout tabs = new LinearLayout(this);
    for (String name : new String[] {"Overview", "Ledger", "Actions", "Future", "Noēsis"}) {
      Button tab =
          button(
              name,
              () -> {
                page = name;
                render();
              });
      tab.setContentDescription(name + (page.equals(name) ? ", selected" : ""));
      tab.setTextSize(12);
      tab.setMinWidth(0);
      tab.setMinimumWidth(0);
      tab.setPadding(dp(2), dp(4), dp(2), dp(4));
      tab.setSelected(page.equals(name));
      if (page.equals(name)) {
        tab.setTypeface(null, Typeface.BOLD);
        tab.setTextColor(accent);
      }
      tabs.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
    }
    root.addView(tabs);
    setContentView(root);
    root.requestApplyInsets();
  }

  private void overview() throws Exception {
    boolean ready = ledger.complete(currency, LocalDate.now());
    long safe = ledger.safeToSpend(currency);
    card(
        "Financial status",
        !ready
            ? "Insufficient or outdated data"
            : safe < 0 ? "Important financial issue" : "Financial review recommended",
        !ready
            ? "Confirm every account and reservations at least weekly. Connections are not active."
            : safe < 0
                ? "Recorded funds do not cover protected funds and obligations."
                : "Manual records confirmed. Missing bank transactions cannot be detected.");
    card(
        "Safe to spend",
        ready ? money(safe) : "Not established",
        "Recorded balance minus reserve, committed savings, pending expenses and unpaid"
            + " obligations. Negative means shortfall.");
    card(
        "Recorded liquid assets",
        money(ledger.balance(currency)),
        "Accounts in " + currency + "; currencies are never silently combined.");
    long income = ledger.flow(currency, "Income", YearMonth.now()),
        expenses = ledger.flow(currency, "Expense", YearMonth.now()),
        returns =
            Math.addExact(
                ledger.flow(currency, "Refund", YearMonth.now()),
                ledger.flow(currency, "Reimbursement", YearMonth.now()));
    card(
        "Monthly cash flow",
        money(Math.addExact(Math.subtractExact(income, expenses), returns)),
        "Income "
            + money(income)
            + " · expenses "
            + money(expenses)
            + " · refunds/reimbursements "
            + money(returns)
            + ". Transfers excluded.");
    JSONObject s = ledger.settings(currency);
    card(
        "Upcoming obligations",
        money(s.optLong("bills")),
        "Unpaid only; exclude amounts already in the ledger.");
    card(
        "Protected funds",
        money(Math.addExact(s.optLong("reserve"), s.optLong("committed"))),
        "Emergency reserve plus separate committed savings; reserve each amount once.");
    card(
        "Data completeness",
        ready ? "Manually confirmed" : "Review required",
        "Last reservation review: "
            + s.optString("reviewedOn", "Never")
            + ". Last synchronization: never; integrations disabled.");
    body.addView(button("Add transaction", () -> transactionForm(null)));
    body.addView(button("Add account / opening balance", this::accountForm));
    body.addView(text("Offline • encrypted on this device • amounts hidden by default", 13, muted));
  }

  private void showLedger() throws Exception {
    body.addView(text("Ledger", 24, fg));
    body.addView(button("Add account", this::accountForm));
    body.addView(button("Add transaction", () -> transactionForm(null)));
    body.addView(button("Import statement CSV", this::chooseImportAccount));
    body.addView(
        button(
            "Export all transactions CSV",
            () ->
                alert()
                    .setTitle("Plaintext export")
                    .setMessage(
                        "CSV contains unencrypted financial records. Use encrypted backup for"
                            + " recovery. Continue only to a trusted destination.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Export", (d, w) -> document(EXPORT))
                    .show()));
    for (int i = 0; i < ledger.accounts().length(); i++) {
      JSONObject a = ledger.accounts().getJSONObject(i);
      if (!currency.equals(a.getString("currency"))) continue;
      card(
          a.getString("name"),
          money(ledger.accountBalance(a.getString("id"))),
          a.optString("kind") + " · confirmed " + a.getString("verifiedOn"));
      body.addView(button("Confirm actual account balance", () -> confirmAccount(a)));
    }
    JSONArray all = ledger.transactions();
    int shown = 0;
    for (int i = all.length() - 1; i >= 0 && shown < 150; i--) {
      JSONObject t = all.getJSONObject(i);
      if (!currency.equals(t.getString("currency"))) continue;
      shown++;
      card(
          t.getString("type") + " · " + t.getString("merchant"),
          money(t.getLong("amount")),
          t.getString("date")
              + " · "
              + t.getString("category")
              + " · "
              + ledger.account(t.getString("account")).getString("name")
              + "\n"
              + t.getString("description"));
      body.addView(button("Review / edit / delete", () -> transactionForm(t)));
    }
    if (shown == 150)
      body.addView(text("Showing 150 newest records. CSV includes the entire ledger.", 14, muted));
  }

  private void confirmAccount(JSONObject a) {
    try {
      String id = a.getString("id");
      alert()
          .setTitle("Confirm recorded balance")
          .setMessage(
              "Compare "
                  + Money.format(ledger.accountBalance(id), a.getString("currency"))
                  + " with the actual account. Confirmation does not change this balance. Add"
                  + " missing transactions first.")
          .setNegativeButton("Cancel", null)
          .setPositiveButton(
              "Matches",
              (d, w) ->
                  mutate(next -> next.account(id).put("verifiedOn", LocalDate.now().toString())))
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void showActions() throws Exception {
    body.addView(text("Action Centre", 24, fg));
    if (!ledger.complete(currency, LocalDate.now()))
      card(
          "Review • missing or stale data",
          "Confirm your records",
          "Add and confirm accounts, then review reservations in Future. Bank coverage is not"
              + " automatic.");
    if (ledger.safeToSpend(currency) < 0)
      card(
          "High • reserve shortfall",
          money(ledger.safeToSpend(currency)),
          "Review obligations and spending before a purchase.");
    body.addView(
        text(
            "Automatic coverage is unavailable. Similar CSV purchases are consolidated into one"
                + " import review; similarity never silently discards a record. No notifications or"
                + " monitoring are enabled.",
            15,
            muted));
    body.addView(button("Review learned categories", this::rulesForm));
    body.addView(button("View change history", this::history));
  }

  private void showFuture() throws Exception {
    JSONObject s = ledger.settings(currency);
    body.addView(text("Future", 24, fg));
    for (String[] f :
        new String[][] {
          {"reserve", "Protected emergency reserve"},
          {"committed", "Other committed savings"},
          {"bills", "Unpaid upcoming obligations"},
          {"pending", "Unposted pending expenses"},
          {"goal", "Savings goal target"},
          {"essential", "Monthly essential expenses"},
          {"alternative", "Reliable alternative monthly income"},
          {"expectedIncome", "Expected monthly net income"},
          {"targetIncome", "Monthly net income target"}
        }) {
      String key = f[0];
      card(f[1], s.has(key) ? money(s.getLong(key)) : "Not set", "Editable assumption");
      body.addView(button("Set " + f[1].toLowerCase(Locale.ROOT), () -> amountForm(key, f[1])));
    }
    body.addView(
        button(
            "Confirm reservations are complete",
            () ->
                alert()
                    .setTitle("Review reservations")
                    .setMessage(
                        "Reserve, committed savings, unpaid bills and pending expenses must be"
                            + " separate amounts. Exclude expenses already deducted from balances."
                            + " Missing values become zero only when you confirm there are none.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton(
                        "Confirm",
                        (d, w) ->
                            mutate(
                                next -> {
                                  JSONObject values = next.settings(currency);
                                  for (String k :
                                      new String[] {"reserve", "committed", "bills", "pending"})
                                    if (!values.has(k)) values.put(k, 0);
                                  values.put("reviewedOn", LocalDate.now().toString());
                                }))
                    .show()));
    long essential = s.optLong("essential"),
        gap = Math.subtractExact(essential, s.optLong("alternative"));
    card(
        "Financial runway",
        !s.has("essential") || !s.has("alternative") || essential == 0
            ? "Not established"
            : gap <= 0
                ? "Assumed income covers essentials"
                : java.math.BigDecimal.valueOf(s.optLong("reserve"))
                        .divide(java.math.BigDecimal.valueOf(gap), 1, java.math.RoundingMode.DOWN)
                    + " months",
        "Protected reserve / monthly essential expense gap. Constant assumptions; excludes"
            + " surprises.");
    long goal = s.optLong("goal");
    card(
        "Savings goal",
        goal <= 0 ? "Not established" : money(s.optLong("reserve")) + " / " + money(goal),
        "Initial goal tracks the protected reserve. Separate named goals and contribution schedules"
            + " are pending.");
    if (s.has("expectedIncome") && s.has("essential"))
      for (int days : new int[] {30, 90, 180, 360})
        card(
            days == 360 ? "12-month scenario" : days + "-day scenario",
            money(ledger.forecast(currency, days, s.getLong("expectedIncome"), essential)),
            "Expected income, constant essentials and 30-day months. Excludes discretionary and"
                + " one-off costs; not guaranteed available money.");
    body.addView(button("Check purchase affordability", this::purchaseForm));
    body.addView(
        text(
            "The editable income target is a goal. Compare reliable alternative income and"
                + " essential costs above; expected income is never included in current"
                + " safe-to-spend.",
            14,
            muted));
  }

  private void showNoesis() {
    body.addView(text("Noēsis", 24, fg));
    body.addView(text("Your private financial subsystem", 18, accent));
    body.addView(
        text(
            "The deterministic ledger works offline. No records leave the device automatically."
                + " Gmail, Wallet, Calendar, receipt OCR, AI and Noēsis server synchronization are"
                + " not connected. No account passwords or API keys are requested.",
            16,
            fg));
    body.addView(
        button(
            "Automatic lock timeout",
            () ->
                alert()
                    .setTitle("Lock after authentication")
                    .setItems(
                        new String[] {"1 minute", "2 minutes", "5 minutes"},
                        (d, i) ->
                            mutate(next -> next.data.put("lockMinutes", new int[] {1, 2, 5}[i])))
                    .setNegativeButton("Cancel", null)
                    .show()));
    body.addView(button("Create encrypted backup", () -> document(BACKUP)));
    body.addView(button("Restore encrypted backup", () -> document(RESTORE)));
    body.addView(button("Delete all local financial data", this::deleteAll));
    body.addView(
        text(
            "Version 0.2.0 · debug evaluation build\n"
                + "Restore replaces data after confirmation. Keep the password outside the app."
                + " Uninstalling removes this device's key; use a portable encrypted backup first.",
            14,
            muted));
  }

  private LinearLayout form() {
    LinearLayout box = column();
    box.setPadding(dp(20), dp(8), dp(20), dp(8));
    return box;
  }

  private interface Checked {
    void run() throws Exception;
  }

  private interface Mutation {
    void run(Ledger next) throws Exception;
  }

  private void dialog(String title, LinearLayout content, Checked save) {
    ScrollView scroll = new ScrollView(this);
    scroll.addView(content);
    AlertDialog d =
        alert()
            .setTitle(title)
            .setView(scroll)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create();
    d.setOnShowListener(
        v ->
            d.getButton(-1)
                .setOnClickListener(
                    w -> {
                      try {
                        if (!unlocked) throw new IOException("Unlock again before saving");
                        save.run();
                        d.dismiss();
                      } catch (Exception ex) {
                        error(ex);
                      }
                    }));
    d.show();
  }

  private void commit(Ledger next) throws Exception {
    if (!unlocked || busy) throw new IOException("Unlock and wait for the current operation");
    next.validate();
    repository.save(next);
    ledger = next;
    handler.removeCallbacks(expire);
    handler.postDelayed(
        expire, Math.max(0, sessionLimit() - (SystemClock.elapsedRealtime() - authenticatedAt)));
    render();
  }

  private void mutate(Mutation mutation) {
    try {
      Ledger next = ledger.copy();
      mutation.run(next);
      commit(next);
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void error(Exception ex) {
    alert()
        .setTitle("Operation not completed")
        .setMessage(safeMessage(ex))
        .setPositiveButton("OK", null)
        .show();
  }

  private void accountForm() {
    LinearLayout box = form();
    EditText name = input("Account name", "", false),
        opening = input("Opening balance", "", true),
        date = input("Opening balance immediately before date", LocalDate.now().toString(), false);
    Spinner kind = spinner(new String[] {"Bank", "Cash", "Savings", "Debit card", "Credit card"});
    box.addView(
        text(
            "Currency: "
                + currency
                + ". Record transactions from the opening date onward. Credit card debt is a"
                + " negative balance. Do not add a debit card separately from its bank account.",
            14,
            muted));
    for (View v : new View[] {name, kind, opening, date}) box.addView(v);
    dialog(
        "Add account",
        box,
        () -> {
          LocalDate day = LocalDate.parse(date.getText().toString());
          if (day.isAfter(LocalDate.now()))
            throw new IllegalArgumentException("Future opening date");
          Ledger next = ledger.copy();
          next.addAccount(
              name.getText().toString(),
              currency,
              kind.getSelectedItem().toString(),
              Money.parse(opening.getText().toString()),
              day);
          commit(next);
        });
  }

  private List<JSONObject> currentAccounts() throws Exception {
    List<JSONObject> list = new ArrayList<>();
    for (int i = 0; i < ledger.accounts().length(); i++) {
      JSONObject a = ledger.accounts().getJSONObject(i);
      if (currency.equals(a.getString("currency"))) list.add(a);
    }
    return list;
  }

  private String[] accountNames(List<JSONObject> list) {
    String[] names = new String[list.size()];
    for (int i = 0; i < names.length; i++) names[i] = list.get(i).optString("name");
    return names;
  }

  private void transactionForm(JSONObject old) {
    try {
      List<JSONObject> accounts = currentAccounts();
      if (accounts.isEmpty()) {
        accountForm();
        return;
      }
      LinearLayout box = form();
      Spinner account = spinner(accountNames(accounts)),
          type = spinner(Ledger.TYPES),
          destination = spinner(accountNames(accounts));
      EditText
          amount = input("Amount", old == null ? "" : Money.decimal(old.getLong("amount")), true),
          date =
              input(
                  "Date YYYY-MM-DD",
                  old == null ? LocalDate.now().toString() : old.getString("date"),
                  false),
          merchant = input("Merchant / payer", old == null ? "" : old.getString("merchant"), false),
          description =
              input("Description", old == null ? "" : old.getString("description"), false),
          category =
              input(
                  "Category (blank = learned / automatic)",
                  old == null ? "" : old.getString("category"),
                  false);
      if (old != null) {
        for (int i = 0; i < accounts.size(); i++) {
          if (accounts.get(i).getString("id").equals(old.getString("account")))
            account.setSelection(i);
          if (accounts.get(i).getString("id").equals(old.optString("toAccount")))
            destination.setSelection(i);
        }
        type.setSelection(Arrays.asList(Ledger.TYPES).indexOf(old.getString("type")));
      }
      box.addView(
          text(
              "Transfers need another same-currency account. Cross-currency transfers are not"
                  + " automated.",
              14,
              muted));
      box.addView(text("From account", 14, muted));
      box.addView(account);
      box.addView(type);
      for (View v : new View[] {amount, date, merchant, description, category}) box.addView(v);
      box.addView(text("Destination (transfers only)", 14, muted));
      box.addView(destination);
      CheckBox remember = new CheckBox(this);
      remember.setText(R.string.remember_category);
      box.addView(remember);
      if (old != null)
        box.addView(
            button(
                "Delete transaction",
                () ->
                    alert()
                        .setTitle("Delete transaction?")
                        .setMessage("Previous record remains in encrypted change history.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton(
                            "Delete",
                            (d, w) ->
                                mutate(
                                    next -> {
                                      remove(next, old.getString("id"));
                                      next.audit("Delete", old);
                                    }))
                        .show()));
      dialog(
          old == null ? "New transaction" : "Edit transaction",
          box,
          () -> {
            Ledger next = ledger.copy();
            String kind = type.getSelectedItem().toString(),
                payer = merchant.getText().toString().trim(),
                cat = category.getText().toString().trim();
            if (payer.isEmpty()) throw new IllegalArgumentException("Merchant / payer required");
            if (cat.isEmpty()) cat = next.category(payer);
            String to =
                kind.equals("Transfer") || kind.equals("Savings transfer")
                    ? accounts.get(destination.getSelectedItemPosition()).getString("id")
                    : "";
            JSONObject t =
                next.transaction(
                    accounts.get(account.getSelectedItemPosition()).getString("id"),
                    kind,
                    Money.parse(amount.getText().toString()),
                    LocalDate.parse(date.getText().toString()).toString(),
                    payer,
                    description.getText().toString(),
                    cat,
                    to,
                    old == null ? "" : old.optString("sourceId"));
            if (old != null) {
              t.put("id", old.getString("id"));
              t.put("sources", old.getJSONArray("sources"));
              t.put("originalAmount", old.getLong("originalAmount"));
              t.put("originalCurrency", old.getString("originalCurrency"));
              if (old.has("sourceFingerprint"))
                t.put("sourceFingerprint", old.getString("sourceFingerprint"));
              t.put("importedAt", old.getString("importedAt"));
              remove(next, old.getString("id"));
              next.audit("Edit", old);
            }
            next.transactions().put(t);
            if (remember.isChecked())
              next.data.getJSONObject("rules").put(Ledger.normalize(payer), cat);
            next.validate();
            if (old == null && ledger.similar(t)) {
              Ledger proposal = next;
              alert()
                  .setTitle("Possible duplicate")
                  .setMessage(
                      "A similar purchase exists within three days. Save another record only after"
                          + " review.")
                  .setNegativeButton("Cancel", null)
                  .setPositiveButton(
                      "Separate purchase",
                      (d, w) -> {
                        try {
                          commit(proposal);
                        } catch (Exception ex) {
                          error(ex);
                        }
                      })
                  .show();
            } else commit(next);
          });
    } catch (Exception ex) {
      error(ex);
    }
  }

  private static void remove(Ledger ledger, String id) throws Exception {
    for (int i = 0; i < ledger.transactions().length(); i++)
      if (ledger.transactions().getJSONObject(i).getString("id").equals(id)) {
        ledger.transactions().remove(i);
        return;
      }
    throw new IllegalArgumentException("Transaction no longer exists");
  }

  private void amountForm(String key, String label) {
    try {
      LinearLayout box = form();
      JSONObject s = ledger.settings(currency);
      EditText value = input(label, s.has(key) ? Money.decimal(s.getLong(key)) : "", true);
      box.addView(value);
      box.addView(text("Reservations must not overlap or include posted expenses.", 14, muted));
      dialog(
          label + " · " + currency,
          box,
          () -> {
            long n = Money.parse(value.getText().toString());
            if (n < 0) throw new IllegalArgumentException("Use zero or a positive amount");
            Ledger next = ledger.copy();
            next.settings(currency).put(key, n).remove("reviewedOn");
            commit(next);
          });
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void purchaseForm() {
    LinearLayout box = form();
    EditText cost = input("Proposed purchase amount", "", true);
    box.addView(cost);
    dialog(
        "Affordability check",
        box,
        () -> {
          long amount = Money.parse(cost.getText().toString());
          if (amount <= 0) throw new IllegalArgumentException("Use a positive amount");
          boolean ready = ledger.complete(currency, LocalDate.now());
          long remaining = Math.subtractExact(ledger.safeToSpend(currency), amount);
          alert()
              .setTitle(
                  ready
                      ? (remaining < 0
                          ? "Would breach protected funds"
                          : "Fits recorded available funds")
                      : "Insufficient data")
              .setMessage(
                  "After purchase: "
                      + money(remaining)
                      + "\n"
                      + "Uses manual records, excluding protected savings and obligations. No"
                      + " purchase or transaction was made.")
              .setPositiveButton("Close", null)
              .show();
        });
  }

  private void rulesForm() {
    try {
      JSONObject rules = ledger.data.getJSONObject("rules");
      List<String> keys = new ArrayList<>();
      rules.keys().forEachRemaining(keys::add);
      if (keys.isEmpty()) {
        alert()
            .setMessage("No learned rules. Select Remember when correcting a category.")
            .setPositiveButton("OK", null)
            .show();
        return;
      }
      String[] names = new String[keys.size()];
      for (int i = 0; i < names.length; i++)
        names[i] = keys.get(i) + " → " + rules.getString(keys.get(i));
      alert()
          .setTitle("Select a rule to forget")
          .setItems(
              names,
              (d, index) ->
                  mutate(
                      next -> {
                        next.data.getJSONObject("rules").remove(keys.get(index));
                      }))
          .setNegativeButton("Close", null)
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void history() {
    try {
      JSONArray all = ledger.data.getJSONArray("history");
      StringBuilder summary = new StringBuilder();
      for (int i = all.length() - 1; i >= Math.max(0, all.length() - 30); i--) {
        JSONObject e = all.getJSONObject(i);
        summary.append(e.getString("at")).append(" · ").append(e.getString("action")).append('\n');
      }
      alert()
          .setTitle("Recent change history")
          .setMessage(summary.length() == 0 ? "No changes recorded." : summary)
          .setPositiveButton("Close", null)
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void deleteAll() {
    alert()
        .setTitle("Permanently delete local data?")
        .setMessage(
            "Deletes the ledger, history, rules and device key. Backups and exports elsewhere"
                + " remain. Recovery requires a portable backup.")
        .setNegativeButton("Cancel", null)
        .setPositiveButton(
            "Delete permanently",
            (d, w) -> {
              try {
                repository.delete();
                ledger = Ledger.empty();
                render();
              } catch (Exception ex) {
                error(ex);
              }
            })
        .show();
  }

  private void document(int request) {
    Intent intent =
        new Intent(
            request == RESTORE || request == IMPORT
                ? Intent.ACTION_OPEN_DOCUMENT
                : Intent.ACTION_CREATE_DOCUMENT);
    intent.addCategory(Intent.CATEGORY_OPENABLE);
    intent.setType(request == EXPORT ? "text/csv" : "application/octet-stream");
    if (request == IMPORT) intent.setType("*/*");
    if (request == BACKUP)
      intent.putExtra(Intent.EXTRA_TITLE, "Noesis-Finance-" + LocalDate.now() + ".noesisbackup");
    if (request == EXPORT) intent.putExtra(Intent.EXTRA_TITLE, "noesis-ledger.csv");
    try {
      picker = true;
      startActivityForResult(intent, request);
    } catch (ActivityNotFoundException ex) {
      picker = false;
      error(new IOException("No document provider available"));
    }
  }

  @Override
  protected void onActivityResult(int request, int result, Intent intent) {
    super.onActivityResult(request, result, intent);
    if (request == AUTH) {
      authenticating = false;
      if (result == RESULT_OK) authenticated();
      else lockedScreen("Authentication cancelled.");
      return;
    }
    picker = false;
    if (result != RESULT_OK || intent == null || intent.getData() == null) return;
    if (!unlocked || SystemClock.elapsedRealtime() - authenticatedAt >= sessionLimit()) {
      deferredUri = intent.getData();
      deferredRequest = request;
      lock();
      return;
    }
    handleDocument(request, intent.getData());
  }

  private void handleDocument(int request, android.net.Uri uri) {
    if (request == EXPORT) {
      try {
        String contents = csvExport(ledger);
        task(
            () -> {
              try (OutputStream stream = getContentResolver().openOutputStream(uri, "wt");
                  Writer out =
                      new OutputStreamWriter(
                          Objects.requireNonNull(stream), StandardCharsets.UTF_8)) {
                out.write(contents);
              }
              return "CSV exported. Keep it private.";
            });
      } catch (Exception ex) {
        error(ex);
      }
    } else if (request == BACKUP || request == RESTORE) password(request, uri);
    else if (request == IMPORT) importCsv(uri);
  }

  private interface Background {
    String run() throws Exception;
  }

  private void task(Background job) {
    if (busy) return;
    busy = true;
    worker.execute(
        () -> {
          String result;
          try {
            result = job.run();
          } catch (Exception ex) {
            result = "Operation not completed. " + safeMessage(ex);
          }
          String message = result;
          runOnUiThread(
              () -> {
                busy = false;
                if (!isFinishing() && unlocked)
                  alert().setMessage(message).setPositiveButton("OK", null).show();
              });
        });
  }

  private void password(int request, android.net.Uri uri) {
    LinearLayout box = form();
    EditText pass = input("Password (at least 12 characters)", "", false),
        confirm = input("Confirm password", "", false);
    for (EditText field : new EditText[] {pass, confirm}) {
      field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
      field.setSaveEnabled(false);
    }
    box.addView(pass);
    if (request == BACKUP) box.addView(confirm);
    box.addView(
        text(
            "Password is never stored and cannot be recovered. Backups include all currencies and"
                + " history.",
            14,
            muted));
    dialog(
        request == BACKUP ? "Encrypted backup" : "Validate backup",
        box,
        () -> {
          char[] chars = pass.getText().toString().toCharArray();
          if (chars.length < 12) throw new IllegalArgumentException("Use at least 12 characters");
          if (request == BACKUP
              && !pass.getText().toString().equals(confirm.getText().toString())) {
            Arrays.fill(chars, '\0');
            throw new IllegalArgumentException("Passwords do not match");
          }
          pass.setText("");
          confirm.setText("");
          Ledger snapshot = ledger == null ? Ledger.empty() : ledger.copy();
          if (request == BACKUP) {
            byte[] plain = snapshot.data.toString().getBytes(StandardCharsets.UTF_8);
            task(
                () -> {
                  try {
                    byte[] encrypted = BackupCodec.encrypt(plain, chars);
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                      Objects.requireNonNull(out).write(encrypted);
                    }
                    return "Encrypted backup saved. Test restoration before relying on it.";
                  } finally {
                    Arrays.fill(chars, '\0');
                    Arrays.fill(plain, (byte) 0);
                  }
                });
          } else {
            busy = true;
            worker.execute(
                () -> {
                  try {
                    byte[] bytes;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                      bytes = BackupCodec.readLimited(Objects.requireNonNull(in));
                    }
                    byte[] plain = BackupCodec.decrypt(bytes, chars);
                    Ledger restored;
                    try {
                      restored =
                          new Ledger(new JSONObject(new String(plain, StandardCharsets.UTF_8)));
                    } finally {
                      Arrays.fill(plain, (byte) 0);
                    }
                    runOnUiThread(
                        () -> {
                          busy = false;
                          if (!unlocked) return;
                          alert()
                              .setTitle("Replace current ledger?")
                              .setMessage(
                                  "Validated: "
                                      + restored.data.optJSONArray("transactions").length()
                                      + " transactions. Replaces current accounts, entries, rules"
                                      + " and settings. Back up current data first. No merge is"
                                      + " performed.")
                              .setNegativeButton("Cancel", null)
                              .setPositiveButton(
                                  "Replace",
                                  (d, w) -> {
                                    try {
                                      if (!unlocked || busy)
                                        throw new IOException(
                                            "Authenticate again before restoring");
                                      restored.audit("Restore validated backup", new JSONObject());
                                      repository.restore(restored);
                                      ledger = restored;
                                      render();
                                    } catch (Exception ex) {
                                      error(ex);
                                    }
                                  })
                              .show();
                        });
                  } catch (Exception ex) {
                    runOnUiThread(
                        () -> {
                          busy = false;
                          if (unlocked)
                            error(
                                new IOException(
                                    "Backup validation failed. Wrong password, damaged file or"
                                        + " unsupported schema. Existing data preserved."));
                        });
                  } finally {
                    Arrays.fill(chars, '\0');
                  }
                });
          }
        });
  }

  private void chooseImportAccount() {
    try {
      List<JSONObject> accounts = currentAccounts();
      if (accounts.isEmpty()) {
        accountForm();
        return;
      }
      alert()
          .setTitle("Import into account")
          .setItems(
              accountNames(accounts),
              (d, index) -> {
                importAccount = accounts.get(index).optString("id");
                document(IMPORT);
              })
          .setNegativeButton("Cancel", null)
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void importCsv(android.net.Uri uri) {
    if (importAccount.isEmpty()) {
      error(new IOException("Choose the import account again"));
      return;
    }
    try {
      String contents;
      try (InputStream in = getContentResolver().openInputStream(uri)) {
        contents =
            new String(BackupCodec.readLimited(Objects.requireNonNull(in)), StandardCharsets.UTF_8);
      }
      StatementCsv.Result result = StatementCsv.parse(contents, ledger, importAccount);
      if (result.rows.isEmpty()) {
        alert()
            .setMessage("No new records. " + result.repeats + " known source IDs skipped.")
            .setPositiveButton("OK", null)
            .show();
        return;
      }
      StringBuilder preview =
          new StringBuilder(
              "New: "
                  + result.rows.size()
                  + " · known IDs: "
                  + result.repeats
                  + " · similar purchases: "
                  + result.possibleDuplicates
                  + "\n\n");
      for (int i = 0; i < Math.min(20, result.rows.size()); i++) {
        JSONObject t = result.rows.get(i);
        preview
            .append(t.getString("date"))
            .append(" · ")
            .append(t.getString("merchant"))
            .append(" · ")
            .append(money(t.getLong("amount")))
            .append('\n');
      }
      preview.append(
          "\n"
              + "All new records will be imported, including similar legitimate purchases. Review"
              + " the file before confirming. Exact repeated IDs are idempotent. Other formats and"
              + " bank mappings are unavailable.");
      alert()
          .setTitle(
              result.possibleDuplicates > 0 ? "Review potential duplicates" : "Review CSV import")
          .setMessage(preview)
          .setNegativeButton("Cancel", null)
          .setPositiveButton(
              "Import all new records",
              (d, w) ->
                  mutate(
                      next -> {
                        for (JSONObject t : result.rows) next.transactions().put(t);
                        next.audit("CSV import: " + result.rows.size(), new JSONObject());
                      }))
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private static String cell(String value) {
    if (value.matches("(?s)^\\s*[=+@-].*")) value = "'" + value;
    return "\"" + value.replace("\"", "\"\"") + "\"";
  }

  private static String csvExport(Ledger snapshot) throws Exception {
    StringBuilder out =
        new StringBuilder(
            "id,date,type,currency,amount,account,to_account,merchant,description,category,source_id\r\n");
    for (int i = 0; i < snapshot.transactions().length(); i++) {
      JSONObject t = snapshot.transactions().getJSONObject(i);
      String[] values = {
        t.getString("id"),
        t.getString("date"),
        t.getString("type"),
        t.getString("currency"),
        Money.decimal(t.getLong("amount")),
        snapshot.account(t.getString("account")).getString("name"),
        t.optString("toAccount"),
        t.getString("merchant"),
        t.getString("description"),
        t.getString("category"),
        t.optString("sourceId")
      };
      for (int k = 0; k < values.length; k++) {
        if (k > 0) out.append(',');
        out.append(cell(values[k]));
      }
      out.append("\r\n");
    }
    return out.toString();
  }
}
