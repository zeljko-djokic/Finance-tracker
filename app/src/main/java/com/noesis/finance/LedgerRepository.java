package com.noesis.finance;

import android.content.Context;
import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import java.util.UUID;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

/** Encrypted snapshot store, not an unencrypted SQLite database. Single writer per process. */
public final class LedgerRepository {
  private final String alias;
  private final boolean authenticatedKey;
  private static final byte[] HEADER = "NOESIS-LOCAL-1\n".getBytes(StandardCharsets.US_ASCII);
  private final Context context;
  private final AtomicFile file;

  public LedgerRepository(Context context) {
    this(context, "noesis.finance.ledger.v1");
  }

  LedgerRepository(Context context, String alias) {
    this(context, alias, true);
  }

  // Only package-local tests can opt out; the public constructor always requires authentication.
  LedgerRepository(Context context, String alias, boolean authenticatedKey) {
    this.context = context;
    this.alias = alias;
    this.authenticatedKey = authenticatedKey;
    file = new AtomicFile(new File(context.getNoBackupFilesDir(), "ledger.enc"));
  }

  private boolean exists() {
    return file.getBaseFile().exists() || new File(file.getBaseFile().getPath() + ".bak").exists();
  }

  private SecretKey key(String id, boolean create) throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    String name = alias + "." + id;
    if (!ks.containsAlias(name)) {
      if (!create)
        throw new GeneralSecurityException("Encryption key unavailable; restore a portable backup");
      KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
      gen.init(
          new KeyGenParameterSpec.Builder(
                  name, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
              .setKeySize(256)
              .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
              .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
              .setUserAuthenticationRequired(authenticatedKey)
              .setUserAuthenticationValidityDurationSeconds(300)
              .build());
      gen.generateKey();
    }
    return (SecretKey) ks.getKey(name, null);
  }

  private byte[] read() throws IOException {
    try (InputStream in = file.openRead()) {
      return BackupCodec.readLimited(in);
    }
  }

  private String keyId(byte[] bytes) throws IOException {
    if (bytes.length < HEADER.length + 36 + 28
        || !Arrays.equals(HEADER, Arrays.copyOfRange(bytes, 0, HEADER.length)))
      throw new IOException("Encrypted ledger header invalid");
    String id = new String(bytes, HEADER.length, 36, StandardCharsets.US_ASCII);
    try {
      if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException();
    } catch (IllegalArgumentException ex) {
      throw new IOException("Invalid encryption key reference");
    }
    return id;
  }

  public synchronized Ledger load() throws Exception {
    if (!exists()) {
      // Refuse to overwrite legacy records. A separately reviewed migration is required.
      if (!context.getSharedPreferences("finance", Context.MODE_PRIVATE).getAll().isEmpty())
        throw new IOException(
            "Legacy unencrypted records detected. Preserve this installation; migration is required"
                + " before use.");
      return Ledger.empty();
    }
    byte[] bytes = read();
    String id = keyId(bytes);
    int offset = HEADER.length + 36;
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(
        Cipher.DECRYPT_MODE,
        key(id, false),
        new GCMParameterSpec(128, Arrays.copyOfRange(bytes, offset, offset + 12)));
    c.updateAAD(HEADER);
    c.updateAAD(id.getBytes(StandardCharsets.US_ASCII));
    byte[] plain = c.doFinal(bytes, offset + 12, bytes.length - offset - 12);
    try {
      return new Ledger(new JSONObject(new String(plain, StandardCharsets.UTF_8)));
    } finally {
      Arrays.fill(plain, (byte) 0);
    }
  }

  public synchronized void save(Ledger ledger) throws Exception {
    write(ledger, false);
  }

  /**
   * Explicitly confirmed portable restore creates a fresh key without requiring the lost old key.
   */
  public synchronized void restore(Ledger ledger) throws Exception {
    write(ledger, true);
  }

  private void write(Ledger ledger, boolean restore) throws Exception {
    ledger.validate();
    byte[] plain = ledger.data.toString().getBytes(StandardCharsets.UTF_8);
    if (plain.length > BackupCodec.MAX_BYTES)
      throw new IOException("Ledger exceeds snapshot limit");
    boolean fresh = restore || !exists();
    String id = fresh ? UUID.randomUUID().toString() : keyId(read());
    byte[] encrypted;
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key(id, fresh));
    c.updateAAD(HEADER);
    c.updateAAD(id.getBytes(StandardCharsets.US_ASCII));
    try {
      encrypted = c.doFinal(plain);
    } finally {
      Arrays.fill(plain, (byte) 0);
    }
    FileOutputStream stream = null;
    try {
      stream = file.startWrite();
      stream.write(HEADER);
      stream.write(id.getBytes(StandardCharsets.US_ASCII));
      stream.write(c.getIV());
      stream.write(encrypted);
      stream.getFD().sync();
      file.finishWrite(stream);
      MessageDigest expected = MessageDigest.getInstance("SHA-256");
      expected.update(HEADER);
      expected.update(id.getBytes(StandardCharsets.US_ASCII));
      expected.update(c.getIV());
      expected.update(encrypted);
      if (!MessageDigest.isEqual(
          expected.digest(), MessageDigest.getInstance("SHA-256").digest(read())))
        throw new IOException("Saved ledger verification failed");
    } catch (Exception ex) {
      if (stream != null) file.failWrite(stream);
      throw ex;
    }
  }

  @android.annotation.SuppressLint(
      "ApplySharedPref") // Synchronous result is required before reporting deletion.
  public synchronized void delete() throws Exception {
    file.delete();
    if (exists()) throw new IOException("Deletion failed");
    if (!context.getSharedPreferences("finance", Context.MODE_PRIVATE).edit().clear().commit())
      throw new IOException("Legacy data deletion failed");
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    java.util.Enumeration<String> aliases = ks.aliases();
    java.util.List<String> remove = new java.util.ArrayList<>();
    while (aliases.hasMoreElements()) {
      String name = aliases.nextElement();
      if (name.startsWith(alias + ".")) remove.add(name);
    }
    for (String name : remove) ks.deleteEntry(name);
  }
}
