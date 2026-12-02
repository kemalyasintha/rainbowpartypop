package ca.rainbowcheeks.designs;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.view.WindowManager;
import android.net.Uri;
import android.graphics.Bitmap;
import android.util.Base64;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final String PAGE = "file:///android_asset/index.html";
    private static final String REQUESTS = "requests";
    private static final int PICK_PHOTO = 1;
    private final ExecutorService photoWorker = Executors.newSingleThreadExecutor();
    private WebView page;
    private DesignCatalog catalog;
    private DesignAdmin designAdmin;
    private RequestStore requestStore;
    private LiveViewer liveViewer;
    private boolean pickerOpen;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF32214F);
        getWindow().setNavigationBarColor(0xFF32214F);
        page = new WebView(this);
        page.getSettings().setJavaScriptEnabled(true);
        page.getSettings().setAllowFileAccess(false);
        page.getSettings().setAllowContentAccess(false);
        page.getSettings().setBlockNetworkLoads(true);
        page.setWebChromeClient(new WebChromeClient());
        page.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return true;
            }
        });
        requestStore = new RequestStore(getSharedPreferences("party", MODE_PRIVATE));
        page.addJavascriptInterface(requestStore, "Party");
        catalog = new DesignCatalog(getApplicationContext());
        designAdmin = new DesignAdmin(new AdminAccess(getSharedPreferences("admin", MODE_PRIVATE)));
        page.addJavascriptInterface(designAdmin, "Designs");
        setContentView(page);
        page.loadUrl(PAGE);
    }

    @Override
    public void onBackPressed() {
        page.evaluateJavascript("goBack()", handled -> {
            if (!"true".equals(handled)) finish();
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!pickerOpen) {
            designAdmin.lock();
            page.evaluateJavascript("if (window.adminLocked) adminLocked()", null);
        }
    }

    @Override
    protected void onDestroy() {
        designAdmin.lock();
        stopViewer();
        page.removeJavascriptInterface("Designs");
        page.removeJavascriptInterface("Party");
        page.destroy();
        photoWorker.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_PHOTO) return;
        pickerOpen = false;
        long ticket = designAdmin.photoTicket();
        Uri uri = data == null ? null : data.getData();
        if (result != RESULT_OK || uri == null) {
            finishPhoto(ticket, null, "");
            return;
        }
        photoWorker.execute(() -> {
            try {
                byte[] photo = PhotoReader.read(getContentResolver(), uri);
                runOnUiThread(() -> finishPhoto(ticket, photo, ""));
            } catch (IOException | RuntimeException exception) {
                runOnUiThread(() -> finishPhoto(ticket, null, "Could not open that photo. Choose another image."));
            }
        });
    }

    private void finishPhoto(long ticket, byte[] photo, String error) {
        if (isDestroyed() || !designAdmin.finishPhoto(ticket, photo)) return;
        String url = photo == null ? "" : DesignCatalog.photoUrl(photo);
        page.evaluateJavascript("photoPicked(" + JSONObject.quote(url) + ", "
                + JSONObject.quote(error) + ")", null);
    }

    private InetAddress wifiAddress() {
        ConnectivityManager connectivity = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        for (Network network : connectivity.getAllNetworks()) {
            NetworkCapabilities capabilities = connectivity.getNetworkCapabilities(network);
            if (capabilities == null || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            LinkProperties properties = connectivity.getLinkProperties(network);
            if (properties == null) continue;
            for (LinkAddress link : properties.getLinkAddresses()) {
                InetAddress address = link.getAddress();
                if (address instanceof Inet4Address && address.isSiteLocalAddress()) return address;
            }
        }
        return null;
    }

    private synchronized String startViewer() throws IOException {
        if (liveViewer != null) return liveViewer.link();
        InetAddress address = wifiAddress();
        if (address == null) throw new IOException("Connect the tablet to trusted Wi-Fi and try again.");
        try (InputStream input = getAssets().open("live.html")) {
            ByteArrayOutputStream contents = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) contents.write(buffer, 0, count);
            liveViewer = new LiveViewer(address, contents.toByteArray(), requestStore::list);
        } catch (IOException exception) {
            throw new IOException("Could not start the live viewer. Try again.", exception);
        }
        runOnUiThread(() -> getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
        return liveViewer.link();
    }

    private synchronized void stopViewer() {
        if (liveViewer == null) return;
        liveViewer.close();
        liveViewer = null;
        runOnUiThread(() -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
    }

    private synchronized String viewerLink() {
        return liveViewer == null ? "" : liveViewer.link();
    }

    public final class DesignAdmin {
        private final AdminAccess access;
        private byte[] pendingPhoto;
        private long photoTicket;
        private boolean photoBusy;

        DesignAdmin(AdminAccess access) {
            this.access = access;
        }

        @JavascriptInterface
        public String list() {
            try {
                return catalog.list();
            } catch (RuntimeException exception) {
                return "";
            }
        }

        @JavascriptInterface
        public String photo(long id) {
            try {
                return catalog.photo(id);
            } catch (RuntimeException exception) {
                return "";
            }
        }

        @JavascriptInterface
        public synchronized String liveLink() {
            return access.isUnlocked() ? viewerLink() : "";
        }

        @JavascriptInterface
        public synchronized String startLive() {
            if (!access.isUnlocked()) return "Unlock Admin first.";
            try {
                return startViewer();
            } catch (IOException exception) {
                return exception.getMessage();
            }
        }

        @JavascriptInterface
        public synchronized void stopLive() {
            if (access.isUnlocked()) stopViewer();
        }

        @JavascriptInterface
        public synchronized String liveQr() {
            String link = liveLink();
            if (link.isEmpty()) return "";
            int size = 256;
            try {
                BitMatrix matrix = new QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, size, size);
                int[] pixels = new int[size * size];
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        pixels[y * size + x] = matrix.get(x, y) ? 0xff000000 : 0xffffffff;
                    }
                }
                Bitmap graphic = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
                try {
                    ByteArrayOutputStream contents = new ByteArrayOutputStream();
                    if (!graphic.compress(Bitmap.CompressFormat.PNG, 100, contents)) return "";
                    return "data:image/png;base64," + Base64.encodeToString(contents.toByteArray(), Base64.NO_WRAP);
                } finally {
                    graphic.recycle();
                }
            } catch (WriterException exception) {
                return "";
            }
        }

        @JavascriptInterface
        public synchronized boolean copyLiveLink() {
            String link = liveLink();
            if (link.isEmpty()) return false;
            runOnUiThread(() -> {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("Rainbow Cheeks live link", link));
            });
            return true;
        }

        @JavascriptInterface
        public synchronized boolean hasPin() {
            return access.hasPin();
        }

        @JavascriptInterface
        public synchronized String unlock(String pin) {
            return access.unlock(pin);
        }

        @JavascriptInterface
        public synchronized void lock() {
            access.lock();
            discardPhoto();
        }

        @JavascriptInterface
        public synchronized void discardPhoto() {
            photoTicket++;
            pendingPhoto = null;
            photoBusy = false;
        }

        @JavascriptInterface
        public synchronized boolean pickPhoto() {
            if (!access.isUnlocked() || photoBusy) return false;
            photoBusy = true;
            long ticket = ++photoTicket;
            runOnUiThread(() -> {
                if (isDestroyed() || ticket != photoTicket()) return;
                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                try {
                    pickerOpen = true;
                    startActivityForResult(picker, PICK_PHOTO);
                } catch (ActivityNotFoundException exception) {
                    pickerOpen = false;
                    MainActivity.this.finishPhoto(ticket, null, "No photo picker is available on this tablet.");
                }
            });
            return true;
        }

        synchronized long photoTicket() {
            return photoTicket;
        }

        synchronized boolean finishPhoto(long ticket, byte[] photo) {
            if (!access.isUnlocked() || photoTicket != ticket || !photoBusy) return false;
            photoBusy = false;
            if (photo != null) pendingPhoto = photo;
            return true;
        }

        @JavascriptInterface
        public synchronized boolean save(long id, String name, String category) {
            String title = name.trim();
            if (!access.isUnlocked() || photoBusy || id < 0 || title.isEmpty() || title.length() > 80
                    || (!DesignCatalog.FACE_PAINTING.equals(category) && !DesignCatalog.BALLOONS.equals(category))) {
                return false;
            }
            try {
                if (!catalog.save(id, title, category, pendingPhoto)) return false;
                discardPhoto();
                return true;
            } catch (RuntimeException exception) {
                return false;
            }
        }

        @JavascriptInterface
        public synchronized boolean delete(long id) {
            if (!access.isUnlocked() || id <= 0) return false;
            try {
                return catalog.delete(id);
            } catch (RuntimeException exception) {
                return false;
            }
        }
    }

    public static final class RequestStore {
        private final SharedPreferences preferences;

        RequestStore(SharedPreferences preferences) {
            this.preferences = preferences;
        }

        @JavascriptInterface
        public synchronized String list() {
            return preferences.getString(REQUESTS, "[]");
        }

        @JavascriptInterface
        public synchronized boolean save(String name, String design, String category) {
            if (name.trim().isEmpty() || name.length() > 40 || design.isEmpty()
                    || (!"Face painting".equals(category) && !"Balloons".equals(category))) {
                return false;
            }
            try {
                JSONArray requests = new JSONArray(list());
                JSONObject request = new JSONObject();
                request.put("name", name.trim());
                request.put("design", design);
                request.put("category", category);
                requests.put(request);
                return preferences.edit().putString(REQUESTS, requests.toString()).commit();
            } catch (JSONException exception) {
                return false;
            }
        }

        @JavascriptInterface
        public synchronized boolean clear() {
            return preferences.edit().remove(REQUESTS).commit();
        }
    }
}
