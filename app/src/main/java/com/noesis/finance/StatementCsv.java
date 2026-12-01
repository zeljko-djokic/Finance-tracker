package com.noesis.finance;

import java.io.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import org.json.*;

/**
 * Deliberately strict reusable profile: source_id,date,type,amount,merchant,description,category.
 */
public final class StatementCsv {
  public static final String HEADER = "source_id,date,type,amount,merchant,description,category";

  public static final class Result {
    public final List<JSONObject> rows = new ArrayList<>();
    public int repeats, possibleDuplicates;
  }

  public static Result parse(String text, Ledger ledger, String accountId) throws Exception {
    if (text.length() > 2_000_000) throw new IOException("CSV too large");
    List<List<String>> lines = rows(text.replace("\ufeff", ""));
    if (lines.isEmpty() || !String.join(",", lines.get(0)).equals(HEADER))
      throw new IOException("Expected profile: " + HEADER);
    Result result = new Result();
    Map<String, String> batch = new HashMap<>();
    Ledger check = ledger.copy();
    for (int i = 1; i < lines.size(); i++) {
      List<String> row = lines.get(i);
      if (row.size() == 1 && row.get(0).trim().isEmpty()) continue;
      if (row.size() != 7 || row.get(0).trim().isEmpty())
        throw new IOException("Row " + (i + 1) + ": seven columns and stable source ID required");
      String source = "csv:" + accountId + ":" + row.get(0).trim();
      String fingerprint =
          Base64.getEncoder()
              .encodeToString(
                  java.security.MessageDigest.getInstance("SHA-256")
                      .digest(
                          new JSONArray(row)
                              .toString()
                              .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
      String known = batch.get(source);
      for (int j = 0; j < ledger.transactions().length(); j++) {
        JSONObject prior = ledger.transactions().getJSONObject(j);
        if (source.equals(prior.optString("sourceId")))
          known = prior.optString("sourceFingerprint");
      }
      if (known != null) {
        if (!known.equals(fingerprint))
          throw new IOException(
              "Row "
                  + (i + 1)
                  + ": source ID reused with different contents; review the statement");
        result.repeats++;
        continue;
      }
      batch.put(source, fingerprint);
      String type = row.get(2);
      if (!Arrays.asList("Income", "Expense", "Refund", "Reimbursement").contains(type))
        throw new IOException("Row " + (i + 1) + ": unsupported type");
      LocalDate day;
      try {
        day = LocalDate.parse(row.get(1));
      } catch (DateTimeParseException ex) {
        String s = row.get(1).replaceAll("\\.$", "");
        day =
            LocalDate.parse(
                s, DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT));
      }
      String category = row.get(6).isEmpty() ? ledger.category(row.get(4)) : row.get(6);
      JSONObject t =
          ledger.transaction(
              accountId,
              type,
              Money.parse(row.get(3)),
              day.toString(),
              row.get(4),
              row.get(5),
              category,
              "",
              source);
      t.put("sourceFingerprint", fingerprint);
      if (check.similar(t)) result.possibleDuplicates++;
      check.transactions().put(t);
      result.rows.add(t);
      if (result.rows.size() > 5000) throw new IOException("Import limited to 5,000 rows");
    }
    check.validate();
    return result;
  }

  private static boolean similarBatch(List<JSONObject> rows, JSONObject t) throws JSONException {
    for (JSONObject old : rows)
      if (old.getLong("amount") == t.getLong("amount")
          && old.getString("date").equals(t.getString("date"))
          && Ledger.normalize(old.getString("merchant"))
              .equals(Ledger.normalize(t.getString("merchant")))) return true;
    return false;
  }

  static List<List<String>> rows(String text) throws IOException {
    List<List<String>> out = new ArrayList<>();
    List<String> row = new ArrayList<>();
    StringBuilder value = new StringBuilder();
    boolean quoted = false, closed = false;
    for (int i = 0; i < text.length(); i++) {
      char ch = text.charAt(i);
      if (quoted) {
        if (ch == '"') {
          if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
            value.append('"');
            i++;
          } else {
            quoted = false;
            closed = true;
          }
        } else value.append(ch);
      } else if (ch == '"') {
        if (value.length() != 0 || closed) throw new IOException("Malformed CSV quote");
        quoted = true;
      } else if (ch == ',' || ch == '\n' || ch == '\r') {
        row.add(value.toString());
        value.setLength(0);
        closed = false;
        if (ch != ',') {
          out.add(row);
          row = new ArrayList<>();
          if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
        }
      } else {
        if (closed) throw new IOException("Unexpected text after quote");
        value.append(ch);
      }
    }
    if (quoted) throw new IOException("Unclosed CSV quote");
    if (value.length() > 0 || !row.isEmpty() || closed) {
      row.add(value.toString());
      out.add(row);
    }
    return out;
  }
}
