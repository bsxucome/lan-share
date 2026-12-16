package cn.lanshare.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@SuppressWarnings("deprecation")
public final class MainActivity extends Activity {
    private static final int BLUE = Color.rgb(36, 77, 201);
    private static final int INK = Color.rgb(24, 34, 55);
    private static final int PAPER = Color.rgb(237, 242, 250);
    private static final int SOFT = Color.rgb(234, 240, 255);
    private static final int NAVY = Color.rgb(23, 47, 99);
    private static final int SKY = Color.rgb(209, 227, 255);
    private static final int CAMERA_REQUEST = 41;
    private static final int FILE_REQUEST = 42;
    private static final int STORAGE_REQUEST = 43;
    private static final Pattern LINK = Pattern.compile(
            "^http://((?:[0-9]{1,3}\\.){3}[0-9]{1,3}):([0-9]{1,5})(/s/[0-9a-f]{48})/?$");
    private static final Pattern FILE_ID = Pattern.compile("[0-9a-f]{32}");
    private static final Pattern UTF8_NAME = Pattern.compile("filename\\*=UTF-8''([^;]+)", Pattern.CASE_INSENSITIVE);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<String> downloadNames = new HashSet<>();
    private final List<String> pendingDownloads = new ArrayList<>();
    private WebView web;
    private Camera camera;
    private EditText addressField;
    private ValueCallback<Uri[]> chooser;
    private String connection;
    private String origin;
    private String lastLink = "";
    private long lastScan;
    private boolean scanning;
    private boolean scanBusy;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        showHome();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(PAPER);
        return layout;
    }

    private TextView text(String label, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextColor(INK);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String label, boolean primary, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(primary ? Color.WHITE : BLUE);
        button.setPadding(dp(13), 0, dp(13), 0);
        button.setMinHeight(dp(44));
        button.setMinimumWidth(0);
        button.setBackground(background(primary ? BLUE : SOFT, 10));
        button.setOnClickListener(action);
        return button;
    }

    private LinearLayout toolbar(String title, boolean back, boolean files) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(8), dp(16), dp(8));
        bar.setBackgroundColor(Color.WHITE);
        if (back) bar.addView(button("返回", false, view -> showHome()));
        TextView heading = text(title, 17, true);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        if (back) heading.setPadding(dp(10), 0, 0, 0);
        bar.addView(heading, new LinearLayout.LayoutParams(0, dp(46), 1));
        heading.setGravity(Gravity.CENTER_VERTICAL);
        if (files) bar.addView(button("下载记录", false, view -> showDownloads()));
        return bar;
    }

    private void showHome() {
        scanning = false;
        closeCamera();
        closeWeb();
        LinearLayout screen = column();
        screen.addView(toolbar("局域网分享", false, true));
        LinearLayout form = column();
        form.setPadding(dp(16), dp(16), dp(16), dp(24));
        LinearLayout connectCard = column();
        connectCard.setPadding(dp(20), dp(21), dp(20), dp(22));
        GradientDrawable connectionBackground = new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                new int[]{Color.rgb(47, 86, 163), NAVY});
        connectionBackground.setCornerRadius(dp(22));
        connectCard.setBackground(connectionBackground);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.app_icon);
        connectCard.addView(mark, new LinearLayout.LayoutParams(dp(45), dp(45)));
        TextView title = text("连接电脑", 26, true);
        title.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams titleSpace = new LinearLayout.LayoutParams(-1, -2);
        titleSpace.setMargins(0, dp(16), 0, dp(14));
        connectCard.addView(title, titleSpace);
        Button scan = button("扫描连接码", false, view -> requestScan());
        scan.setTextColor(NAVY);
        scan.setBackground(background(SKY,10));
        connectCard.addView(scan, new LinearLayout.LayoutParams(-1, dp(47)));
        form.addView(connectCard, new LinearLayout.LayoutParams(-1,-2));

        LinearLayout manual = column();
        manual.setPadding(dp(13), dp(10), dp(13), dp(13));
        manual.setBackground(background(Color.WHITE, 15));
        LinearLayout.LayoutParams manualSpace = new LinearLayout.LayoutParams(-1,-2);
        manualSpace.setMargins(0,dp(13),0,0);
        form.addView(manual,manualSpace);
        LinearLayout fields = column();
        fields.setBackgroundColor(Color.WHITE);
        fields.setVisibility(View.GONE);
        Button reveal = button("输入连接地址", false, view -> {
            boolean open = fields.getVisibility() != View.VISIBLE;
            fields.setVisibility(open ? View.VISIBLE : View.GONE);
            ((Button) view).setText(open ? "收起连接地址" : "输入连接地址");
        });
        reveal.setBackground(background(Color.WHITE, 10));
        reveal.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        manual.addView(reveal,new LinearLayout.LayoutParams(-1,dp(44)));
        addressField = new EditText(this);
        addressField.setTextColor(INK);
        addressField.setTextSize(16);
        addressField.setHint("电脑上的连接地址");
        addressField.setSingleLine(true);
        addressField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addressField.setSelectAllOnFocus(true);
        addressField.setText(lastLink);
        LinearLayout.LayoutParams fieldSpace = new LinearLayout.LayoutParams(-1, dp(53));
        fieldSpace.setMargins(0, dp(14), 0, dp(9));
        fields.addView(addressField, fieldSpace);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.END);
        Button paste = button("粘贴", false, view -> pasteLink());
        LinearLayout.LayoutParams pasteSpace = new LinearLayout.LayoutParams(-2, dp(44));
        pasteSpace.setMargins(0, 0, dp(8), 0);
        buttons.addView(paste, pasteSpace);
        buttons.addView(button("连接", false, view -> connect(addressField.getText().toString())));
        fields.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        manual.addView(fields,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(form, new ScrollView.LayoutParams(-1, -2));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        screen.setFocusableInTouchMode(true);
        screen.requestFocus();
        setContentView(screen);
    }

    private void pasteLink() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = clipboard.getPrimaryClip();
        if (clip != null && clip.getItemCount() != 0) {
            addressField.setText(clip.getItemAt(0).coerceToText(this));
        }
    }

    private boolean privateAddress(String address) {
        String[] pieces = address.split("\\.");
        int[] octets = new int[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            octets[i] = Integer.parseInt(pieces[i]);
            if (octets[i] > 255 || !pieces[i].equals(String.valueOf(octets[i]))) return false;
        }
        return octets[0] == 10 || octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31 ||
                octets[0] == 192 && octets[1] == 168;
    }

    private void connect(String raw) {
        Matcher link = LINK.matcher(raw.trim());
        if (!link.matches() || !privateAddress(link.group(1))) {
            toast("请扫描局域网分享的连接码");
            return;
        }
        int port = Integer.parseInt(link.group(2));
        if (port < 1 || port > 65535) {
            toast("连接地址无效");
            return;
        }
        origin = "http://" + link.group(1) + ":" + port;
        connection = origin + link.group(3);
        lastLink = connection;
        scanning = false;
        closeCamera();
        showWeb();
    }

    private void showWeb() {
        closeWeb();
        LinearLayout screen = column();
        web = new WebView(this);
        web.setBackgroundColor(PAPER);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " LanShareAndroid/1.3 LanShareNativeDownloads/1");
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return navigate(request.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return navigate(Uri.parse(url));
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (("http".equals(url.getScheme()) || "https".equals(url.getScheme())) && !sameOrigin(url)) {
                    return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> result, FileChooserParams options) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = result;
                Intent select = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                select.addCategory(Intent.CATEGORY_OPENABLE);
                select.setType("*/*");
                select.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    startActivityForResult(select, FILE_REQUEST);
                    return true;
                } catch (RuntimeException error) {
                    chooser = null;
                    return false;
                }
            }
        });
        web.setDownloadListener((url, agent, disposition, mime, length) -> {
            if (validDownload(url)) queueDownloads(Collections.singletonList(url));
        });
        screen.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(screen);
        web.loadUrl(connection);
    }

    private boolean sameOrigin(Uri target) {
        return origin != null && origin.equals(target.getScheme() + "://" + target.getEncodedAuthority());
    }

    private boolean navigate(Uri target) {
        String url = target.toString();
        if (connection == null) return true;
        if (connection.equals(url)) return false;
        if (url.equals(connection + "/downloads")) {
            showDownloads();
        } else if (validDownload(url)) {
            queueDownloads(Collections.singletonList(url));
        } else if (sameOrigin(target) && target.getFragment() != null &&
                url.startsWith(connection + "/batch#")) {
            List<String> batch = new ArrayList<>();
            for (String id : target.getFragment().split(",")) {
                if (FILE_ID.matcher(id).matches()) batch.add(connection + "/api/download/" + id);
            }
            queueDownloads(batch);
        }
        return true;
    }

    private boolean validDownload(String url) {
        String prefix = connection + "/api/download/";
        return connection != null && url.startsWith(prefix) && FILE_ID.matcher(url.substring(prefix.length())).matches();
    }

    private void queueDownloads(List<String> urls) {
        if (urls.isEmpty()) return;
        if (Build.VERSION.SDK_INT <= 28 &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownloads.addAll(urls);
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_REQUEST);
            return;
        }
        final List<String> batch = new ArrayList<>(urls);
        worker.execute(() -> {
            int accepted = 0;
            for (String url : batch) {
                try {
                    enqueueDownload(url);
                    accepted++;
                } catch (Exception error) {
                    runOnUiThread(() -> toast("暂时无法接收，请重试"));
                }
            }
            final int count = accepted;
            if (count > 0) runOnUiThread(() -> toast("已加入 " + count + " 个下载"));
        });
    }

    private void enqueueDownload(String url) throws Exception {
        HttpURLConnection metadata = (HttpURLConnection) new URL(url).openConnection();
        metadata.setInstanceFollowRedirects(false);
        metadata.setRequestMethod("HEAD");
        metadata.setConnectTimeout(5000);
        metadata.setReadTimeout(5000);
        String name = "文件";
        try {
            if (metadata.getResponseCode() != 200) throw new IllegalStateException("Download unavailable");
            String disposition = metadata.getHeaderField("Content-Disposition");
            if (disposition != null) {
                Matcher encoded = UTF8_NAME.matcher(disposition);
                if (encoded.find()) name = Uri.decode(encoded.group(1));
            }
        } finally {
            metadata.disconnect();
        }
        name = name.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").replaceFirst("^[. ]+", "").trim();
        if (name.isEmpty()) name = "文件";
        String target = uniqueName(name);
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
        request.setTitle(target);
        request.setMimeType("application/octet-stream");
        request.setAllowedOverRoaming(false);
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "局域网分享/" + target);
        ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(request);
    }

    private String uniqueName(String name) {
        File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "局域网分享");
        int dot = name.lastIndexOf('.');
        String first = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        String candidate = name;
        for (int count = 2; downloadNames.contains(candidate) || new File(folder, candidate).exists(); count++) {
            candidate = first + " (" + count + ")" + ext;
        }
        downloadNames.add(candidate);
        return candidate;
    }

    private void showDownloads() {
        try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); }
        catch (RuntimeException ignored) { toast("在文件管理器中打开「下载 / 局域网分享」"); }
    }

    private void requestScan() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) showScanner();
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
    }

    private void showScanner() {
        scanning = true;
        LinearLayout screen = column();
        screen.addView(toolbar("扫描连接码", true, false));
        FrameLayout preview = new FrameLayout(this);
        preview.setBackgroundColor(Color.BLACK);
        SurfaceView surface = new SurfaceView(this);
        preview.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        preview.addView(new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                float edge = Math.min(getWidth(), getHeight()) * 0.63f;
                float x = (getWidth() - edge) / 2;
                float y = (getHeight() - edge) / 2;
                paint.setColor(Color.WHITE);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                canvas.drawRoundRect(new RectF(x,y,x + edge,y + edge),dp(15),dp(15),paint);
            }
        }, new FrameLayout.LayoutParams(-1, -1));
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder holder) { openCamera(holder); }
            @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}
            @Override public void surfaceDestroyed(SurfaceHolder holder) { closeCamera(); }
        });
        screen.addView(preview, new LinearLayout.LayoutParams(-1,0,1));
        setContentView(screen);
    }

    private void openCamera(SurfaceHolder holder) {
        if (!scanning || camera != null) return;
        try {
            camera = Camera.open();
            camera.setDisplayOrientation(90);
            Camera.Parameters params = camera.getParameters();
            List<String> focus = params.getSupportedFocusModes();
            if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                camera.setParameters(params);
            }
            Camera.Size size = camera.getParameters().getPreviewSize();
            camera.setPreviewDisplay(holder);
            camera.setPreviewCallback((bytes, source) -> scanFrame(bytes,size.width,size.height));
            camera.startPreview();
        } catch (Exception error) {
            toast("无法打开相机，可粘贴连接地址");
            showHome();
        }
    }

    private void scanFrame(byte[] bytes, int width, int height) {
        long now = SystemClock.elapsedRealtime();
        if (!scanning || scanBusy || now - lastScan < 240 || bytes == null) return;
        lastScan = now;
        scanBusy = true;
        final byte[] frame = new byte[width * height];
        System.arraycopy(bytes, 0, frame, 0, frame.length);
        worker.execute(() -> {
            String link = null;
            try {
                PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(frame,width,height,0,0,width,height,false);
                EnumMap<DecodeHintType,Object> hints = new EnumMap<>(DecodeHintType.class);
                hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
                hints.put(DecodeHintType.TRY_HARDER, true);
                link = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source)),hints).getText();
            } catch (ReaderException | RuntimeException ignored) {}
            final String scanned = link;
            runOnUiThread(() -> {
                scanBusy = false;
                if (scanning && scanned != null && LINK.matcher(scanned.trim()).matches()) connect(scanned);
            });
        });
    }

    private void closeCamera() {
        if (camera == null) return;
        Camera old = camera;
        camera = null;
        old.setPreviewCallback(null);
        try { old.stopPreview(); } catch (RuntimeException ignored) {}
        old.release();
    }

    private void closeWeb() {
        if (web == null) return;
        web.stopLoading();
        ViewGroup parent = (ViewGroup) web.getParent();
        if (parent != null) parent.removeView(web);
        web.destroy();
        web = null;
    }

    private void toast(String text) {
        Toast.makeText(this,text,Toast.LENGTH_SHORT).show();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        boolean allowed = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (request == CAMERA_REQUEST) {
            if (allowed) showScanner();
            else toast("可粘贴连接地址");
        }
        if (request == STORAGE_REQUEST) {
            if (allowed) queueDownloads(pendingDownloads);
            pendingDownloads.clear();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request != FILE_REQUEST || chooser == null) return;
        List<Uri> files = new ArrayList<>();
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) files.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) files.add(data.getData());
        }
        chooser.onReceiveValue(files.isEmpty() ? null : files.toArray(new Uri[0]));
        chooser = null;
    }

    @Override protected void onPause() {
        super.onPause();
        if (scanning) closeCamera();
    }
    @Override protected void onResume() {
        super.onResume();
        if (scanning && camera == null) showScanner();
    }
    @Override public void onBackPressed() {
        if (web != null || scanning) showHome();
        else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        closeCamera();
        if (chooser != null) chooser.onReceiveValue(null);
        closeWeb();
        worker.shutdownNow();
        super.onDestroy();
    }
}
