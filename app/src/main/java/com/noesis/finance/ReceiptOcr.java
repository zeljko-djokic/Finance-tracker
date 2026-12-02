package com.noesis.finance;

import android.graphics.*;
import androidx.exifinterface.media.ExifInterface;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.util.concurrent.TimeUnit;

/** Bundled Latin OCR, run on a worker thread. Financial image bytes stay on device. */
public final class ReceiptOcr {
  public static String recognize(byte[] bytes, int extraRotation) throws Exception {
    if (bytes.length > 10 * 1024 * 1024)
      throw new IOException("Use a receipt image smaller than 10 MiB");
    BitmapFactory.Options options = new BitmapFactory.Options();
    options.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    if (options.outWidth <= 0 || options.outHeight <= 0)
      throw new IOException("Unsupported or damaged image");
    options.inSampleSize = 1;
    while (options.outWidth / options.inSampleSize > 2400
        || options.outHeight / options.inSampleSize > 3200) options.inSampleSize *= 2;
    options.inJustDecodeBounds = false;
    Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    if (bitmap == null) throw new IOException("Image could not be decoded");
    int rotation = extraRotation;
    try {
      ExifInterface exif = new ExifInterface(new ByteArrayInputStream(bytes));
      int orientation =
          exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
      if (orientation == ExifInterface.ORIENTATION_ROTATE_90) rotation += 90;
      else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) rotation += 180;
      else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) rotation += 270;
    } catch (IOException ignored) {
    }
    TextRecognizer reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    com.google.android.gms.tasks.Task<Text> recognition =
        reader.process(InputImage.fromBitmap(bitmap, rotation % 360));
    try {
      return Tasks.await(recognition, 60, TimeUnit.SECONDS).getText();
    } finally {
      if (recognition.isComplete()) {
        reader.close();
        bitmap.recycle();
      } else
        recognition.addOnCompleteListener(
            done -> {
              reader.close();
              bitmap.recycle();
            });
    }
  }
}
