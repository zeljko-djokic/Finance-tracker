package com.noesis.finance;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.json.*;

/** Read-only, bounded Gmail discovery. Credentials stay in memory, never in the ledger or logs. */
public final class GmailDiscovery {
  public static final String SCOPE = "https://www.googleapis.com/auth/gmail.readonly";

  public interface Api {
    JSONObject get(String resource) throws Exception;
  }

  public interface Progress {
    void update(int messages, int discoveries);
  }

  public interface Cancelled {
    boolean get();
  }

  public static final class Result {
    public String email;
    public final List<JSONObject> observations = new ArrayList<>();
    public int examined, known;
    public boolean truncated;
  }

  public static Api authorized(String token) {
    if (token == null || token.isEmpty())
      throw new IllegalArgumentException("Authorization did not return an access token");
    return resource -> {
      URL url = new URL("https://gmail.googleapis.com/gmail/v1/users/me/" + resource);
      HttpURLConnection connection = (HttpURLConnection) url.openConnection();
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(20000);
      connection.setRequestProperty("Authorization", "Bearer " + token);
      connection.setRequestProperty("Accept", "application/json");
      try {
        int status = connection.getResponseCode();
        if (status == 401)
          throw new IOException("Gmail authorization expired. Reauthorize this account.");
        if (status == 403)
          throw new IOException(
              "Gmail access is unavailable. Check OAuth consent, test users, scopes and API"
                  + " enablement.");
        if (status == 429)
          throw new IOException(
              "Gmail rate limit reached. Retry later; the previous scan checkpoint is preserved.");
        if (status != 200)
          throw new IOException(
              "Gmail request failed (HTTP "
                  + status
                  + "). Retry without changing existing records.");
        try (InputStream in = connection.getInputStream()) {
          byte[] bytes = BackupCodec.readLimited(in);
          if (bytes.length > 2_000_000)
            throw new IOException("Financial message exceeds the supported size");
          return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        }
      } finally {
        connection.disconnect();
      }
    };
  }

  public static String query(LocalDate from, LocalDate to, ZoneId zone) {
    if (to.isBefore(from)) throw new IllegalArgumentException("End date must follow start");
    String terms =
        "{receipt invoice statement payslip payroll salary payment refund subscription izvod račun"
            + " racun faktura uplata isplata zarada plata pretplata transakcija računica фискални"
            + " рачун извод плата зарада уплата исплата претплата фактура} ";
    return terms
        + "after:"
        + from.atStartOfDay(zone).toEpochSecond()
        + " before:"
        + to.plusDays(1).atStartOfDay(zone).toEpochSecond();
  }

  public static Result scan(
      Api api,
      LocalDate from,
      LocalDate to,
      ZoneId zone,
      Set<String> known,
      String defaultCurrency,
      Progress progress,
      Cancelled cancelled)
      throws Exception {
    Result result = new Result();
    result.email = api.get("profile").getString("emailAddress");
    String next = "";
    String q = URLEncoder.encode(query(from, to, zone), "UTF-8");
    Set<String> seen = new HashSet<>();
    do {
      if (cancelled.get())
        throw new IOException(
            "Scan cancelled; existing records and the previous completed scan were preserved");
      JSONObject listing =
          api.get(
              "messages?maxResults=50&includeSpamTrash=false&q="
                  + q
                  + (next.isEmpty() ? "" : "&pageToken=" + URLEncoder.encode(next, "UTF-8")));
      JSONArray messages = listing.optJSONArray("messages");
      if (messages == null) break;
      for (int i = 0; i < messages.length(); i++) {
        if (cancelled.get())
          throw new IOException("Scan cancelled; no partial result was committed");
        String id = messages.getJSONObject(i).getString("id");
        if (!id.matches("[A-Za-z0-9_-]{1,200}"))
          throw new IOException("Invalid Gmail message identifier");
        String source = "gmail:" + result.email + ":" + id;
        if (known.contains(source) || !seen.add(source)) {
          result.known++;
          continue;
        }
        JSONObject message = api.get("messages/" + id + "?format=full");
        result.examined++;
        JSONObject payload = message.getJSONObject("payload");
        String subject = header(payload, "Subject"), sender = header(payload, "From");
        String text = body(payload, 0);
        String combined = subject + "\n" + text;
        LocalDate received =
            Instant.ofEpochMilli(Long.parseLong(message.getString("internalDate")))
                .atZone(zone)
                .toLocalDate();
        if (received.isBefore(from) || received.isAfter(to)) continue;
        ReceiptParser.Draft draft = ReceiptParser.parse(combined, defaultCurrency);
        JSONObject observation =
            new JSONObject()
                .put("id", source)
                .put("email", result.email)
                .put("messageId", id)
                .put("subject", subject.substring(0, Math.min(200, subject.length())))
                .put("sender", sender.substring(0, Math.min(200, sender.length())))
                .put("date", received.toString())
                .put("draft", draft.json())
                .put("status", "Review")
                .put("attachmentCount", attachments(payload, 0))
                .put("discoveredAt", Instant.now().toString());
        result.observations.add(observation);
        progress.update(result.examined, result.observations.size());
        if (result.examined >= 500) {
          result.truncated = true;
          break;
        }
      }
      next = listing.optString("nextPageToken");
      if (result.truncated) break;
    } while (!next.isEmpty());
    return result;
  }

  static String header(JSONObject payload, String name) {
    JSONArray headers = payload.optJSONArray("headers");
    if (headers != null)
      for (int i = 0; i < headers.length(); i++) {
        JSONObject h = headers.optJSONObject(i);
        if (h != null && name.equalsIgnoreCase(h.optString("name"))) return h.optString("value");
      }
    return "";
  }

  static String body(JSONObject payload, int depth) throws JSONException {
    if (depth > 12) return "";
    StringBuilder text = new StringBuilder();
    String mime = payload.optString("mimeType");
    JSONObject body = payload.optJSONObject("body");
    if ((mime.equals("text/plain") || mime.equals("text/html"))
        && body != null
        && body.has("data")) {
      try {
        String decoded =
            new String(
                Base64.getUrlDecoder().decode(body.getString("data")), StandardCharsets.UTF_8);
        if (mime.equals("text/html"))
          decoded =
              decoded
                  .replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", "")
                  .replaceAll("(?is)<br\\s*/?>|</p>", "\n")
                  .replaceAll("(?s)<[^>]+>", " ")
                  .replace("&nbsp;", " ")
                  .replace("&amp;", "&");
        text.append(decoded);
      } catch (IllegalArgumentException ignored) {
      }
    }
    JSONArray parts = payload.optJSONArray("parts");
    if (parts != null)
      for (int i = 0; i < parts.length(); i++) {
        text.append('\n').append(body(parts.getJSONObject(i), depth + 1));
        if (text.length() > 200_000)
          throw new IllegalArgumentException("Financial text exceeds processing limit");
      }
    return text.toString();
  }

  static int attachments(JSONObject payload, int depth) throws JSONException {
    if (depth > 12) return 0;
    int count = payload.optString("filename").isEmpty() ? 0 : 1;
    JSONArray parts = payload.optJSONArray("parts");
    if (parts != null)
      for (int i = 0; i < parts.length(); i++)
        count += attachments(parts.getJSONObject(i), depth + 1);
    return count;
  }
}
