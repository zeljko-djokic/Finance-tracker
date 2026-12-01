package com.noesis.finance;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Portable authenticated encrypted backup. Header is authenticated as additional data. */
public final class BackupCodec {
  public static final int MAX_BYTES = 16 * 1024 * 1024;
  private static final byte[] HEADER = "NOESIS-BACKUP-1\n".getBytes(StandardCharsets.US_ASCII);
  private static final int ITERATIONS = 600_000;

  private BackupCodec() {}

  public static byte[] encrypt(byte[] plain, char[] password)
      throws GeneralSecurityException, IOException {
    if (plain.length > MAX_BYTES || password.length < 12)
      throw new IllegalArgumentException("Use at least 12 password characters");
    byte[] salt = new byte[16], iv = new byte[12];
    SecureRandom random = new SecureRandom();
    random.nextBytes(salt);
    random.nextBytes(iv);
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
    cipher.updateAAD(HEADER);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(HEADER);
    out.write(salt);
    out.write(iv);
    out.write(cipher.doFinal(plain));
    return out.toByteArray();
  }

  public static byte[] decrypt(byte[] bytes, char[] password) throws GeneralSecurityException {
    int start = HEADER.length;
    if (bytes.length < start + 44
        || bytes.length > MAX_BYTES + 128
        || !Arrays.equals(HEADER, Arrays.copyOfRange(bytes, 0, start)))
      throw new IllegalArgumentException("Invalid backup header or size");
    byte[] salt = Arrays.copyOfRange(bytes, start, start + 16),
        iv = Arrays.copyOfRange(bytes, start + 16, start + 28);
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
    cipher.updateAAD(HEADER);
    return cipher.doFinal(bytes, start + 28, bytes.length - start - 28);
  }

  private static SecretKey key(char[] password, byte[] salt) throws GeneralSecurityException {
    PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);
    byte[] bytes = null;
    try {
      bytes =
          SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
      return new SecretKeySpec(bytes, "AES");
    } finally {
      spec.clearPassword();
      if (bytes != null) Arrays.fill(bytes, (byte) 0);
    }
  }

  public static byte[] readLimited(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int n;
    while ((n = in.read(buffer)) != -1) {
      if (out.size() + n > MAX_BYTES + 128) throw new IOException("File too large");
      out.write(buffer, 0, n);
    }
    return out.toByteArray();
  }
}
