package fr.animadex.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.ExifInterface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import fr.animadex.app.core.ArtifactLink;
import fr.animadex.app.core.Bridge;
import fr.animadex.app.core.Dates;
import fr.animadex.app.core.HttpTransport;
import fr.animadex.app.core.Navigation;
import fr.animadex.app.core.Origins;
import fr.animadex.app.core.PhotoStore;
import fr.animadex.app.core.Versions;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/* Animadex app (code and releases: github.com/damienburglin-cyber/Animadex-app), on the model of Echo-app.
   The Animadex artifact full screen, with the AnimadexAppMsg bridge (docs/bridge.md of the Animadex project) for the
   network the artifact does not have. Without network, the shell's own screen takes photos and keeps them until the
   page takes them back (D-40). Updates come from this repo's releases. */
public class MainActivity extends Activity {
    /** The Animadex artifact (D-39), given at build time (-PartifactUrl) once the owner has published it. Empty, or
        not a claude.ai artifact link: waiting screen (BR-1). */
    static final String ARTIFACT = ArtifactLink.valid(BuildConfig.ARTIFACT_URL);
    static String VERSION = "0";
    private static final String RELEASES = "https://api.github.com/repos/damienburglin-cyber/Animadex-app/releases/latest";
    private static final String SHELL = "https://appassets.androidplatform.net/assets/shell.html";
    private static final int PAGE_FILE = 7, PAGE_SHOT = 8, OFFLINE_SHOT = 9, OFFLINE_PICK = 10;
    private static final int PERM_PAGE_CAMERA = 20, PERM_OFFLINE_CAMERA = 21, PERM_LOCATION = 22;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newCachedThreadPool();
    private ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback netCallback;
    private PhotoStore photos;
    private Bridge bridge;
    private WebView page, shell;
    private boolean oldWebView, loadFailed;

    /* What the shell page shows (shell.html show()): its screen, and over it at most one sheet. */
    private String screen = "none";
    private boolean unreachable, shellReady;
    private int count;
    private JSONObject kept, sheet;
    private String keptKey;

