package com.noesis.finance;

import android.app.*;
import android.content.*;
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
  private String page = "Home", currency = "RSD", importAccount = "";
  private YearMonth selectedMonth = YearMonth.now();
  private LocalDate rangeStart, rangeEnd;
  private String accountFilter, categoryFilter, merchantFilter;
  private boolean byMerchant = false;
  private String newAccountKind = "Bank", newType = "Expense";
  private JSONObject captureDraft;
  private DesignTokens tokens;
  private volatile long sessionEpoch;
  private boolean unlocked = false, authenticating = false, picker = false, busy = false;
  private boolean offerAuthentication = true;
  private long authenticatedAt;
  private android.net.Uri deferredUri;
  private int deferredRequest;
  private int bg, panel, fg, muted, accent, warning;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private CancellationSignal biometricCancel;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable expire = () -> lock();
  private static final int AUTH = 100, EXPORT = 11, BACKUP = 12, RESTORE = 13, IMPORT = 14;
  private android.net.Uri sharedUri;
  private String sharedText, sharedMime;

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    receiveIntent(intent);
    if (unlocked && ledger != null) handleShared();
  }

  private void receiveIntent(Intent intent) {
    if (intent == null) return;
    String destination = intent.getStringExtra("destination");
    if (Arrays.asList("Home", "Accounts", "Spending", "Goals", "Noēsis").contains(destination))
      page = destination;
    if (Intent.ACTION_SEND.equals(intent.getAction())) {
      sharedMime = intent.getType();
      android.net.Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
      if (uri != null && "content".equals(uri.getScheme())) sharedUri = uri;
      CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
      if (text != null && text.length() <= 200_000) sharedText = text.toString();
    }
  }

  private void handleShared() {
    if (sharedUri != null) {
      android.net.Uri uri = sharedUri;
      sharedUri = null;
      if (sharedMime != null && sharedMime.startsWith("image/")) scanImage(uri);
      else
        try {
          List<JSONObject> accounts = currentAccounts();
          if (accounts.isEmpty()) {
            error(new IOException("Add an account before importing this CSV"));
            return;
          }
          alert()
              .setTitle("Import shared CSV into account")
              .setItems(
                  accountNames(accounts),
                  (d, i) -> {
                    importAccount = accounts.get(i).optString("id");
                    importCsv(uri);
                  })
              .show();
        } catch (Exception ex) {
          error(ex);
        }
    }
    if (sharedText != null) {
      String text = sharedText;
      sharedText = null;
      try {
        reviewReceipt(
            ReceiptParser.parse(text, currency),
            "text:" + fingerprint(text.getBytes(StandardCharsets.UTF_8)));
      } catch (Exception ex) {
        error(ex);
      }
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle state) {
    if (cameraFile != null) state.putString("cameraPath", cameraFile.getAbsolutePath());
    super.onSaveInstanceState(state);
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    repository = new LedgerRepository(this);
    colors();
    lockedScreen("Unlock your private financial ledger");
    if (state != null && state.getString("cameraPath") != null) {
      cameraFile = new File(state.getString("cameraPath"));
      if (cameraFile.getParentFile() != null
          && cameraFile.getParentFile().equals(new File(getCacheDir(), "receipt-capture")))
        cameraUri =
            androidx.core.content.FileProvider.getUriForFile(
                this, "com.noesis.finance.capture", cameraFile);
      else cameraFile = null;
    }
    receiveIntent(getIntent());
  }

  private void colors() {
    tokens = new DesignTokens(this);
    bg = tokens.background;
    panel = tokens.surface;
    fg = tokens.text;
    muted = tokens.secondary;
    accent = tokens.teal;
    warning = tokens.amber;
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (unlocked && SystemClock.elapsedRealtime() - authenticatedAt >= sessionLimit()) lock();
    if (!unlocked && !authenticating) {
      lockedScreen("Use your fingerprint to open your finances");
      if (offerAuthentication) {
        offerAuthentication = false;
        handler.post(
            () -> {
              if (!unlocked && !authenticating && !isFinishing()) authenticate();
            });
      }
    }
  }

  @Override
  protected void onStop() {
    super.onStop();
    if (!picker && !authenticating) {
      cancelDiscovery = true;
      lock();
      offerAuthentication = true;
    }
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
        if (d.getWindow() != null) {
          d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
          d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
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
    captureDraft = null;
    sessionEpoch++;
    body = null;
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
    FingerprintView scanner = new FingerprintView(this, accent);
    LinearLayout.LayoutParams scannerSize = new LinearLayout.LayoutParams(dp(128), dp(128));
    scannerSize.gravity = Gravity.CENTER_HORIZONTAL;
    scannerSize.topMargin = dp(48);
    scannerSize.bottomMargin = dp(24);
    root.addView(scanner, scannerSize);
    scanner.setContentDescription("Fingerprint scanner. Retry device authentication");
    scanner.setFocusable(true);
    scanner.setOnClickListener(
        v -> {
          if (!authenticating) authenticate();
        });
    TextView hint = text("Your device opens the secure scanner automatically", 14, muted);
    hint.setGravity(Gravity.CENTER);
    root.addView(hint);
    setContentView(root);
  }

  private void authenticate() {
    if (authenticating || unlocked || isFinishing()) return;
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
      currency = ledger.data.optString("primaryCurrency", currency);
      unlocked = true;
      authenticatedAt = SystemClock.elapsedRealtime();
      handler.postDelayed(expire, sessionLimit());
      render();
      handleShared();
      if (deferredUri != null) {
        android.net.Uri uri = deferredUri;
        int request = deferredRequest;
        deferredUri = null;
        handleDocument(request, uri);
      } else refreshAiFeed(null, false);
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
    v.setGravity(Gravity.CENTER);
    v.setPadding(dp(14), dp(10), dp(14), dp(10));
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(panel);
    shape.setCornerRadius(dp(14));
    shape.setStroke(dp(1), tokens == null ? 0xffdde5ee : tokens.border);
    v.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3075d8bc), shape, null));
    v.setMinHeight(dp(48));
    v.setMinimumHeight(dp(48));
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = dp(4);
    p.bottomMargin = dp(12);
    v.setLayoutParams(p);
    v.setOnClickListener(
        x -> {
          if (!busy
              || label.startsWith("Lock")
              || label.equals("Unlock")
              || label.startsWith("Cancel")) run.run();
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
    return Money.format(amount, currency);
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
    if (label.equals("SAFE TO SPEND")) {
      shape.setOrientation(GradientDrawable.Orientation.TL_BR);
      shape.setColors(
          tokens.dark ? new int[] {0xff123c43, 0xff192b49} : new int[] {0xffe0f4ee, 0xffe5edff});
    }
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
    root.setPadding(dp(20), dp(12), dp(20), dp(8));
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
    root.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets a = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(dp(20) + a.left, dp(12) + a.top, dp(20) + a.right, dp(8) + a.bottom);
          }
          return insets;
        });
    LinearLayout header = new LinearLayout(this);
    header.setGravity(Gravity.CENTER_VERTICAL);
    if (!Arrays.asList("Home", "Spending", "Goals", "Noēsis").contains(page)) {
      Button back =
          button(
              "‹",
              () ->
                  navigate(
                      page.startsWith("Settings") && !page.equals("Settings")
                          ? "Settings"
                          : "Home"));
      back.setTextSize(28);
      back.setContentDescription("Back");
      back.setMinWidth(0);
      back.setMinimumWidth(0);
      back.setPadding(0, 0, 0, 0);
      header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }
    LinearLayout heading = column();
    TextView brand = text("NOĒSIS", 21, fg);
    brand.setTypeface(null, Typeface.BOLD);
    heading.addView(brand);
    String caption =
        page.equals("Email")
            ? "AI inbox"
            : page.equals("Accounts")
                ? "My money"
                : page.startsWith("Settings") ? "Preferences" : page;
    heading.addView(text("Finance · " + caption, 12, muted));
    header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
    Button settings =
        button(
            "Settings",
            () -> {
              page = "Settings";
              render();
            });
    settings.setContentDescription("Open settings and security");
    header.addView(settings, new LinearLayout.LayoutParams(-2, dp(48)));
    root.addView(header);
    LinearLayout period = new LinearLayout(this);
    Button month =
        button(
            selectedMonth.format(
                java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)),
            this::periodForm);
    period.addView(month, new LinearLayout.LayoutParams(0, -2, 1));
    Button currencies =
        button(
            currency,
            () ->
                alert()
                    .setTitle("Display currency")
                    .setItems(
                        new String[] {"RSD", "EUR"},
                        (d, i) -> {
                          currency = new String[] {"RSD", "EUR"}[i];
                          render();
                        })
                    .show());
    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(76), -2);
    cp.leftMargin = dp(12);
    period.addView(currencies, cp);
    if (!page.equals("Email") && !page.startsWith("Settings")) root.addView(period);
    operationProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    operationProgress.setIndeterminate(true);
    operationProgress.setVisibility(busy ? View.VISIBLE : View.GONE);
    root.addView(operationProgress, new LinearLayout.LayoutParams(-1, dp(4)));
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(false);
    scroll.setClipToPadding(false);
    body = column();
    body.setPadding(0, dp(12), 0, dp(12));
    scroll.addView(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    try {
      switch (page) {
        case "Accounts":
          showLedger();
          break;
        case "Transactions":
          showTransactions();
          break;
        case "Spending":
          showSpending();
          break;
        case "Goals":
          showGoals();
          break;
        case "Noēsis":
          showNoesis();
          break;
        case "Settings":
        case "SettingsConnections":
        case "SettingsMoney":
        case "SettingsPrivacy":
        case "SettingsData":
          showSettings();
          break;
        case "Review":
          showActions();
          break;
        case "Safeguards":
          showFuture();
          break;
        case "Email":
          showEmail();
          break;
        default:
          overview();
      }
    } catch (Exception ex) {
      body.addView(text("This view could not be displayed. " + safeMessage(ex), 16, warning));
    }
    LinearLayout navigation = new LinearLayout(this);
    navigation.setPadding(0, dp(8), 0, 0);
    String[] names = {"Home", "Spending", "Goals", "Noēsis"};
    String[] icons = {"⌂", "▥", "◎", "✦"};
    for (int i = 0; i < names.length; i++) {
      String name = names[i];
      Button tab =
          button(
              icons[i] + "\n" + name,
              () -> {
                page = name;
                accountFilter = null;
                categoryFilter = null;
                merchantFilter = null;
                render();
              });
      android.text.SpannableString tabLabel =
          new android.text.SpannableString(icons[i] + "\n" + name);
      tabLabel.setSpan(
          new android.text.style.AbsoluteSizeSpan(28, true),
          0,
          icons[i].length(),
          android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      tab.setText(tabLabel);
      tab.setTextSize(12);
      tab.setMinHeight(dp(72));
      tab.setMinWidth(0);
      tab.setMinimumWidth(0);
      tab.setPadding(0, dp(4), 0, dp(4));
      tab.setContentDescription(
          name
              + ((name.equals(page) || name.equals("Accounts") && page.equals("Transactions"))
                  ? ", selected"
                  : ""));
      tab.setSelected(name.equals(page));
      if (name.equals(page)) {
        tab.setTextColor(accent);
        tab.setTypeface(null, Typeface.BOLD);
      }
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
      if (i > 0) p.leftMargin = dp(4);
      navigation.addView(tab, p);
    }
    root.addView(navigation);
    setContentView(root);
    root.requestApplyInsets();
  }

  private void navigate(String destination) {
    page = destination;
    render();
  }

  private void periodForm() {
    LinearLayout box = form();
    EditText field = input("Month YYYY-MM", selectedMonth.toString(), false);
    box.addView(field);
    dialog(
        "Select financial period",
        box,
        () -> {
          selectedMonth = YearMonth.parse(field.getText().toString());
          rangeStart = null;
          rangeEnd = null;
          render();
        });
  }

  private void title(String value) {
    TextView label = text(value, 20, fg);
    label.setTypeface(null, Typeface.BOLD);
    label.setPadding(0, dp(8), 0, dp(12));
    body.addView(label);
  }

  private void tapCard(Runnable action) {
    View card = body.getChildAt(body.getChildCount() - 1);
    card.setFocusable(true);
    card.setClickable(true);
    card.setOnClickListener(
        v -> {
          if (!busy) action.run();
        });
  }

  private Button primary(String label, Runnable action) {
    Button button = button(label, action);
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(accent);
    shape.setCornerRadius(dp(14));
    button.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x30ffffff), shape, null));
    button.setTextColor(tokens.dark ? bg : 0xffffffff);
    button.setTypeface(null, Typeface.BOLD);
    return button;
  }

  private void twoActions(String first, Runnable a, String second, Runnable b) {
    LinearLayout row = new LinearLayout(this);
    LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -2, 1);
    left.rightMargin = dp(6);
    left.bottomMargin = dp(16);
    LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -2, 1);
    right.leftMargin = dp(6);
    right.bottomMargin = dp(16);
    row.addView(button(first, a), left);
    row.addView(button(second, b), right);
    body.addView(row);
  }

  private void captureActions() {
    String[] labels = {"✦  Scour Email", "▣  Scan Bill", "＋  Add Bill"};
    Runnable[] actions = {
      this::scourEmail,
      this::scanBill,
      () -> {
        newType = "Expense";
        transactionForm(null);
      }
    };
    int[] colors = {
      tokens.dark ? 0xff77ddc4 : 0xff006c58,
      tokens.dark ? 0xffaac7ff : 0xff285aa7,
      tokens.dark ? 0xffd4b9ff : 0xff7043a0
    };
    for (int i = 0; i < labels.length; i++) {
      Button action = button(labels[i], actions[i]);
      action.setTextSize(16);
      action.setTypeface(null, Typeface.BOLD);
      action.setTextColor(tokens.dark ? tokens.background : 0xffffffff);
      GradientDrawable shape = new GradientDrawable();
      shape.setColor(colors[i]);
      shape.setCornerRadius(dp(14));
      action.setBackground(
          new android.graphics.drawable.RippleDrawable(
              android.content.res.ColorStateList.valueOf(0x30ffffff), shape, null));
      LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(56));
      size.bottomMargin = dp(12);
      body.addView(action, size);
    }
  }

  private LinearLayout chartPanel(String heading, String note) {
    LinearLayout box = column();
    box.setPadding(dp(16), dp(16), dp(16), dp(16));
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(panel);
    shape.setCornerRadius(dp(18));
    box.setBackground(shape);
    TextView label = text(heading, 17, fg);
    label.setTypeface(null, Typeface.BOLD);
    box.addView(label);
    box.addView(text(note, 12, muted));
    LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
    size.bottomMargin = dp(16);
    body.addView(box, size);
    return box;
  }

  private void chartLegend(LinearLayout box, String label, long amount, int color) {
    TextView row = text("●  " + label + " · " + money(amount), 14, color);
    row.setPadding(0, dp(8), 0, dp(8));
    box.addView(row);
  }

  private void ringChart(String heading, String note, Map<String, Long> entries) {
    if (entries.isEmpty()) return;
    // Limit the visual to six segments, preserving exact remaining values as Other.
    Map<String, Long> slices = new LinkedHashMap<>();
    long other = 0;
    for (Map.Entry<String, Long> entry : entries.entrySet()) {
      if (entry.getValue() <= 0) continue;
      if (slices.size() < 5) slices.put(entry.getKey(), entry.getValue());
      else other = Math.addExact(other, entry.getValue());
    }
    if (other > 0) {
      String otherLabel = "Other items (combined)";
      while (slices.containsKey(otherLabel)) otherLabel += " ·";
      slices.put(otherLabel, other);
    }
    LinearLayout box = chartPanel(heading, note);
    if (!slices.isEmpty()) {
      long[] values = new long[slices.size()];
      int i = 0;
      StringBuilder accessible = new StringBuilder(heading);
      for (Map.Entry<String, Long> entry : slices.entrySet()) {
        values[i++] = entry.getValue();
        accessible.append(". ").append(entry.getKey()).append(": ").append(money(entry.getValue()));
      }
      box.addView(
          new FinanceChart(this, tokens, values, accessible.toString()),
          new LinearLayout.LayoutParams(-1, dp(160)));
      i = 0;
      for (Map.Entry<String, Long> entry : slices.entrySet())
        chartLegend(
            box,
            entry.getKey(),
            entry.getValue(),
            FinanceChart.COLORS[i++ % FinanceChart.COLORS.length]);
    } else box.addView(text("No positive amounts to chart in this period", 14, muted));
    for (Map.Entry<String, Long> entry : entries.entrySet())
      if (entry.getValue() < 0)
        chartLegend(
            box, entry.getKey() + " · net refund (outside ring)", entry.getValue(), tokens.blue);
  }

  private void dashboardCharts() throws Exception {
    DashboardData data = new DashboardData(ledger, currency, selectedMonth);
    LinearLayout box =
        chartPanel(
            "Income & spending", "Six recorded months · " + currency + " · transfers excluded");
    String[] labels = new String[6];
    StringBuilder description = new StringBuilder("Income and net spending by month");
    for (int i = 0; i < 6; i++) {
      labels[i] =
          data.months[i].format(
              java.time.format.DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH));
      description
          .append(". ")
          .append(data.months[i])
          .append(": income ")
          .append(money(data.income[i]))
          .append(", spending ")
          .append(money(data.spending[i]));
    }
    box.addView(
        new FinanceChart(this, tokens, data.income, data.spending, labels, description.toString()),
        new LinearLayout.LayoutParams(-1, dp(180)));
    chartLegend(box, "Income this month", data.income[5], FinanceChart.COLORS[0]);
    chartLegend(box, "Net spending this month", data.spending[5], FinanceChart.COLORS[1]);
    box.addView(
        text(
            "Income less net spending: "
                + money(Math.subtractExact(data.income[5], data.spending[5]))
                + ". This is cash flow, not your savings balance.",
            13,
            muted));
    ringChart(
        "Income sources",
        "Recorded income by payer · includes extra income you record",
        data.incomeSources);
  }

  private void statPair(String leftLabel, long left, String rightLabel, long right) {
    LinearLayout row = new LinearLayout(this);
    for (int i = 0; i < 2; i++) {
      LinearLayout box = column();
      GradientDrawable shape = new GradientDrawable();
      shape.setColor(panel);
      shape.setCornerRadius(dp(16));
      box.setBackground(shape);
      box.setPadding(dp(14), dp(14), dp(14), dp(14));
      box.addView(text(i == 0 ? leftLabel : rightLabel, 12, muted));
      TextView value = text(money(i == 0 ? left : right), 20, i == 0 ? accent : tokens.blue);
      value.setTypeface(null, Typeface.BOLD);
      box.addView(value);
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
      p.bottomMargin = dp(16);
      if (i == 0) p.rightMargin = dp(6);
      else p.leftMargin = dp(6);
      row.addView(box, p);
    }
    body.addView(row);
  }

  private long netSpent(YearMonth month) throws Exception {
    return Planning.spending(ledger, currency, month.atDay(1), month.atEndOfMonth(), null, null);
  }

  private void progress(String label, long value, long target, String caption, Runnable action) {
    LinearLayout box = column();
    box.setPadding(dp(16), dp(14), dp(16), dp(14));
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(panel);
    shape.setCornerRadius(dp(16));
    box.setBackground(shape);
    box.addView(text(label, 15, fg));
    box.addView(text(money(value) + (target >= 0 ? " / " + money(target) : ""), 16, accent));
    ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    bar.setMax(1000);
    int filled =
        target > 0
            ? java.math.BigInteger.valueOf(Math.max(0, value))
                .multiply(java.math.BigInteger.valueOf(1000))
                .divide(java.math.BigInteger.valueOf(target))
                .min(java.math.BigInteger.valueOf(1000))
                .intValue()
            : value > 0 && target == 0 ? 1000 : 0;
    bar.setProgress(filled);
    bar.setProgressTintList(
        android.content.res.ColorStateList.valueOf(
            value > target && target >= 0 ? warning : accent));
    box.addView(bar, new LinearLayout.LayoutParams(-1, dp(8)));
    box.addView(text(caption, 12, muted));
    box.setContentDescription(label + ". " + money(value) + ". " + caption);
    box.setFocusable(true);
    box.setOnClickListener(
        v -> {
          if (!busy) action.run();
        });
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = dp(14);
    body.addView(box, p);
  }

  private void overview() throws Exception {
    JSONObject ai = ledger.data.optJSONObject("aiFeed");
    if (ai != null) {
      int pending = 0;
      JSONArray proposedAccounts = ai.optJSONArray("accounts"),
          proposedPayments = ai.optJSONArray("transactions");
      if (proposedAccounts != null)
        for (int i = 0; i < proposedAccounts.length(); i++)
          if (ReviewFeed.accountFor(ledger, proposedAccounts.getJSONObject(i).getString("id"))
              == null) pending++;
      if (proposedPayments != null)
        for (int i = 0; i < proposedPayments.length(); i++)
          if (!ledger.hasSource("ai-feed:" + proposedPayments.getJSONObject(i).getString("id")))
            pending++;
      if (pending > 0)
        body.addView(primary("✦ " + pending + " AI discoveries · review", () -> navigate("Email")));
    }
    boolean ready = ledger.complete(currency, LocalDate.now());
    long balance = ledger.balance(currency), safe = ledger.safeToSpend(currency);
    boolean any = !currentAccounts().isEmpty();
    card(
        "SAFE TO SPEND",
        !any ? "Discover your account" : ready ? money(safe) : "Review data first",
        !any
            ? "Your balances and financial records stay on this device."
            : ready
                ? "After protected savings, unpaid obligations and pending costs."
                : "Recorded net balances: " + money(balance) + " · not bank-connected");
    tapCard(() -> navigate(any ? "Safeguards" : "Accounts"));
    if (any) {
      TextView accountSummary = text("My account · " + money(balance) + "  ›", 14, tokens.blue);
      accountSummary.setMinHeight(dp(48));
      accountSummary.setGravity(Gravity.CENTER_VERTICAL);
      accountSummary.setFocusable(true);
      accountSummary.setOnClickListener(
          v -> {
            if (!busy) navigate("Accounts");
          });
      body.addView(accountSummary);
    }
    captureActions();
    if (!any) {
      title("A simpler financial routine");
      body.addView(
          text(
              "Connect your private AI report and approve the discovered account. Monthly budget is"
                  + " an optional setup steps.",
              15,
              muted));
      body.addView(primary("Review discovered accounts", this::accountForm));
      return;
    }
    body.addView(
        button(
            ready ? "✓ Records reviewed · view coverage" : "! Review data and safeguards",
            () -> navigate("Review")));
    statPair(
        "Income received",
        ledger.flow(currency, "Income", selectedMonth),
        "Net spending",
        netSpent(selectedMonth));
    dashboardCharts();
    Planning.BudgetStatus budget =
        Planning.status(ledger, currency, selectedMonth, Planning.OVERALL, LocalDate.now());
    if (Planning.limit(ledger, currency, selectedMonth, Planning.OVERALL) == null) {
      card("MONTHLY BUDGET", "Not set", "Choose an overall limit; category limits are optional.");
      tapCard(() -> budgetForm(Planning.OVERALL));
    } else
      progress(
          "Monthly budget · " + budget.state,
          budget.spent,
          budget.limit,
          "Remaining " + money(budget.remaining) + " · tap to edit",
          () -> budgetForm(Planning.OVERALL));
    title("Where your money goes");
    Map<String, Long> categories =
        Planning.breakdown(
            ledger, currency, selectedMonth.atDay(1), selectedMonth.atEndOfMonth(), false);
    ringChart(
        "Spending by item", "Positive net categories · refunds reduce each category", categories);
    int shown = 0;
    long sum = Math.max(1, netSpent(selectedMonth));
    for (Map.Entry<String, Long> entry : categories.entrySet()) {
      if (shown++ >= 3) break;
      progress(
          entry.getKey(),
          entry.getValue(),
          sum,
          "Share of net spending · open transactions",
          () -> openTransactions(null, entry.getKey(), null));
    }
    if (categories.isEmpty())
      body.addView(text("Your spending breakdown appears after recorded expenses.", 14, muted));
    body.addView(button("Explore spending", () -> navigate("Spending")));
    long savings = Planning.savingsBalance(ledger, currency);
    card("SAVINGS ACCOUNTS", money(savings), goalCount() + " goals · protected from safe-to-spend");
    tapCard(() -> navigate("Goals"));
    JSONObject s = ledger.settings(currency);
    if (s.optLong("bills") > 0) {
      card(
          "UNPAID OBLIGATIONS", money(s.optLong("bills")), "Manual reservation for upcoming bills");
      tapCard(() -> navigate("Safeguards"));
    }
    card(
        "NOĒSIS",
        ready && safe < 0
            ? "Protected funds need attention"
            : !ready
                ? "Review missing or stale data"
                : budget.level > 0 ? "Check this month's spending" : "Your next useful step",
        !ready
            ? "Confirm account balances and disjoint reservations."
            : budget.level > 0
                ? budget.state + " based on your recorded transactions."
                : "Review savings goals and upcoming obligations.");
    tapCard(() -> navigate("Noēsis"));
  }

  private void showLedger() throws Exception {
    statPair(
        "Net recorded position",
        ledger.balance(currency),
        "Savings accounts",
        Planning.savingsBalance(ledger, currency));
    twoActions(
        "＋ Account",
        this::accountForm,
        "⇄ Transfer",
        () -> {
          newType = "Transfer";
          transactionForm(null);
        });
    boolean any = false;
    for (JSONObject account : currentAccounts()) {
      if (account.optBoolean("archived")) continue;
      any = true;
      String id = account.getString("id");
      long balance = ledger.accountBalance(id);
      card(
          account.getString("name"),
          money(balance),
          account.getString("kind") + " · manually confirmed " + account.getString("verifiedOn"));
      tapCard(() -> accountMenu(account));
    }
    if (!any)
      body.addView(
          text(
              "Add bank, cash or dedicated savings accounts. A debit card uses its underlying bank"
                  + " account balance.",
              15,
              muted));
    body.addView(button("Search transactions", () -> openTransactions(null, null, null)));
    body.addView(button("Import statement CSV", this::chooseImportAccount));
    body.addView(button("Archived accounts", this::archivedAccounts));
    body.addView(
        button(
            "Export transactions CSV",
            () ->
                alert()
                    .setTitle("Plaintext export")
                    .setMessage(
                        "Financial records will be exported without encryption. Use encrypted"
                            + " backup for recovery.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Choose destination", (d, w) -> document(EXPORT))
                    .show()));
  }

  private void accountMenu(JSONObject account) {
    try {
      String id = account.getString("id");
      alert()
          .setTitle(account.getString("name"))
          .setItems(
              new String[] {
                "View transactions",
                "Confirm actual balance",
                "Transfer funds",
                "Archive empty account"
              },
              (d, which) -> {
                if (which == 0) openTransactions(id, null, null);
                else if (which == 1) confirmAccount(account);
                else if (which == 2) {
                  newType =
                      "Savings".equals(account.optString("kind")) ? "Savings transfer" : "Transfer";
                  transactionForm(null);
                } else
                  mutate(
                      next -> {
                        if (next.accountBalance(id) != 0)
                          throw new IllegalArgumentException(
                              "Move or reconcile the remaining balance before archiving");
                        next.account(id).put("archived", true);
                      });
              })
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void archivedAccounts() {
    try {
      List<JSONObject> accounts = new ArrayList<>();
      for (JSONObject a : currentAccounts()) if (a.optBoolean("archived")) accounts.add(a);
      if (accounts.isEmpty()) {
        alert()
            .setMessage("No archived accounts. Archiving keeps historical transactions.")
            .setPositiveButton("OK", null)
            .show();
        return;
      }
      alert()
          .setTitle("Restore archived account")
          .setItems(
              accountNames(accounts),
              (d, i) ->
                  mutate(
                      next -> next.account(accounts.get(i).getString("id")).put("archived", false)))
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void openTransactions(String account, String category, String merchant) {
    accountFilter = account;
    categoryFilter = category;
    merchantFilter = merchant;
    page = "Transactions";
    render();
  }

  private void showTransactions() throws Exception {
    title(
        categoryFilter != null
            ? categoryFilter
            : merchantFilter != null ? merchantFilter : "Transactions");
    EditText search = input("Search merchant, amount, description or category", "", false);
    body.addView(search);
    LinearLayout list = column();
    body.addView(list);
    fillTransactions(list, "");
    search.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            try {
              fillTransactions(list, s.toString());
            } catch (Exception ex) {
              error(ex);
            }
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
  }

  private void fillTransactions(LinearLayout list, String query) throws Exception {
    list.removeAllViews();
    String term = query.toLowerCase(Locale.ROOT).trim();
    List<JSONObject> found = new ArrayList<>();
    LocalDate from = rangeStart == null ? selectedMonth.atDay(1) : rangeStart,
        to = rangeEnd == null ? selectedMonth.atEndOfMonth() : rangeEnd;
    for (int i = 0; i < ledger.transactions().length(); i++) {
      JSONObject t = ledger.transactions().getJSONObject(i);
      LocalDate date = LocalDate.parse(t.getString("date"));
      if (!currency.equals(t.getString("currency")) || date.isBefore(from) || date.isAfter(to))
        continue;
      if (accountFilter != null
          && !accountFilter.equals(t.getString("account"))
          && !accountFilter.equals(t.optString("toAccount"))) continue;
      if (categoryFilter != null && !categoryFilter.equals(t.getString("category"))) continue;
      if (merchantFilter != null && !merchantFilter.equals(t.getString("merchant"))) continue;
      String haystack =
          (t.getString("merchant")
                  + " "
                  + t.getString("description")
                  + " "
                  + t.getString("category")
                  + " "
                  + Money.decimal(t.getLong("amount"))
                  + " "
                  + t.getString("date"))
              .toLowerCase(Locale.ROOT);
      if (term.isEmpty() || haystack.contains(term)) found.add(t);
    }
    found.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));
    appendTransactions(list, found, 0);
  }

  private void appendTransactions(LinearLayout list, List<JSONObject> found, int offset) {
    int end = Math.min(found.size(), offset + 50);
    for (int i = offset; i < end; i++) {
      JSONObject t = found.get(i);
      Button row =
          button(
              t.optString("merchant")
                  + "   "
                  + money(t.optLong("amount"))
                  + "\n"
                  + t.optString("date")
                  + " · "
                  + t.optString("type")
                  + " · "
                  + t.optString("category"),
              () -> transactionForm(t));
      row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      row.setTextSize(14);
      list.addView(row);
    }
    if (end < found.size()) {
      Button more = button("Load 50 more · " + (found.size() - end) + " remaining", () -> {});
      more.setOnClickListener(
          v -> {
            list.removeView(more);
            appendTransactions(list, found, end);
          });
      list.addView(more);
    }
    if (found.isEmpty()) list.addView(text("No matching transactions in this period.", 15, muted));
  }

  private void showSpending() throws Exception {
    LocalDate from = rangeStart == null ? selectedMonth.atDay(1) : rangeStart,
        to = rangeEnd == null ? selectedMonth.atEndOfMonth() : rangeEnd;
    long spent = Planning.spending(ledger, currency, from, to, null, null);
    card(
        "NET SPENDING",
        money(spent),
        from + " — " + to + " · refunds reduce spending; transfers excluded");
    twoActions("Date range", this::rangeForm, "Monthly budget", () -> budgetForm(Planning.OVERALL));
    Planning.BudgetStatus overall =
        Planning.status(ledger, currency, selectedMonth, Planning.OVERALL, LocalDate.now());
    if (Planning.limit(ledger, currency, selectedMonth, Planning.OVERALL) != null)
      progress(
          selectedMonth + " budget · " + overall.state,
          overall.spent,
          overall.limit,
          "Remaining " + money(overall.remaining),
          () -> budgetForm(Planning.OVERALL));
    twoActions(
        byMerchant ? "✓ Merchants" : "Merchants",
        () -> {
          byMerchant = true;
          render();
        },
        byMerchant ? "Categories" : "✓ Categories",
        () -> {
          byMerchant = false;
          render();
        });
    Map<String, Long> rows = Planning.breakdown(ledger, currency, from, to, byMerchant);
    if (rows.isEmpty())
      body.addView(
          text("No spending yet in this period. Add a bill or import records.", 15, muted));
    for (Map.Entry<String, Long> entry : rows.entrySet()) {
      String name = entry.getKey();
      JSONObject cap =
          byMerchant || rangeStart != null
              ? null
              : Planning.limit(ledger, currency, selectedMonth, name);
      progress(
          name,
          entry.getValue(),
          cap != null && cap.getBoolean("enabled") ? cap.getLong("limit") : Math.max(1, spent),
          cap == null ? "Tap for underlying transactions" : "Monthly limit · tap for transactions",
          () -> openTransactions(null, byMerchant ? null : name, byMerchant ? name : null));
      if (!byMerchant) body.addView(button("Set " + name + " budget", () -> budgetForm(name)));
    }
    body.addView(
        button(
            "Add category limit",
            () -> {
              LinearLayout box = form();
              EditText name = input("Category", "", false);
              box.addView(name);
              dialog("Category budget", box, () -> budgetForm(name.getText().toString().trim()));
            }));
    body.addView(
        button(
            "Reuse previous month's budgets",
            () ->
                mutate(
                    next -> {
                      JSONObject previous =
                          Planning.budget(next, currency, selectedMonth.minusMonths(1));
                      if (previous == null)
                        throw new IllegalArgumentException("No budgets in the previous month");
                      if (Planning.budget(next, currency, selectedMonth) != null)
                        throw new IllegalArgumentException(
                            "This month already has limits; edit them instead of overwriting");
                      next.data
                          .getJSONObject("budgets")
                          .put(currency + ":" + selectedMonth, new JSONObject(previous.toString()));
                    })));
    title("Monthly spending trend");
    for (int i = 2; i >= 0; i--) {
      YearMonth month = selectedMonth.minusMonths(i);
      long amount = netSpent(month);
      progress(
          month.format(java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)),
          amount,
          Math.max(1, Math.max(spent, amount)),
          "Open this month's records",
          () -> {
            selectedMonth = month;
            rangeStart = null;
            rangeEnd = null;
            render();
          });
    }
    if (selectedMonth.equals(YearMonth.now()) && rangeStart == null) {
      card(
          "MONTH END RUN RATE",
          money(Planning.monthEndProjection(spent, selectedMonth, LocalDate.now())),
          "Linear estimate from elapsed days; preliminary if records are incomplete.");
    }
  }

  private void rangeForm() {
    alert()
        .setTitle("Spending period")
        .setItems(
            new String[] {
              "Selected month", "Last 3 months", "Last 6 months", "Current year", "Custom dates"
            },
            (d, i) -> {
              if (i == 4) {
                LinearLayout box = form();
                EditText
                    start = input("Start YYYY-MM-DD", selectedMonth.atDay(1).toString(), false),
                    end = input("End YYYY-MM-DD", LocalDate.now().toString(), false);
                box.addView(start);
                box.addView(end);
                dialog(
                    "Custom period",
                    box,
                    () -> {
                      LocalDate a = LocalDate.parse(start.getText().toString()),
                          b = LocalDate.parse(end.getText().toString());
                      if (b.isBefore(a))
                        throw new IllegalArgumentException("End must follow start");
                      rangeStart = a;
                      rangeEnd = b;
                      render();
                    });
              } else {
                rangeStart =
                    i == 0
                        ? null
                        : i == 1
                            ? selectedMonth.minusMonths(2).atDay(1)
                            : i == 2
                                ? selectedMonth.minusMonths(5).atDay(1)
                                : LocalDate.now().withDayOfYear(1);
                rangeEnd = i == 0 ? null : i == 3 ? LocalDate.now() : selectedMonth.atEndOfMonth();
                render();
              }
            })
        .show();
  }

  private void budgetForm(String category) {
    try {
      if (category.isEmpty()) throw new IllegalArgumentException("Enter a category");
      JSONObject old = Planning.limit(ledger, currency, selectedMonth, category);
      LinearLayout box = form();
      EditText
          value =
              input(
                  "Monthly limit in " + currency,
                  old == null ? "" : Money.decimal(old.getLong("limit")),
                  true),
          warningField =
              input(
                  "Warning percent",
                  old == null ? "90" : String.valueOf(old.getInt("warning")),
                  true);
      CheckBox enabled = new CheckBox(this);
      enabled.setText(R.string.enable_budget);
      enabled.setChecked(old == null || old.getBoolean("enabled"));
      box.addView(value);
      box.addView(warningField);
      box.addView(enabled);
      box.addView(
          text(
              "Zero is a zero-spend budget. Disabled is different from missing. Category limits do"
                  + " not reserve extra money.",
              13,
              muted));
      dialog(
          (category.equals("*") ? "Overall" : category) + " · " + selectedMonth,
          box,
          () -> {
            Ledger next = ledger.copy();
            Planning.setBudget(
                next,
                currency,
                selectedMonth,
                category,
                Money.parse(value.getText().toString()),
                enabled.isChecked(),
                Integer.parseInt(warningField.getText().toString()));
            commit(next);
          });
    } catch (Exception ex) {
      error(ex);
    }
  }

  private int goalCount() {
    try {
      int n = 0;
      JSONArray goals = ledger.data.getJSONArray("goals");
      for (int i = 0; i < goals.length(); i++)
        if (currency.equals(goals.getJSONObject(i).getString("currency"))) n++;
      return n;
    } catch (Exception ex) {
      return 0;
    }
  }

  private void showGoals() throws Exception {
    long savings = Planning.savingsBalance(ledger, currency), allocated = 0;
    JSONArray goals = ledger.data.getJSONArray("goals");
    for (int i = 0; i < goals.length(); i++)
      if (currency.equals(goals.getJSONObject(i).getString("currency")))
        allocated = Math.addExact(allocated, goals.getJSONObject(i).getLong("allocated"));
    statPair("Actual savings", savings, "Unallocated", Math.subtractExact(savings, allocated));
    if (savings > 0) {
      Map<String, Long> portions = new LinkedHashMap<>();
      for (int i = 0; i < goals.length(); i++) {
        JSONObject goal = goals.getJSONObject(i);
        if (currency.equals(goal.getString("currency"))) {
          String name = goal.getString("name");
          portions.put(
              name, Math.addExact(portions.getOrDefault(name, 0L), goal.getLong("allocated")));
        }
      }
      String free = "Unallocated savings";
      while (portions.containsKey(free)) free += " ·";
      portions.put(free, Math.subtractExact(savings, allocated));
      ringChart("Your savings mix", "Actual savings allocated to goals · " + currency, portions);
    }
    twoActions(
        "＋ Savings account",
        () -> {
          newAccountKind = "Savings";
          accountForm();
        },
        "＋ Goal",
        () -> goalForm(null));
    body.addView(
        button(
            "Move money to savings",
            () -> {
              newType = "Savings transfer";
              transactionForm(null);
            }));
    for (JSONObject a : currentAccounts())
      if ("Savings".equals(a.getString("kind"))) {
        card(
            a.getString("name"),
            money(ledger.accountBalance(a.getString("id"))),
            "Allocated " + money(Planning.allocated(ledger, a.getString("id"))));
        tapCard(() -> accountMenu(a));
      }
    title("Your goals");
    if (goalCount() == 0)
      body.addView(
          text(
              "Create a named goal linked to a savings account. Allocating funds does not create"
                  + " another expense or subtract protected savings twice.",
              15,
              muted));
    for (int i = 0; i < goals.length(); i++) {
      JSONObject goal = goals.getJSONObject(i);
      if (!currency.equals(goal.getString("currency"))) continue;
      String pace =
          goal.optString("deadline").isEmpty()
              ? "No deadline"
              : money(Planning.requiredMonthly(goal, LocalDate.now()))
                  + " per month through "
                  + goal.getString("deadline");
      progress(
          goal.getString("name"),
          goal.getLong("allocated"),
          goal.getLong("target"),
          pace,
          () -> goalMenu(goal));
    }
  }

  private void goalMenu(JSONObject goal) {
    alert()
        .setTitle(goal.optString("name"))
        .setItems(
            new String[] {
              "Edit goal and allocation", "Contribution history", "Delete goal allocation"
            },
            (d, i) -> {
              if (i == 0) goalForm(goal);
              else if (i == 1) {
                StringBuilder history = new StringBuilder();
                JSONArray rows = goal.optJSONArray("history");
                for (int j = rows.length() - 1; j >= 0; j--) {
                  JSONObject entry = rows.optJSONObject(j);
                  history
                      .append(entry.optString("date"))
                      .append(" · ")
                      .append(money(entry.optLong("after") - entry.optLong("before")))
                      .append('\n');
                }
                alert()
                    .setMessage(history.length() == 0 ? "No allocation changes" : history)
                    .setPositiveButton("Close", null)
                    .show();
              } else
                alert()
                    .setTitle("Delete goal?")
                    .setMessage(
                        "This releases its allocation. Money remains in the savings account.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton(
                        "Delete",
                        (x, y) ->
                            mutate(
                                next -> {
                                  JSONArray list = next.data.getJSONArray("goals");
                                  for (int j = 0; j < list.length(); j++)
                                    if (goal.optString("id")
                                        .equals(list.getJSONObject(j).getString("id"))) {
                                      next.audit("Delete goal", list.getJSONObject(j));
                                      list.remove(j);
                                      break;
                                    }
                                }))
                    .show();
            })
        .show();
  }

  private void goalForm(JSONObject old) {
    try {
      List<JSONObject> savings = new ArrayList<>();
      for (JSONObject a : currentAccounts())
        if ("Savings".equals(a.getString("kind")) && !a.optBoolean("archived")) savings.add(a);
      if (savings.isEmpty()) {
        newAccountKind = "Savings";
        accountForm();
        return;
      }
      LinearLayout box = form();
      EditText name = input("Goal name", old == null ? "" : old.getString("name"), false),
          target = input("Target", old == null ? "" : Money.decimal(old.getLong("target")), true),
          allocation =
              input(
                  "Allocate existing savings",
                  old == null ? "0" : Money.decimal(old.getLong("allocated")),
                  true),
          deadline =
              input(
                  "Deadline YYYY-MM-DD (optional)",
                  old == null ? "" : old.getString("deadline"),
                  false);
      Spinner account = spinner(accountNames(savings)),
          priority = spinner(new String[] {"1 · highest", "2", "3 · normal", "4", "5 · lowest"});
      priority.setSelection(old == null ? 2 : old.getInt("priority") - 1);
      if (old != null)
        for (int i = 0; i < savings.size(); i++)
          if (savings.get(i).getString("id").equals(old.getString("account")))
            account.setSelection(i);
      for (View v : new View[] {name, account, target, allocation, deadline, priority})
        box.addView(v);
      box.addView(
          text(
              "Allocations are portions of money already in savings. Transfer money into the"
                  + " account first.",
              13,
              muted));
      dialog(
          old == null ? "New savings goal" : "Edit savings goal",
          box,
          () -> {
            Ledger next = ledger.copy();
            Planning.putGoal(
                next,
                old == null ? null : old.getString("id"),
                name.getText().toString(),
                savings.get(account.getSelectedItemPosition()).getString("id"),
                Money.parse(target.getText().toString()),
                Money.parse(allocation.getText().toString()),
                deadline.getText().toString().trim(),
                priority.getSelectedItemPosition() + 1);
            commit(next);
          });
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void showSettings() {
    if (page.equals("Settings")) {
      title("Make Noēsis yours");
      settingsTile(
          "✦",
          "Connections & discovery",
          "AI reports, Gmail and discovered accounts",
          "SettingsConnections");
      settingsTile(
          "◈", "Money & budgets", "Accounts, currency and spending limits", "SettingsMoney");
      settingsTile(
          "◇", "Privacy & backups", "App lock, encrypted backups and recovery", "SettingsPrivacy");
      settingsTile(
          "☷", "History & data", "Categories, audit trail and data controls", "SettingsData");
      body.addView(text("Noēsis Finance 0.5.0 · debug evaluation", 12, muted));
      return;
    }
    if (page.equals("SettingsConnections")) {
      title("Connections & discovery");
      body.addView(button("Private AI report", () -> navigate("Email")));
      body.addView(button("Discover and approve accounts", this::accountForm));
      body.addView(
          text(
              "AI discovery runs on the 1st. The private report is refreshed after unlock. Dates"
                  + " come from each document.",
              14,
              muted));
      return;
    }
    if (page.equals("SettingsMoney")) {
      title("Money & budgets");
      body.addView(button("My account and balances", () -> navigate("Accounts")));
      body.addView(button("Financial safeguards and assumptions", () -> navigate("Safeguards")));
      body.addView(button("Budget notifications and quiet hours", this::notificationForm));
      body.addView(
          button(
              "Primary currency",
              () ->
                  alert()
                      .setTitle("Preferred currency")
                      .setItems(
                          new String[] {"RSD", "EUR"},
                          (d, i) ->
                              mutate(
                                  next -> {
                                    currency = new String[] {"RSD", "EUR"}[i];
                                    next.data.put("primaryCurrency", currency);
                                  }))
                      .show()));
      return;
    }
    if (page.equals("SettingsPrivacy")) {
      title("Privacy & backups");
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
                      .show()));
      body.addView(button("Create encrypted backup", () -> document(BACKUP)));
      body.addView(button("Restore encrypted backup", () -> document(RESTORE)));
      body.addView(button("Lock now", this::lock));
      return;
    }
    title("History & data");
    body.addView(button("Review learned categories", this::rulesForm));
    body.addView(button("View change history", this::history));
    body.addView(button("Manual account setup (offline fallback)", this::manualAccountForm));
    body.addView(button("Delete all local financial data", this::deleteAll));
    body.addView(text("Changes stay on your device until you approve them.", 13, muted));
  }

  private void settingsTile(String icon, String label, String note, String destination) {
    LinearLayout box = chartPanel(icon + "  " + label, note);
    box.setMinimumHeight(dp(100));
    box.setContentDescription(label + ". " + note);
    box.setFocusable(true);
    box.setClickable(true);
    box.setOnClickListener(
        v -> {
          if (!busy) navigate(destination);
        });
  }

  private void notificationForm() {
    try {
      JSONObject prefs = ledger.data.optJSONObject("preferences");
      LinearLayout box = form();
      CheckBox enabled = new CheckBox(this);
      enabled.setText(R.string.enable_budget_alerts);
      enabled.setChecked(prefs != null && prefs.optBoolean("budgetNotifications"));
      EditText
          start =
              input(
                  "Quiet hours start (0–23)",
                  String.valueOf(prefs == null ? 22 : prefs.optInt("quietStart", 22)),
                  true),
          end =
              input(
                  "Quiet hours end (0–23)",
                  String.valueOf(prefs == null ? 8 : prefs.optInt("quietEnd", 8)),
                  true);
      box.addView(enabled);
      box.addView(start);
      box.addView(end);
      box.addView(
          text(
              "Alerts are checked after recorded changes. No continuous"
                  + " monitoring. They require reviewed data. Refunds below 80% rearm a threshold;"
                  + " equal quiet-hour values disable quiet hours.",
              13, muted));
      dialog(
          "Budget alerts",
          box,
          () -> {
            int a = Integer.parseInt(start.getText().toString()),
                b = Integer.parseInt(end.getText().toString());
            if (a < 0 || a > 23 || b < 0 || b > 23)
              throw new IllegalArgumentException("Hours must be between 0 and 23");
            Ledger next = ledger.copy();
            next.data.put(
                "preferences",
                new JSONObject()
                    .put("budgetNotifications", enabled.isChecked())
                    .put("quietStart", a)
                    .put("quietEnd", b));
            commit(next);
            if (enabled.isChecked()
                && Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED)
              requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 91);
          });
    } catch (Exception ex) {
      error(ex);
    }
  }

  @Override
  public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(request, permissions, results);
    if (request == 91 && unlocked && ledger != null) mutate(next -> {});
  }

  private void showNoesis() {
    try {
      title("Financial intelligence");
      boolean ready = ledger.complete(currency, LocalDate.now());
      card(
          "DATA COVERAGE",
          ready ? "Manually reviewed" : "Review required",
          ready
              ? "Account and reservation confirmations are recent."
              : "Missing or stale balances can change every conclusion.");
      tapCard(() -> navigate("Review"));
      Planning.BudgetStatus state =
          Planning.status(ledger, currency, selectedMonth, Planning.OVERALL, LocalDate.now());
      if (Planning.limit(ledger, currency, selectedMonth, "*") != null) {
        card(
            "MONTHLY BUDGET",
            state.state,
            "Net spending " + money(state.spent) + " · remaining " + money(state.remaining));
        tapCard(() -> navigate("Spending"));
      }
      if (ledger.safeToSpend(currency) < 0) {
        card(
            "PROTECTED FUNDS",
            "A shortfall needs review",
            money(ledger.safeToSpend(currency)) + " after current reservations");
        tapCard(() -> navigate("Safeguards"));
      }
      if (goalCount() > 0) {
        card(
            "SAVINGS PLAN",
            goalCount() + " goals",
            money(Planning.savingsBalance(ledger, currency)) + " held in savings accounts");
        tapCard(() -> navigate("Goals"));
      }
      body.addView(button("Review financial actions", () -> navigate("Review")));
      body.addView(button("Scour Email and review discoveries", () -> navigate("Email")));
      body.addView(button("Purchase affordability", this::purchaseForm));
      body.addView(
          text(
              "Insights use the local ledger. External AI is not required. Email requires its own"
                  + " authorization; a ChatGPT or Gemini subscription does not connect it.",
              13,
              muted));
    } catch (Exception ex) {
      error(ex);
    }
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
          "Add and confirm accounts, then review safeguards in Settings. Bank coverage is not"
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
          {"reserve", "Additional reserve outside savings accounts"},
          {"committed", "Other protected funds outside savings accounts"},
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

  private static final int PICK_RECEIPT = 21,
      TAKE_RECEIPT = 22,
      GMAIL_AUTH = 23,
      TEXT_DOCUMENT = 24;
  private java.io.File cameraFile;
  private android.net.Uri cameraUri;
  private String mailRequestAccount = "";
  private boolean mailScanRequested;
  private LocalDate scanFrom = LocalDate.now().minusMonths(12), scanTo = LocalDate.now();
  private volatile boolean cancelDiscovery;
  private ProgressBar operationProgress;

  private void scanBill() {
    alert()
        .setTitle("Scan Bill")
        .setItems(
            new String[] {
              "Take a photo", "Choose receipt image", "Paste receipt text", "Add bill manually"
            },
            (d, i) -> {
              if (i == 0) {
                try {
                  File directory = new File(getCacheDir(), "receipt-capture");
                  if (!directory.exists() && !directory.mkdirs())
                    throw new IOException("Camera storage unavailable");
                  cameraFile = File.createTempFile("receipt-", ".jpg", directory);
                  cameraUri =
                      androidx.core.content.FileProvider.getUriForFile(
                          this, "com.noesis.finance.capture", cameraFile);
                  Intent intent =
                      new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                          .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, cameraUri)
                          .addFlags(
                              Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                  | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                  intent.setClipData(ClipData.newRawUri("Receipt capture", cameraUri));
                  picker = true;
                  startActivityForResult(intent, TAKE_RECEIPT);
                } catch (Exception ex) {
                  picker = false;
                  error(
                      new IOException(
                          "No compatible camera is available. Choose an existing receipt image"
                              + " instead."));
                }
              } else if (i == 1) {
                Intent intent =
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
                picker = true;
                try {
                  startActivityForResult(intent, PICK_RECEIPT);
                } catch (ActivityNotFoundException ex) {
                  picker = false;
                  error(new IOException("No image document provider available"));
                }
              } else if (i == 2) pasteReceipt();
              else {
                newType = "Expense";
                transactionForm(null);
              }
            })
        .show();
  }

  private void pasteReceipt() {
    LinearLayout box = form();
    EditText text = input("Paste receipt text", "", false);
    text.setMinLines(5);
    box.addView(text);
    dialog(
        "Financial text",
        box,
        () ->
            reviewReceipt(
                ReceiptParser.parse(text.getText().toString(), currency),
                "text:" + fingerprint(text.getText().toString().getBytes(StandardCharsets.UTF_8))));
  }

  private static String fingerprint(byte[] bytes) throws Exception {
    return java.util.Base64.getEncoder()
        .encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  private void setWorking(boolean value, String label) {
    busy = value;
    if (operationProgress != null)
      operationProgress.setVisibility(value ? View.VISIBLE : View.GONE);
    if (value) Toast.makeText(this, label, Toast.LENGTH_SHORT).show();
  }

  private void scanImage(android.net.Uri uri) {
    if (busy) return;
    long epoch = sessionEpoch;
    setWorking(true, "Reading receipt on this device…");
    worker.execute(
        () -> {
          byte[] bytes = null;
          try {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
              bytes = BackupCodec.readLimited(Objects.requireNonNull(in));
            }
            String source = "image:" + fingerprint(bytes);
            String text = ReceiptOcr.recognize(bytes, 0);
            ReceiptParser.Draft result = ReceiptParser.parse(text, currency);
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (unlocked && epoch == sessionEpoch) reviewReceipt(result, source);
                });
          } catch (Exception ex) {
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (unlocked && epoch == sessionEpoch)
                    error(
                        new IOException(
                            "Receipt recognition failed. Try a sharper image, rotate the photo or"
                                + " use manual entry."));
                });
          } finally {
            if (bytes != null) Arrays.fill(bytes, (byte) 0);
            if (cameraFile != null) {
              cameraFile.delete();
              cameraFile = null;
              cameraUri = null;
            }
          }
        });
  }

  private void reviewReceipt(ReceiptParser.Draft draft, String source) {
    if (!unlocked) return;
    try {
      if (!draft.currency.equals(currency)) {
        alert()
            .setTitle("Receipt currency differs")
            .setMessage(
                "Detected "
                    + draft.currency
                    + ". Switch the displayed currency and choose its account before adding this"
                    + " receipt.")
            .setPositiveButton("OK", null)
            .show();
        return;
      }
      if (ledger.hasSource(source)) {
        alert()
            .setMessage(
                "This exact image or text has already been added. Review its existing transaction"
                    + " instead of duplicating it.")
            .setPositiveButton("OK", null)
            .show();
        return;
      }
      if (!draft.kind.equals("Receipt")) {
        alert()
            .setTitle(draft.kind + " evidence")
            .setMessage(
                "This document is not proof of a cash payment. It was not added as income or an"
                    + " expense. Statement/payslip extraction needs further review.")
            .setPositiveButton("OK", null)
            .show();
        return;
      }
      String summary =
          "Merchant: "
              + (draft.merchant.isEmpty() ? "Needs confirmation" : draft.merchant)
              + "\nDate: "
              + (draft.date.isEmpty() ? "Needs confirmation" : draft.date)
              + "\nTotal: "
              + (draft.total == null
                  ? "Needs confirmation"
                  : Money.format(draft.total, draft.currency))
              + "\n\n"
              + String.join("\n", draft.issues)
              + "\n\n"
              + "OCR is a proposal. Confirm the actual payable total and transaction details. Latin"
              + " script is supported; Cyrillic recognition is not guaranteed.";
      alert()
          .setTitle("Review receipt")
          .setMessage(summary)
          .setNegativeButton("Cancel", null)
          .setPositiveButton(
              "Edit proposed expense",
              (d, w) -> {
                try {
                  captureDraft = draft.json().put("sourceId", source);
                  newType = "Expense";
                  transactionForm(null);
                } catch (Exception ex) {
                  error(ex);
                }
              })
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void showDirectEmail() throws Exception {
    title("Scour Email");
    body.addView(
        text("Receipts, statements and income documents, together for review.", 15, muted));
    body.addView(primary("Connect another Gmail account", () -> authorizeMail("", true)));
    body.addView(
        text("Dates are detected from each document. No scan period needs selecting.", 14, muted));
    JSONArray accounts = ledger.data.getJSONArray("mailAccounts");
    for (int i = 0; i < accounts.length(); i++) {
      JSONObject a = accounts.getJSONObject(i);
      String email = a.getString("email");
      card(
          email,
          a.optString("status", "Ready"),
          "Last completed scan: "
              + a.optString("lastSuccess", "Never")
              + "\n"
              + a.optString("range", "No scan yet"));
      tapCard(
          () ->
              alert()
                  .setTitle(email)
                  .setItems(
                      new String[] {
                        "Scan now · automatic date coverage",
                        "Check for new documents",
                        "Reauthorize",
                        "Disconnect and revoke"
                      },
                      (d, which) -> {
                        if (which == 3) disconnectMail(email);
                        else {
                          if (which == 1) {
                            String since = a.optString("lastScannedTo");
                            if (!since.isEmpty()) scanFrom = LocalDate.parse(since).minusDays(3);
                            scanTo = LocalDate.now();
                          }
                          authorizeMail(email, which < 2);
                        }
                      })
                  .show());
    }
    if (busy) body.addView(button("Cancel email discovery", () -> cancelDiscovery = true));
    title("Financial discoveries");
    JSONArray evidence = ledger.data.getJSONArray("evidence");
    int count = 0;
    for (int i = evidence.length() - 1; i >= 0 && count < 50; i--) {
      JSONObject item = evidence.getJSONObject(i);
      if (!"Review".equals(item.optString("status"))) continue;
      count++;
      JSONObject draft = item.getJSONObject("draft");
      card(
          item.optString("subject"),
          draft.optString("kind", "Document"),
          item.getString("date")
              + " · "
              + item.getString("email")
              + "\n"
              + item.optInt("attachmentCount")
              + " attachment(s) · extracted text needs review");
      tapCard(() -> reviewDiscovery(item));
    }
    if (count == 0)
      body.addView(
          text(
              "No documents waiting for review. Nothing has been fetched from a mailbox until you"
                  + " authorize and run a scan.",
              14,
              muted));
    body.addView(
        text(
            "Daily ChatGPT reports are managed in your chat. They do not update this ledger"
                + " automatically.",
            13,
            muted));
    body.addView(
        button(
            "What this scan covers",
            () ->
                alert()
                    .setTitle("Discovery coverage")
                    .setMessage(
                        "Matching message text and attachment metadata, up to 500 new messages per"
                            + " pass. Attachment contents need separate review. ChatGPT reports use"
                            + " separately connected Gmail access; this app does not receive those"
                            + " reports or run background ChatGPT scans.")
                    .setPositiveButton("Close", null)
                    .show()));
    body.addView(button("Offline alternative · paste financial text", this::pasteReceipt));
    body.addView(button("Import a bank CSV instead", this::chooseImportAccount));
  }

  private void directGmailScan() {
    if (!unlocked || busy) return;
    try {
      JSONArray accounts = ledger.data.getJSONArray("mailAccounts");
      navigate("Email");
      if (accounts.length() == 0) authorizeMail("", true);
      else if (accounts.length() == 1)
        authorizeMail(accounts.getJSONObject(0).getString("email"), true);
      else {
        String[] names = new String[accounts.length() + 1];
        for (int i = 0; i < accounts.length(); i++)
          names[i] = accounts.getJSONObject(i).getString("email");
        names[accounts.length()] = "Connect another Gmail account";
        alert()
            .setTitle("Scour Gmail")
            .setItems(names, (d, i) -> authorizeMail(i == names.length - 1 ? "" : names[i], true))
            .show();
      }
    } catch (Exception ex) {
      error(ex);
    }
  }

  private static final int PICK_AI_FEED = 24;

  private void scourEmail() {
    navigate("Email");
    if (ledger.data.optString("aiFeedUri").isEmpty()) connectAiFeed();
    else requestAiScan();
  }

  private void connectAiFeed() {
    try {
      Intent intent =
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
              .setType("*/*")
              .addCategory(Intent.CATEGORY_OPENABLE)
              .addFlags(
                  Intent.FLAG_GRANT_READ_URI_PERMISSION
                      | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                      | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
      intent.putExtra(
          Intent.EXTRA_MIME_TYPES,
          new String[] {"application/json", "text/plain", "application/octet-stream"});
      intent.putExtra(
          Intent.EXTRA_TITLE, "Choose Noesis-Finance-Private-Feed.json in Google Drive");
      picker = true;
      startActivityForResult(intent, PICK_AI_FEED);
    } catch (Exception ex) {
      picker = false;
      error(
          new IOException(
              "Open Google Drive on this phone to connect your private Noēsis report."));
    }
  }

  private void refreshAiFeed(android.net.Uri selected, boolean showResult) {
    if (!unlocked || ledger == null || busy) return;
    String uri = selected == null ? ledger.data.optString("aiFeedUri") : selected.toString();
    if (uri.isEmpty()) return;
    long epoch = sessionEpoch;
    JSONObject previous = ledger.data.optJSONObject("aiFeed");
    setWorking(true, "Reading your private AI report…");
    worker.execute(
        () -> {
          try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input =
                getContentResolver().openInputStream(android.net.Uri.parse(uri))) {
              if (input == null) throw new IOException("Report is unavailable");
              byte[] buffer = new byte[8192];
              int count;
              while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > 1_000_000)
                  throw new IOException("AI report exceeds review limits");
                bytes.write(buffer, 0, count);
              }
            }
            JSONObject feed =
                ReviewFeed.merge(
                    previous,
                    ReviewFeed.parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8)));
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (!unlocked || epoch != sessionEpoch) return;
                  mutate(next -> next.data.put("aiFeed", feed).put("aiFeedUri", uri));
                  if (showResult) navigate("Email");
                });
          } catch (Exception ex) {
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (unlocked && epoch == sessionEpoch && showResult)
                    error(
                        new IOException(
                            "The report could not be refreshed. Existing records are preserved."
                                + " Reconnect the private Drive file or try again online. "
                                + safeMessage(ex)));
                });
          }
        });
  }

  private JSONObject readAiReport(android.net.Uri uri) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (InputStream input = getContentResolver().openInputStream(uri)) {
      if (input == null) throw new IOException("Report unavailable");
      byte[] buffer = new byte[8192];
      int count;
      while ((count = input.read(buffer)) != -1) {
        if (bytes.size() + count > 1_000_000) throw new IOException("Report exceeds review limits");
        bytes.write(buffer, 0, count);
      }
    }
    return ReviewFeed.parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
  }

  private void requestAiScan() {
    if (!unlocked || busy) return;
    String source = ledger.data.optString("aiFeedUri");
    if (source.isEmpty()) {
      connectAiFeed();
      return;
    }
    long epoch = sessionEpoch;
    android.net.Uri uri = android.net.Uri.parse(source);
    setWorking(true, "Requesting an AI email scan…");
    worker.execute(
        () -> {
          try {
            JSONObject report = readAiReport(uri);
            JSONObject request = report.optJSONObject("scanRequest");
            if (request != null && "pending".equals(request.optString("status")))
              throw new IOException("A scan is already waiting for the next hourly AI check.");
            String id = UUID.randomUUID().toString();
            // Re-read immediately before replacing the report; never edit account/payment
            // proposals.
            report = readAiReport(uri);
            report.put(
                "scanRequest",
                new JSONObject()
                    .put("id", id)
                    .put("requestedAt", Instant.now().toString())
                    .put("status", "pending"));
            try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
              if (out == null) throw new IOException("Choose an editable Drive report");
              out.write(report.toString().getBytes(StandardCharsets.UTF_8));
              out.flush();
            }
            JSONObject verified = readAiReport(uri);
            if (!id.equals(verified.getJSONObject("scanRequest").getString("id")))
              throw new IOException(
                  "Report changed during the request. Refresh before trying again.");
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (!unlocked || epoch != sessionEpoch) return;
                  mutate(next -> next.data.put("aiFeed", verified));
                  navigate("Email");
                });
          } catch (Exception ex) {
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (unlocked && epoch == sessionEpoch)
                    error(
                        new IOException(
                            "Scan request was not confirmed. "
                                + safeMessage(ex)
                                + " Your approved ledger is unchanged."));
                });
          }
        });
  }

  private void showEmail() throws Exception {
    title("Your AI inbox");
    JSONObject feed = ledger.data.optJSONObject("aiFeed");
    card(
        "MONTHLY DISCOVERY",
        feed == null ? "Connect your private report" : "Ready to review",
        feed == null
            ? "AI finds accounts, balances, spending and income. You approve the results."
            : "Report generated "
                + feed.optString("generatedAt")
                + " · dates detected from documents");
    body.addView(
        primary(
            feed == null ? "Connect private Drive report" : "Scour emails · request AI scan",
            feed == null ? this::connectAiFeed : this::requestAiScan));
    if (feed != null) body.addView(button("Refresh results", () -> refreshAiFeed(null, true)));
    body.addView(
        text(
            "Automatic discovery runs on the 1st. Manual requests are checked hourly by your AI"
                + " task. Results refresh here after unlock; dates come from documents.",
            14,
            muted));
    if (feed != null
        && feed.optJSONObject("scanRequest") != null
        && "pending".equals(feed.optJSONObject("scanRequest").optString("status")))
      body.addView(text("AI scan requested · waiting for the next hourly check", 14, tokens.blue));
    if (feed != null) {
      body.addView(
          text(
              "A statement opening balance is a historical baseline, not a current bank balance."
                  + " Review source coverage before relying on totals.",
              13,
              muted));
      JSONArray notes = feed.optJSONArray("notes");
      if (notes != null && notes.length() > 0)
        body.addView(
            button(
                "What AI checked & what is missing",
                () -> {
                  try {
                    alert()
                        .setTitle("Report coverage")
                        .setMessage(notes.join("\n\n"))
                        .setPositiveButton("Close", null)
                        .show();
                  } catch (Exception ex) {
                    error(ex);
                  }
                }));
      title("Accounts to approve");
      accountProposals(feed);
      title("Spending & income to review");
      JSONArray transactions = feed.getJSONArray("transactions");
      body.addView(
          button(
              "Review clear payments together",
              () -> {
                try {
                  ReviewFeed.Batch batch = ReviewFeed.prepareBatch(ledger, transactions);
                  if (batch.approved == 0)
                    throw new IllegalArgumentException(
                        "Approve or link the account first. Uncertain or similar payments stay in"
                            + " review.");
                  alert()
                      .setTitle("Approve " + batch.approved + " payments?")
                      .setMessage(
                          "Only source-supported, settled payments for approved accounts will be"
                              + " added. "
                              + batch.held
                              + " items remain held for review. You can inspect individual entries"
                              + " below. Existing entries are preserved.")
                      .setNegativeButton("Keep reviewing", null)
                      .setPositiveButton(
                          "Approve payments",
                          (d, w) -> {
                            try {
                              commit(batch.candidate);
                            } catch (Exception ex) {
                              error(ex);
                            }
                          })
                      .show();
                } catch (Exception ex) {
                  error(ex);
                }
              }));
      int shown = 0;
      for (int i = 0; i < transactions.length() && shown < 50; i++) {
        JSONObject t = transactions.getJSONObject(i);
        if (ledger.hasSource("ai-feed:" + t.getString("id"))) continue;
        shown++;
        card(
            t.getString("merchant"),
            t.isNull("amountMinor")
                ? "Amount needs review"
                : Money.format(t.getLong("amountMinor"), t.getString("currency")),
            t.optString("type")
                + " · "
                + (t.isNull("date") ? "Date unresolved" : t.getString("date")));
        tapCard(() -> reviewFeedTransaction(t));
      }
      if (shown == 0) body.addView(text("No new payments waiting for approval.", 14, muted));
    }
    body.addView(button("Reconnect report", this::connectAiFeed));
    body.addView(button("Direct Gmail scan (advanced connection)", this::directGmailScan));
  }

  private void accountForm() {
    try {
      navigate("Email");
      if (ledger.data.optJSONObject("aiFeed") == null) connectAiFeed();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void accountProposals(JSONObject feed) throws Exception {
    JSONArray accounts = feed.getJSONArray("accounts");
    int count = 0;
    for (int i = 0; i < accounts.length(); i++) {
      JSONObject a = accounts.getJSONObject(i);
      if (ReviewFeed.accountFor(ledger, a.getString("id")) != null) continue;
      count++;
      card(
          a.getString("name"),
          a.isNull("openingMinor")
              ? "Opening balance not found"
              : Money.format(a.getLong("openingMinor"), a.getString("currency")),
          a.isNull("openingDate")
              ? "Statement date needs review"
              : "Opening balance before " + a.getString("openingDate"));
      tapCard(() -> reviewFeedAccount(a));
    }
    if (count == 0) body.addView(text("No new accounts waiting for approval.", 14, muted));
  }

  private String reportEvidence(JSONObject proposal) throws Exception {
    StringBuilder result = new StringBuilder();
    JSONArray sources = proposal.getJSONArray("sources"),
        issues = proposal.getJSONArray("uncertainties");
    for (int i = 0; i < sources.length(); i++)
      result.append("• ").append(sources.getJSONObject(i).getString("summary")).append("\n");
    for (int i = 0; i < issues.length(); i++)
      result.append("Review: ").append(issues.getString(i)).append("\n");
    return result.toString();
  }

  private void reviewFeedAccount(JSONObject proposal) {
    try {
      AlertDialog.Builder review =
          alert()
              .setTitle("Approve discovered account?")
              .setMessage(
                  proposal.getString("name")
                      + "\n"
                      + (proposal.isNull("openingMinor")
                          ? "Opening balance unknown"
                          : Money.format(
                              proposal.getLong("openingMinor"), proposal.getString("currency")))
                      + "\n"
                      + (proposal.isNull("openingDate")
                          ? "Date unresolved"
                          : proposal.getString("openingDate"))
                      + "\n\n"
                      + reportEvidence(proposal))
              .setNegativeButton("Later", null)
              .setPositiveButton(
                  "Approve account",
                  (d, w) -> {
                    try {
                      commit(ReviewFeed.approveAccount(ledger, proposal));
                    } catch (Exception ex) {
                      error(ex);
                    }
                  });
      if (!currentAccounts().isEmpty())
        review.setNeutralButton(
            "Link existing",
            (d, w) -> {
              try {
                List<JSONObject> accounts = currentAccounts();
                alert()
                    .setTitle("Link account · keep existing opening balance")
                    .setItems(
                        accountNames(accounts),
                        (dialog, index) -> {
                          try {
                            commit(
                                ReviewFeed.linkAccount(
                                    ledger, proposal, accounts.get(index).getString("id")));
                          } catch (Exception ex) {
                            error(ex);
                          }
                        })
                    .show();
              } catch (Exception ex) {
                error(ex);
              }
            });
      review.show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void reviewFeedTransaction(JSONObject proposal) {
    try {
      alert()
          .setTitle("Approve recorded payment?")
          .setMessage(
              proposal.getString("merchant")
                  + "\n"
                  + proposal.getString("type")
                  + "\n"
                  + (proposal.isNull("amountMinor")
                      ? "Amount unresolved"
                      : Money.format(
                          proposal.getLong("amountMinor"), proposal.getString("currency")))
                  + "\n"
                  + (proposal.isNull("date") ? "Date unresolved" : proposal.getString("date"))
                  + "\n\n"
                  + reportEvidence(proposal))
          .setNegativeButton("Later", null)
          .setPositiveButton(
              "Approve payment",
              (d, w) -> {
                try {
                  commit(ReviewFeed.approveTransaction(ledger, proposal));
                } catch (Exception ex) {
                  error(ex);
                }
              })
          .show();
    } catch (Exception ex) {
      error(ex);
    }
  }

  private void authorizeMail(String account, boolean scan) {
    if (!unlocked || busy) return;
    mailRequestAccount = account;
    mailScanRequested = scan;
    scanTo = LocalDate.now();
    scanFrom = scanTo.minusMonths(12);
    try {
      JSONArray all = ledger.data.getJSONArray("mailAccounts");
      for (int i = 0; i < all.length(); i++)
        if (account.equals(all.getJSONObject(i).optString("email"))) {
          String since = all.getJSONObject(i).optString("lastScannedTo");
          if (!since.isEmpty()) scanFrom = LocalDate.parse(since).minusDays(7);
        }
    } catch (Exception ignored) {
    }
    authenticating = true;
    long epoch = sessionEpoch;
    com.google.android.gms.auth.api.identity.AuthorizationRequest.Builder request =
        com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
            .setRequestedScopes(
                Collections.singletonList(
                    new com.google.android.gms.common.api.Scope(GmailDiscovery.SCOPE)))
            .setOptOutIncludingGrantedScopes(true);
    if (!account.isEmpty()) request.setAccount(new android.accounts.Account(account, "com.google"));
    else
      request.setPrompt(
          com.google.android.gms.auth.api.identity.AuthorizationRequest.Prompt.SELECT_ACCOUNT);
    com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this)
        .authorize(request.build())
        .addOnSuccessListener(
            result -> {
              if (epoch != sessionEpoch) {
                authenticating = false;
                return;
              }
              if (result.hasResolution()) {
                try {
                  startIntentSenderForResult(
                      Objects.requireNonNull(result.getPendingIntent()).getIntentSender(),
                      GMAIL_AUTH,
                      null,
                      0,
                      0,
                      0);
                } catch (Exception ex) {
                  authenticating = false;
                  error(new IOException("Google consent could not be opened"));
                }
              } else {
                authenticating = false;
                authorizedMail(result.getAccessToken());
              }
            })
        .addOnFailureListener(
            ex -> {
              authenticating = false;
              if (unlocked)
                error(
                    new IOException(
                        "Gmail could not connect. Please try again. If it continues, the app's"
                            + " Google connection needs developer configuration. No mailbox was"
                            + " scanned."));
            });
  }

  private void authorizedMail(String token) {
    if (!unlocked || token == null) return;
    long epoch = sessionEpoch;
    boolean shouldScan = mailScanRequested;
    String expected = mailRequestAccount, displayCurrency = currency;
    LocalDate from = scanFrom, to = scanTo;
    Set<String> known = new HashSet<>();
    try {
      JSONArray evidence = ledger.data.getJSONArray("evidence");
      for (int i = 0; i < evidence.length(); i++)
        known.add(evidence.getJSONObject(i).getString("id"));
    } catch (Exception ex) {
      error(ex);
      return;
    }
    cancelDiscovery = false;
    setWorking(true, shouldScan ? "Finding financial emails…" : "Checking Gmail authorization…");
    if (shouldScan) body.addView(button("Cancel email discovery", () -> cancelDiscovery = true));
    worker.execute(
        () -> {
          try {
            GmailDiscovery.Api api = GmailDiscovery.authorized(token);
            String email = api.get("profile").getString("emailAddress");
            if (!expected.isEmpty() && !expected.equalsIgnoreCase(email))
              throw new IOException(
                  "Google returned a different account. Select the intended account again.");
            GmailDiscovery.Result result =
                shouldScan
                    ? GmailDiscovery.scan(
                        api,
                        from,
                        to,
                        ZoneId.systemDefault(),
                        known,
                        displayCurrency,
                        (seen, found) -> {},
                        () -> cancelDiscovery || epoch != sessionEpoch)
                    : null;
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (!unlocked || epoch != sessionEpoch) return;
                  mutate(
                      next -> {
                        JSONArray accounts = next.data.getJSONArray("mailAccounts");
                        JSONObject account = null;
                        for (int i = 0; i < accounts.length(); i++)
                          if (email.equals(accounts.getJSONObject(i).getString("email")))
                            account = accounts.getJSONObject(i);
                        if (account == null) {
                          account = new JSONObject().put("email", email);
                          accounts.put(account);
                        }
                        account.put(
                            "status",
                            result == null
                                ? "Authorized"
                                : result.truncated
                                    ? "Partial scan · run again to continue"
                                    : "Scan completed");
                        if (result != null) {
                          Set<String> existing = new HashSet<>();
                          JSONArray evidence = next.data.getJSONArray("evidence");
                          for (int i = 0; i < evidence.length(); i++)
                            existing.add(evidence.getJSONObject(i).getString("id"));
                          for (JSONObject item : result.observations)
                            if (existing.add(item.getString("id"))) evidence.put(item);
                          account.put("range", from + " — " + to);
                          if (!result.truncated)
                            account
                                .put("lastSuccess", Instant.now().toString())
                                .put("lastScannedTo", to.toString());
                        }
                      });
                  if (result != null)
                    alert()
                        .setTitle(
                            result.truncated
                                ? "Partial financial discovery"
                                : "Financial discovery complete")
                        .setMessage(
                            "One account scanned\n"
                                + result.examined
                                + " new messages examined\n"
                                + result.observations.size()
                                + " discoveries need review\n"
                                + result.known
                                + " known source IDs skipped\n"
                                + "No cash transactions were automatically added. Attachments"
                                + " require separate review.")
                        .setPositiveButton("Review", (d, w) -> navigate("Email"))
                        .show();
                });
          } catch (Exception ex) {
            runOnUiThread(
                () -> {
                  setWorking(false, "");
                  if (unlocked && epoch == sessionEpoch) {
                    if (!expected.isEmpty())
                      mutate(
                          next -> {
                            JSONArray accounts = next.data.getJSONArray("mailAccounts");
                            for (int i = 0; i < accounts.length(); i++)
                              if (expected.equals(accounts.getJSONObject(i).getString("email")))
                                accounts
                                    .getJSONObject(i)
                                    .put("status", "Scan interrupted · retry or reauthorize");
                          });
                    error(ex);
                  }
                });
          }
        });
  }

  private void disconnectMail(String email) {
    alert()
        .setTitle("Disconnect Gmail account?")
        .setMessage(
            "Google access will be revoked for this app/account. Imported financial evidence"
                + " remains in your encrypted ledger.")
        .setNegativeButton("Cancel", null)
        .setPositiveButton(
            "Disconnect",
            (d, w) -> {
              com.google.android.gms.auth.api.identity.RevokeAccessRequest request =
                  com.google.android.gms.auth.api.identity.RevokeAccessRequest.builder()
                      .setAccount(new android.accounts.Account(email, "com.google"))
                      .setScopes(
                          Collections.singletonList(
                              new com.google.android.gms.common.api.Scope(GmailDiscovery.SCOPE)))
                      .build();
              com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this)
                  .revokeAccess(request)
                  .addOnSuccessListener(
                      result -> {
                        if (unlocked)
                          mutate(
                              next -> {
                                JSONArray accounts = next.data.getJSONArray("mailAccounts");
                                for (int i = 0; i < accounts.length(); i++)
                                  if (email.equals(accounts.getJSONObject(i).getString("email"))) {
                                    accounts.remove(i);
                                    break;
                                  }
                              });
                      })
                  .addOnFailureListener(
                      ex ->
                          error(
                              new IOException(
                                  "Google could not revoke access. Retry online or remove access in"
                                      + " your Google account's connected-app settings.")));
            })
        .show();
  }

  private void reviewDiscovery(JSONObject item) {
    try {
      JSONObject draft = item.getJSONObject("draft");
      alert()
          .setTitle(draft.getString("kind"))
          .setMessage(
              item.getString("subject")
                  + "\n"
                  + item.getString("email")
                  + "\n\n"
                  + draft.getJSONArray("issues").join("\n")
                  + "\n\n"
                  + "This is evidence, not a settled bank entry. Confirm an actual payment before"
                  + " creating an expense.")
          .setNegativeButton("Later", null)
          .setNeutralButton(
              "Dismiss evidence",
              (d, w) ->
                  mutate(
                      next -> {
                        JSONArray all = next.data.getJSONArray("evidence");
                        for (int i = 0; i < all.length(); i++)
                          if (item.getString("id").equals(all.getJSONObject(i).getString("id")))
                            all.getJSONObject(i).put("status", "Dismissed");
                      }))
          .setPositiveButton(
              "Review payment",
              (d, w) -> {
                if (!"Receipt".equals(draft.optString("kind"))) {
                  alert()
                      .setMessage(
                          "Payslips, statements and unpaid invoices require document-specific"
                              + " reconciliation. No cash entry was created.")
                      .setPositiveButton("OK", null)
                      .show();
                  return;
                }
                try {
                  captureDraft =
                      new JSONObject(draft.toString()).put("sourceId", item.getString("id"));
                  if (!currency.equals(draft.getString("currency"))) {
                    error(
                        new IOException(
                            "Switch to "
                                + draft.getString("currency")
                                + " before adding this payment"));
                    captureDraft = null;
                    return;
                  }
                  newType = "Expense";
                  transactionForm(null);
                } catch (Exception ex) {
                  error(ex);
                }
              })
          .show();
    } catch (Exception ex) {
      error(ex);
    }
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
    java.util.List<BudgetNotifications.Alert> alerts =
        BudgetNotifications.plan(this, next, LocalDate.now(), LocalTime.now());
    repository.save(next);
    ledger = next;
    BudgetNotifications.post(this, alerts);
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

  private void manualAccountForm() {
    LinearLayout box = form();
    EditText name = input("Account name", "", false),
        opening = input("Opening balance", "", true),
        date = input("Opening balance immediately before date", LocalDate.now().toString(), false);
    Spinner kind = spinner(new String[] {"Bank", "Cash", "Savings", "Credit card"});
    kind.setSelection(
        Arrays.asList("Bank", "Cash", "Savings", "Credit card").indexOf(newAccountKind));
    newAccountKind = "Bank";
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
      final JSONObject initialDraft = captureDraft;
      captureDraft = null;
      List<JSONObject> accounts = currentAccounts();
      if (accounts.isEmpty()) {
        accountForm();
        return;
      }
      if (old == null) accounts.removeIf(a -> a.optBoolean("archived"));
      if (accounts.isEmpty())
        throw new IllegalArgumentException("Restore or create an active account first");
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
      if (old == null) {
        type.setSelection(Arrays.asList(Ledger.TYPES).indexOf(newType));
        String last = ledger.data.optString("lastAccount");
        for (int i = 0; i < accounts.size(); i++) {
          if (last.equals(accounts.get(i).optString("id"))) account.setSelection(i);
          if (newType.equals("Savings transfer")
              && "Savings".equals(accounts.get(i).optString("kind"))) destination.setSelection(i);
        }
        if (initialDraft != null) {
          amount.setText(
              initialDraft.isNull("total") ? "" : Money.decimal(initialDraft.optLong("total")));
          date.setText(initialDraft.optString("date"));
          merchant.setText(initialDraft.optString("merchant"));
        }
      }
      if (old != null) {
        for (int i = 0; i < accounts.size(); i++) {
          if (accounts.get(i).getString("id").equals(old.getString("account")))
            account.setSelection(i);
          if (accounts.get(i).getString("id").equals(old.optString("toAccount")))
            destination.setSelection(i);
        }
        type.setSelection(Arrays.asList(Ledger.TYPES).indexOf(old.getString("type")));
      }
      for (View view : new View[] {amount, merchant, account, category, date}) box.addView(view);
      LinearLayout advanced = column();
      advanced.addView(text("Transaction type", 13, muted));
      advanced.addView(type);
      advanced.addView(description);
      advanced.addView(text("Destination account (transfers only)", 13, muted));
      advanced.addView(destination);
      advanced.addView(text("Only same-currency internal transfers are supported.", 12, muted));
      advanced.setVisibility(old != null || !newType.equals("Expense") ? View.VISIBLE : View.GONE);
      box.addView(
          button(
              "More options · income, refund or transfer",
              () ->
                  advanced.setVisibility(
                      advanced.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE)));
      box.addView(advanced);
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
                    old == null
                        ? (initialDraft == null ? "" : initialDraft.optString("sourceId"))
                        : old.optString("sourceId"));
            if (old == null && ledger.hasSource(t.optString("sourceId")))
              throw new IllegalArgumentException(
                  "This financial source already exists in the ledger");
            next.data.put("lastAccount", t.getString("account"));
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
            if (initialDraft != null) {
              JSONArray evidence = next.data.getJSONArray("evidence");
              for (int e = 0; e < evidence.length(); e++)
                if (initialDraft
                    .optString("sourceId")
                    .equals(evidence.getJSONObject(e).getString("id")))
                  evidence
                      .getJSONObject(e)
                      .put("status", "Linked")
                      .put("transactionId", t.getString("id"));
            }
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
    if (request == GMAIL_AUTH) {
      authenticating = false;
      if (unlocked && SystemClock.elapsedRealtime() - authenticatedAt >= sessionLimit()) lock();
      if (result == RESULT_OK && unlocked)
        try {
          authorizedMail(
              com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this)
                  .getAuthorizationResultFromIntent(intent)
                  .getAccessToken());
        } catch (Exception ex) {
          error(new IOException("Google consent was not completed. No mailbox was scanned."));
        }
      return;
    }
    if (request == TAKE_RECEIPT) {
      picker = false;
      if (unlocked && SystemClock.elapsedRealtime() - authenticatedAt >= sessionLimit()) lock();
      if (result == RESULT_OK && cameraUri != null) {
        if (!unlocked) {
          deferredUri = cameraUri;
          deferredRequest = PICK_RECEIPT;
        } else scanImage(cameraUri);
      } else if (cameraFile != null) {
        cameraFile.delete();
        cameraFile = null;
        cameraUri = null;
      }
      return;
    }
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
    if (request == PICK_AI_FEED) {
      try {
        try {
          getContentResolver()
              .takePersistableUriPermission(
                  uri,
                  Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ex) {
          getContentResolver()
              .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        refreshAiFeed(uri, true);
      } catch (Exception ex) {
        error(
            new IOException(
                "This file provider cannot keep a connection. Choose the private report from Google"
                    + " Drive."));
      }
      return;
    }
    if (request == PICK_RECEIPT) {
      scanImage(uri);
      return;
    }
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
            long restoreEpoch = sessionEpoch;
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
                          if (!unlocked || restoreEpoch != sessionEpoch) return;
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
                                      if (!unlocked
                                          || busy
                                          || restoreEpoch != sessionEpoch
                                          || SystemClock.elapsedRealtime() - authenticatedAt
                                              >= sessionLimit())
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
