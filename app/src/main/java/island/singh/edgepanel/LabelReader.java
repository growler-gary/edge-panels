package island.singh.edgepanel;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Reads a label photo on the phone. The picture is not uploaded.
 * ML Kit's Latin model is packaged with the app so this works offline.
 */
public final class LabelReader {
    public interface Callback {
        void onText(String text, String error);
    }

    private LabelReader() {}

    public static void read(Bitmap bitmap, Callback cb) {
        if (bitmap == null) {
            deliver(cb, "", "Could not open that photo.");
            return;
        }
        try {
            InputImage image = InputImage.fromBitmap(bitmap, 0);
            TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            recognizer.process(image)
                    .addOnSuccessListener(result -> {
                        String text = result == null ? "" : result.getText();
                        recognizer.close();
                        if (text == null || text.trim().isEmpty()) {
                            deliver(cb, "", "No words were found. Type the label details.");
                        } else {
                            deliver(cb, text, null);
                        }
                    })
                    .addOnFailureListener(e -> {
                        recognizer.close();
                        deliver(cb, "", "Could not read the label on this phone. Type the details instead.");
                    });
        } catch (Throwable t) {
            deliver(cb, "", "Could not read the label on this phone. Type the details instead.");
        }
    }

    public static File copyUri(Context c, Uri uri) {
        if (uri == null) return null;
        File dest = MedStore.newInbox(c);
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(dest)) {
            if (in == null) return null;
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return dest;
        } catch (Exception e) {
            dest.delete();
            return null;
        }
    }

    public static Bitmap decode(File file) {
        if (file == null || !file.exists()) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int sample = 1;
        int max = 1600;
        while (bounds.outWidth / sample > max || bounds.outHeight / sample > max) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        if (bitmap == null) return null;
        int degrees = 0;
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            int ori = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (ori == ExifInterface.ORIENTATION_ROTATE_90) degrees = 90;
            else if (ori == ExifInterface.ORIENTATION_ROTATE_180) degrees = 180;
            else if (ori == ExifInterface.ORIENTATION_ROTATE_270) degrees = 270;
        } catch (Exception ignored) {
        }
        if (degrees == 0) return bitmap;
        Matrix matrix = new Matrix();
        matrix.postRotate(degrees);
        Bitmap turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (turned != bitmap) bitmap.recycle();
        return turned;
    }

    private static void deliver(Callback cb, String text, String error) {
        if (cb == null) return;
        new Handler(Looper.getMainLooper()).post(() -> cb.onText(text == null ? "" : text, error));
    }
}
