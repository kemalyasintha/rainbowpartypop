package ca.rainbowcheeks.designs;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class PhotoReader {
    private static final int MAX_SIDE = 640;

    static byte[] read(ContentResolver resolver, Uri uri) throws IOException {
        Bitmap photo = Build.VERSION.SDK_INT >= 28
                ? decodeModern(resolver, uri) : decodeLegacy(resolver, uri);
        if (photo == null) throw new IOException("Could not decode photo");
        try {
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            if (!photo.compress(Bitmap.CompressFormat.JPEG, 86, result)) {
                throw new IOException("Could not encode photo");
            }
            return result.toByteArray();
        } finally {
            photo.recycle();
        }
    }

    private static Bitmap decodeModern(ContentResolver resolver, Uri uri) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            float scale = Math.min(1f, (float) MAX_SIDE / Math.max(width, height));
            decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    private static Bitmap decodeLegacy(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        int largestSide = Math.max(options.outWidth, options.outHeight);
        options.inSampleSize = 1;
        while (largestSide / options.inSampleSize > MAX_SIDE) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        try (InputStream input = resolver.openInputStream(uri)) {
            return BitmapFactory.decodeStream(input, null, options);
        }
    }
}