    /* The camera or the photo picker is open, or a photo is being kept: no reload under her feet (BR-18). */
    private boolean busy, keeping;
    private ValueCallback<Uri[]> pageFiles;
    private File shot;
    private final List<Object[]> geoWaiting = new ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try { VERSION = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        connectivity = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        photos = new PhotoStore(new File(getFilesDir(), "kept"));
        bridge = new Bridge(VERSION, new HttpTransport(), this::online, photos, work);
        if (state != null && state.getString("shot") != null) shot = new File(state.getString("shot"));
        cleanShots();

        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(getColor(R.color.aube_bg));
        page = newPage();
        shell = newShell();
        root.addView(page);
        root.addView(shell);
        setContentView(root);
        watchNetwork();

        oldWebView = !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER);
        if (oldWebView) {
            show("webview");                 // without the bridge the page reaches no service (BR-28)
        } else if (ARTIFACT.isEmpty()) {
            show("lien-vide");               // BR-1: no page at all, with or without network
        } else {
            WebViewCompat.addWebMessageListener(page, "AnimadexAppMsg", Collections.singleton(Origins.ARTIFACT_RULE),
                (view, message, origin, isMainFrame, reply) -> bridge.handle(String.valueOf(origin), message.getData(),
                    json -> ui.post(() -> { try { reply.postMessage(json); } catch (Exception ignored) { } })));
            if (state == null || page.restoreState(state) == null) load();
        }
        lastCheck = SystemClock.elapsedRealtime();
        checkUpdate();                       // also on the waiting screen: that is how the link arrives (BR-15)
    }

    /* ---------- The artifact page ---------- */

    private WebView newPage() {
        WebView w = new WebView(this);
        w.setBackgroundColor(getColor(R.color.aube_bg));
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false);
        s.setUserAgentString(s.getUserAgentString() + " AnimadexApp/" + VERSION);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        w.setWebViewClient(new WebViewClient() {
            /* BR-38: the main frame stays on claude.ai; any other link opens in the phone's browser. */
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (!r.isForMainFrame() || Navigation.staysInApp(r.getUrl().toString())) return false;
                openOutside(r.getUrl());
                return true;
            }

            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) { loadFailed = false; }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) pageUnavailable();
            }

            @Override
            public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse res) {
                if (r.isForMainFrame() && res.getStatusCode() >= 500) pageUnavailable();
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (loadFailed || "offline".equals(screen) && !Navigation.staysInApp(url)) return;
                if ("offline".equals(screen)) { kept = null; show("none"); }
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            /* BR-11: capture="environment" opens the back camera, otherwise the phone's photo picker. */
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (pageFiles != null) pageFiles.onReceiveValue(null);
                pageFiles = cb;
                if (params.isCaptureEnabled()) {
                    if (granted(Manifest.permission.CAMERA)) startCamera(PAGE_SHOT);
                    else requestPermissions(new String[] { Manifest.permission.CAMERA }, PERM_PAGE_CAMERA);
                    return true;
                }
                try {
                    busy = true;
                    startActivityForResult(params.createIntent(), PAGE_FILE);
                } catch (Exception e) {
                    busy = false;
                    pageFiles = null;
                    return false;
                }
                return true;
            }

            /* BR-13: Android's location permission at first use; refused, the page gets a refusal and no message. */
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (!Origins.isArtifact(origin) && !Navigation.staysInApp(origin)) { cb.invoke(origin, false, false); return; }
                if (located()) { cb.invoke(origin, true, false); return; }
                geoWaiting.add(new Object[] { origin, cb });
                if (geoWaiting.size() == 1)
                    requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, PERM_LOCATION);
            }
        });
        return w;
    }

    private void load() {
        if (ARTIFACT.isEmpty() || oldWebView) return;
        if (!online()) { showOffline(false); return; }
        loadFailed = false;
        page.loadUrl(ARTIFACT);
    }

    /* BR-18: the page cannot load. No network: the offline photo screen; network but no claude.ai: its other text. */
    private void pageUnavailable() {
        loadFailed = true;
        showOffline(online());
    }

    /* Back with network, out of the camera: the page loads by itself, no gesture (BR-18). */
    private void maybeReload() {
        if ("offline".equals(screen) && !busy && !keeping && online()) load();
    }

    private void openOutside(Uri u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)); } catch (Exception ignored) { }
    }

    /* ---------- The shell's own screens (assets/shell.html, the validated mockup) ---------- */

    private WebView newShell() {
        WebView w = new WebView(this);
        w.setBackgroundColor(Color.TRANSPARENT);
        w.setVisibility(View.INVISIBLE);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return assets.shouldInterceptRequest(r.getUrl());
            }

            /* The shell page never navigates: it only ever shows the APK's own shell.html. */
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }

            @Override
            public void onPageFinished(WebView v, String url) {
                shellReady = true;
                render();
            }
        });
        /* Only this WebView, which loads nothing but shell.html, has this object; the artifact never sees it. */
        w.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void postMessage(String json) { ui.post(() -> onShellAct(json)); }
        }, "AnimadexShell");
        w.loadUrl(SHELL);
        return w;
    }

    private void show(String s) {
        screen = s;
        render();
    }

    private void showOffline(boolean claudeDown) {
        unreachable = claudeDown;
        screen = "offline";
        refreshCount();
        render();
    }

    private void refreshCount() {
        work.execute(() -> {
            int n = photos.list().size();
            ui.post(() -> { count = n; render(); });
        });
    }

    private void render() {
        boolean visible = !"none".equals(screen) || sheet != null;
        shell.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        if (visible) shell.requestFocus(); else page.requestFocus();
        if (!shellReady) return;
        JSONObject s = new JSONObject();
        try {
            s.put("screen", screen).put("theme", night() ? "sombre" : "clair").put("count", count).put("unreachable", unreachable);
            if (kept != null) s.put("kept", kept);
            if (sheet != null) s.put("sheet", sheet);
        } catch (Exception ignored) { }
        shell.evaluateJavascript("show(" + s + ")", null);
    }

    private boolean night() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void onShellAct(String json) {
        String act = "";
        try { act = new JSONObject(json).optString("act"); } catch (Exception ignored) { }
        switch (act) {
            case "camera": offlineCamera(); break;
            case "gallery": offlineGallery(); break;
            case "retry": load(); break;
            case "settings":
                sheet = null;
                render();
                try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))); } catch (Exception ignored) { }
                break;
            case "install": {
                Versions.Offer o = offered;
                sheet = null;
                render();
                if (o != null) install(o);
                break;
            }
            case "dismiss":
            case "later":
                sheet = null;
                render();
                break;
            default:
        }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        render();                            // dark mode switched: the shell follows (rotation reloads nothing, BR-21)
    }

    /* ---------- Offline photo mode (D-40, BR-30 to BR-35) ---------- */

    private void offlineCamera() {
        if (busy) return;
        if (granted(Manifest.permission.CAMERA)) { startCamera(OFFLINE_SHOT); return; }
        // First use: the camera, and the location that dates and places the photo (refused: kept without position).
        requestPermissions(new String[] { Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION }, PERM_OFFLINE_CAMERA);
    }

    private void offlineGallery() {
        if (busy) return;
        try {
            busy = true;
            startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), OFFLINE_PICK);
        } catch (Exception e) { busy = false; }
    }

    /* The back camera writes the full-resolution photo into a temporary file of the shell (BR-11). */
    private void startCamera(int request) {
        try {
            File dir = new File(getCacheDir(), "shots");
            dir.mkdirs();
            shot = new File(dir, "shot-" + System.currentTimeMillis() + ".jpg");
            Uri out = FileProvider.getUriForFile(this, getPackageName() + ".files", shot);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, out)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            busy = true;
            startActivityForResult(i, request);
        } catch (Exception e) {
            busy = false;
            if (request == PAGE_SHOT && pageFiles != null) { pageFiles.onReceiveValue(null); pageFiles = null; }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        busy = false;
        boolean took = res == RESULT_OK && shot != null && shot.length() > 0;
        switch (req) {
            case PAGE_FILE:
                if (pageFiles != null) pageFiles.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
                pageFiles = null;
                break;
            case PAGE_SHOT:
                if (pageFiles != null) pageFiles.onReceiveValue(took ? new Uri[] { FileProvider.getUriForFile(this, getPackageName() + ".files", shot) } : null);
                pageFiles = null;
                break;
            case OFFLINE_SHOT:
                if (took) keepShot(shot); else if (shot != null) shot.delete();
                break;
            case OFFLINE_PICK:
                if (res == RESULT_OK && data != null && data.getData() != null) keepPicked(data.getData());
                break;
            default:
        }
    }

    /* A photo from the camera: taken now, at the phone's position, found without delaying the confirmation (BR-31). */
    private void keepShot(File f) {
        final long now = System.currentTimeMillis();
        keeping = true;
        work.execute(() -> {
            PhotoStore.Kept k = null;
            try (InputStream in = new FileInputStream(f)) {
                k = photos.keep(in, "image/jpeg", Dates.iso(now, TimeZone.getDefault()), null, now);
            } catch (IOException ignored) { }
            String thumb = k == null || k.outcome == PhotoStore.Outcome.FULL ? null : thumbnail(() -> new FileInputStream(f));
            f.delete();
            final PhotoStore.Kept done = k;
            ui.post(() -> {
                keeping = false;
                showKept(done, thumb, now, false);
                if (done != null && done.outcome == PhotoStore.Outcome.KEPT) locate(done.key);
                maybeReload();
            });
        });
    }

    /* A photo from the gallery: date and position from its EXIF, otherwise the import date and no position (BR-31). */
    private void keepPicked(Uri u) {
        final long now = System.currentTimeMillis();
        keeping = true;
        work.execute(() -> {
            String takenAt = null;
            PhotoStore.Position pos = null;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                ExifInterface x = new ExifInterface(in);
                String when = x.getAttribute("DateTimeOriginal");
                if (when == null) when = x.getAttribute("DateTime");
                takenAt = Dates.fromExif(when, x.getAttribute("OffsetTimeOriginal"), TimeZone.getDefault());
                float[] ll = new float[2];
                if (x.getLatLong(ll)) pos = new PhotoStore.Position(ll[0], ll[1], null);
            } catch (Exception ignored) { }
            if (takenAt == null) takenAt = Dates.iso(now, TimeZone.getDefault());
            String type = getContentResolver().getType(u);
            PhotoStore.Kept k = null;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                if (in != null) k = photos.keep(in, type == null ? "image/jpeg" : type, takenAt, pos, now);
            } catch (Exception ignored) { }
            String thumb = k == null || k.outcome == PhotoStore.Outcome.FULL ? null : thumbnail(() -> getContentResolver().openInputStream(u));
            final PhotoStore.Kept done = k;
            final long when = parseIso(takenAt, now);
            final boolean placed = pos != null;
            ui.post(() -> {
                keeping = false;
                showKept(done, thumb, when, placed);
                maybeReload();
            });
        });
    }

    /* « Photo gardée » with its thumbnail, « Déjà gardée », or « Plus de place » (BR-31, BR-32, BR-35). */
    private void showKept(PhotoStore.Kept k, String thumb, long when, boolean placed) {
        if (k == null) return;               // the photo could not be read: nothing kept, nothing to say
        kept = new JSONObject();
        keptKey = k.key;
        try {
            kept.put("kind", k.outcome == PhotoStore.Outcome.FULL ? "full" : k.outcome == PhotoStore.Outcome.SAME ? "same" : "kept");
            if (thumb != null) kept.put("thumb", thumb);
            keptWhen = when;
            kept.put("line", line(when, placed));
        } catch (Exception ignored) { }
        refreshCount();
    }

    private long keptWhen;

    /* « aujourd’hui · 9:41 · position notée » (mockup), or « 12 nov. · 9:41 » for an older gallery photo. */
    private static String line(long when, boolean placed) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        b.setTimeInMillis(when);
        boolean today = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
        String day = today ? "aujourd’hui" : new SimpleDateFormat("d MMM", Locale.FRENCH).format(new Date(when));
        String hour = new SimpleDateFormat("H:mm", Locale.FRENCH).format(new Date(when));
        return day + " · " + hour + (placed ? " · position notée" : "");
    }

    private static long parseIso(String iso, long fallback) {
        try { return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(iso).getTime(); } catch (Exception e) { return fallback; }
    }

    /* The camera photo's position: the last known one if under 10 min old, otherwise a new one awaited 10 s at most. */
    private void locate(String key) {
        if (!located()) return;
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        long now = System.currentTimeMillis();
        Location best = null;
        try {
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && now - l.getTime() < 10 * 60 * 1000L && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException ignored) { }
        if (best != null) { savePosition(key, best); return; }
        final LocationListener[] listening = new LocationListener[1];
        final Runnable stop = () -> {
            if (listening[0] == null) return;
            try { lm.removeUpdates(listening[0]); } catch (Exception ignored) { }
            listening[0] = null;
        };
        listening[0] = new LocationListener() {
            @Override public void onLocationChanged(Location l) {
                if (listening[0] == null) return;
                stop.run();
                savePosition(key, l);
            }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
        };
        try {
            for (String p : new String[] { LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER })
                if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 0, 0, listening[0], Looper.getMainLooper());
        } catch (Exception e) {
            stop.run();
            return;
        }
        ui.postDelayed(stop, 10000);
    }

    private void savePosition(String key, Location l) {
        PhotoStore.Position p = new PhotoStore.Position(l.getLatitude(), l.getLongitude(), l.hasAccuracy() ? (double) l.getAccuracy() : null);
        work.execute(() -> { try { photos.setPosition(key, p); } catch (IOException ignored) { } });
        if (kept != null && key.equals(keptKey) && "kept".equals(kept.optString("kind"))) {
            try { kept.put("line", line(keptWhen, true)); } catch (Exception ignored) { }
            render();
        }
    }

    private interface Opener { InputStream open() throws IOException; }

    /* A small JPEG of the photo for « Photo gardée », upright, as a data URL. */
    private static String thumbnail(Opener open) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = open.open()) { BitmapFactory.decodeStream(in, null, bounds); }
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= 192 && bounds.outHeight / (sample * 2) >= 192) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap b;
            try (InputStream in = open.open()) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) return null;
            int turn = 0;
            try (InputStream in = open.open()) {
                int orientation = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                turn = orientation == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : orientation == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : orientation == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            } catch (Exception ignored) { }
            if (turn != 0) {
                Matrix m = new Matrix();
                m.postRotate(turn);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 75, out);
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /* Camera files the page or the shell did not take (app closed meanwhile), after a day. */
    private void cleanShots() {
        File[] old = new File(getCacheDir(), "shots").listFiles();
        if (old != null) for (File f : old)
            if (System.currentTimeMillis() - f.lastModified() > 24 * 3600 * 1000L && !f.equals(shot)) f.delete();
    }

    /* ---------- Permissions ---------- */

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean located() {
        return granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        boolean camera = granted(Manifest.permission.CAMERA);
        switch (req) {
            case PERM_PAGE_CAMERA:
                if (camera) { startCamera(PAGE_SHOT); break; }
                if (pageFiles != null) { pageFiles.onReceiveValue(null); pageFiles = null; }
                cameraRefused();
                break;
            case PERM_OFFLINE_CAMERA:
                if (camera) startCamera(OFFLINE_SHOT); else cameraRefused();
                break;
            case PERM_LOCATION: {
                boolean ok = located();
                for (Object[] w : geoWaiting) ((GeolocationPermissions.Callback) w[1]).invoke((String) w[0], ok, false);
                geoWaiting.clear();
                break;
            }
            default:
        }
    }

    /* BR-12: nothing is taken, the gallery stays usable. */
    private void cameraRefused() {
        if (sheet != null) return;
        sheet = new JSONObject();
        try { sheet.put("kind", "camera"); } catch (Exception ignored) { }
        render();
    }

    /* ---------- Network ---------- */

    private boolean online() {
        Network n = connectivity.getActiveNetwork();
        NetworkCapabilities c = n == null ? null : connectivity.getNetworkCapabilities(n);
        return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    /* BR-14: navigator.onLine and the online/offline events follow the phone's network. */
    private void watchNetwork() {
        netCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { ui.post(() -> networkChanged()); }
            @Override public void onLost(Network n) { ui.postDelayed(() -> networkChanged(), 300); }
        };
        try { connectivity.registerDefaultNetworkCallback(netCallback); } catch (Exception ignored) { }
        page.setNetworkAvailable(online());
    }

    private void networkChanged() {
        boolean on = online();
        page.setNetworkAvailable(on);
        if (on) maybeReload();
    }

    /* ---------- Updates: the latest release of the public Animadex-app repo (BR-15, BR-16, BR-27) ---------- */

    private long lastCheck = 0;
    private Versions.Offer offered, waitingInstall;

    private void checkUpdate() {
        if (!BuildConfig.UPDATES) return;    // the test APK (build type trial) never offers the signed release
        work.execute(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(RELEASES).openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "Animadex");
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                if (c.getResponseCode() != 200) return;
                Versions.Offer o = Versions.offer(new JSONObject(readAll(c.getInputStream())), VERSION);
                if (o != null) ui.post(() -> offerUpdate(o));
            } catch (Exception ignored) { }  // a failed check shows nothing
        });
    }

    private void offerUpdate(Versions.Offer o) {
        if (isFinishing() || sheet != null) return;     // one sheet at a time (BR-27)
        offered = o;
        sheet = new JSONObject();
        try { sheet.put("kind", "update").put("version", o.version).put("installed", VERSION).put("notes", o.notes); } catch (Exception ignored) { }
        render();
    }

    private void install(Versions.Offer o) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            waitingInstall = o;
            Toast.makeText(this, "Autorise Animadex à installer ses mises à jour, puis reviens.", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            return;
        }
        Toast.makeText(this, "Téléchargement d’Animadex " + o.version + "…", Toast.LENGTH_SHORT).show();
        work.execute(() -> {
            try {
                File dir = new File(getCacheDir(), "updates");
                dir.mkdirs();
                File f = new File(dir, "animadex.apk");
                HttpURLConnection c = (HttpURLConnection) new URL(o.apkUrl).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", "Animadex");
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
                Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                ui.post(() -> startActivity(i));
            } catch (Exception e) {
                ui.post(() -> Toast.makeText(this, "Le téléchargement a échoué. Réessaie plus tard.", Toast.LENGTH_LONG).show());
            }
        });
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    /* ---------- Lifecycle ---------- */

    @Override
    protected void onResume() {
        super.onResume();
        /* A refused update is offered again when she comes back, at most every 30 minutes, never twice at once. */
        if (SystemClock.elapsedRealtime() - lastCheck > 30 * 60 * 1000L && sheet == null) {
            lastCheck = SystemClock.elapsedRealtime();
            checkUpdate();
        }
        if (waitingInstall != null && (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls())) {
            Versions.Offer o = waitingInstall;
            waitingInstall = null;
            install(o);
        }
        maybeReload();
    }

    @Override
    public void onBackPressed() {
        if (sheet != null) { sheet = null; render(); return; }
        if ("none".equals(screen) && page.canGoBack()) page.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        page.saveState(out);
        if (shot != null) out.putString("shot", shot.getPath());
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();   // the claude.ai session survives closing the app (BR-22)
    }

    @Override
    protected void onDestroy() {
        try { connectivity.unregisterNetworkCallback(netCallback); } catch (Exception ignored) { }
        work.shutdown();
        super.onDestroy();
    }
}
