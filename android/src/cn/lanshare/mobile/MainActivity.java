package cn.lanshare.mobile;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.Camera;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.RelativeSizeSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.PopupWindow;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.SocketFactory;

@SuppressWarnings("deprecation")
public final class MainActivity extends Activity {
    private static final int BLUE = Color.rgb(36, 77, 201);
    private static final int INK = Color.rgb(24, 34, 55);
    private static final int PAPER = Color.rgb(237, 242, 250);
    private static final int SOFT = Color.rgb(234, 240, 255);
    private static final int HOME_ACCENT = 0xff294361;
    private static final int HOME_MUTED = 0xff536275;
    private static final int HOME_LINE = 0xffe0e5ec;
    private static final int HOME_PRESS = 0x15294361;
    private static final int CAMERA_REQUEST = 41;
    private static final int FILE_REQUEST = 42;
    private static final int STORAGE_REQUEST = 43;
    private static final int HOST_FILE_REQUEST = 44;
    private static final int HOST_STORAGE_REQUEST = 45;
    private static final int HOST_DOWNLOADS_REQUEST = 46;
    private static final long INITIAL_CONNECTION_TIMEOUT = 12000;
    private static final Pattern LINK = Pattern.compile(
            "^http://((?:[0-9]{1,3}\\.){3}[0-9]{1,3}):([0-9]{1,5})(/s/[0-9a-f]{48})/?$");
    private static final Pattern FILE_ID = Pattern.compile("[0-9a-f]{32}");
    private static final String BINARY_MIME = "application/octet-stream";
    private static final Pattern UTF8_NAME = Pattern.compile("filename\\*=UTF-8''([^;]+)", Pattern.CASE_INSENSITIVE);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService connector = Executors.newSingleThreadExecutor();
    private final Set<String> downloadNames = new HashSet<>();
    private final List<String> pendingDownloads = new ArrayList<>();
    private final Map<String, Uri> pickedSources = new HashMap<>();
    private final Map<String, WifiRoute> wifiRoutes = new HashMap<>();
    private final Map<String, WifiShareRelay> secureRoutes = new HashMap<>();
    private WebView web;
    private Camera camera;
    private ValueCallback<Uri[]> chooser;
    private String connection;
    private volatile String pageConnection;
    private volatile String pageOrigin;
    private String discoveredHostName = "";
    private boolean guestLeavePending;
    private String lastLink = "";
    private long lastScan;
    private boolean scanning;
    private boolean scanBusy;
    private boolean connectionProblem;
    private volatile boolean startingHost;
    private PhoneShareServer hosted;
    private PhoneShareServer retiredHost;
    private PhoneHostView hostView;
    private View homeRoot;
    private View settingsRoot;
    private TextView homeNetworkLabel;
    private AppUpdater updater;
    private volatile PeerDiscovery discovery;
    private volatile boolean guestActive, nativeHostActive;
    private final Handler discoveryHandler = new Handler(android.os.Looper.getMainLooper());
    private final Runnable discoveryTick = new Runnable() {
        @Override public void run() { updateDiscovery(); discoveryHandler.postDelayed(this,1300); }
    };
    private Button manageTrusted, manageBlocked;
    private View trustedUnderline, blockedUnderline;
    private LinearLayout joinRoot, joinRows, managerRows, managerRoot;
    private LinearLayout managerSearchBar;
    private PopupWindow managerMenu;
    private FrameLayout joinBody;
    private Button joinScan, joinAddressButton;
    private static final long JOIN_SEARCH_MILLIS = 3800;
    private long joinSearchUntil;
    private final Runnable joinSearchFinished = this::updateDiscovery;
    private EditText managerSearch;
    private String listSignature="", managerSignature="", managerTab="trusted", shownPair="";
    private PhoneSheet verifySheet;
    private TextView verifyTime;
    private Button verifyConfirm;
    private CheckBox verifyRemember;
    private boolean verifySubmitting;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.WHITE);
        int barFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) barFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(barFlags);
        updater = new AppUpdater(this, () -> hosted == null && !startingHost &&
                ((homeRoot != null && homeRoot.isShown()) || (settingsRoot != null && settingsRoot.isShown())));
        showHome();
        connector.execute(() -> {
            try {
                PeerDiscovery service = new PeerDiscovery(this,new PeerDiscovery.Host() {
                    @Override public boolean available(String kind,boolean initiator) {
                        return initiator ? !guestActive && !nativeHostActive && !startingHost : nativeHostActive;
                    }
                    @Override public boolean hosting(){return nativeHostActive;}
                    @Override public PeerDiscovery.Share openHost(PeerDiscovery.NetworkInfo network) throws Exception {
                        FutureTask<PeerDiscovery.Share> task = new FutureTask<>(() -> openNativeHost(network));
                        runOnUiThread(task);
                        return task.get(12,TimeUnit.SECONDS);
                    }
                    @Override public void openedClient(PeerDiscovery.Link link) throws Exception {
                        WifiShareRelay relay = new WifiShareRelay(new URL(link.url),link::open);
                        FutureTask<Void> connect = new FutureTask<>(() -> {
                                if(isFinishing() || isDestroyed() || hosted!=null || joinRoot==null || !joinRoot.isShown())throw new IOException("已取消加入");
                                WifiShareRelay old=secureRoutes.put(link.url,relay);if(old!=null)old.close();
                                discoveredHostName = link.peer.name;
                                connection=link.url;showWeb();
                                return null;
                        });
                        runOnUiThread(connect);
                        try { connect.get(10,TimeUnit.SECONDS); }
                        catch(Exception error) { connect.cancel(false);relay.close();throw error; }
                    }
                });
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) { service.close(); return; }
                    discovery = service;
                });
            } catch (Exception error) { Log.w("LanShare","设备发现初始化失败",error); }
        });
        discoveryHandler.post(discoveryTick);
        updater.check(false);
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
        bar.setPadding(dp(16), dp(files ? 2 : 8), dp(16), dp(files ? 2 : 8));
        bar.setBackgroundColor(Color.WHITE);
        if (back) bar.addView(button("返回", false, view -> showHome()));
        TextView heading = text(title, files ? 16 : 17, true);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        if (back) heading.setPadding(dp(10), 0, 0, 0);
        bar.addView(heading, new LinearLayout.LayoutParams(0, dp(files ? 48 : 46), 1));
        heading.setGravity(Gravity.CENTER_VERTICAL);
        if (files) {
            ImageButton downloads = new ImageButton(this);
            downloads.setImageResource(R.drawable.ic_download_history);
            downloads.setContentDescription("下载记录");
            if (Build.VERSION.SDK_INT >= 26) downloads.setTooltipText("下载记录");
            downloads.setBackground(homeRipple(Color.TRANSPARENT, 8));
            downloads.setOnClickListener(view -> showDownloads());
            bar.addView(downloads, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        return bar;
    }

    private RippleDrawable homeRipple(int fill, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(HOME_PRESS), background(fill, radius),
                background(Color.WHITE, radius));
    }

    private void addHomeDivider(LinearLayout layout) {
        View divider = new View(this);
        divider.setBackgroundColor(HOME_LINE);
        layout.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private GradientDrawable homeOutline(int strokeColor) {
        return homeOutline(strokeColor,8);
    }

    private GradientDrawable homeOutline(int strokeColor, int radius) {
        GradientDrawable drawable = background(Color.WHITE, radius);
        drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    private LinearLayout homeTile(String title, int image, boolean primary, View.OnClickListener action) {
        LinearLayout tile = column();
        tile.setPadding(dp(15),dp(18),dp(15),dp(16));
        tile.setGravity(Gravity.START);
        int color = primary ? Color.WHITE : PhoneHostView.INK;
        tile.setBackground(primary ? homeRipple(PhoneHostView.ACCENT,17) :
                new RippleDrawable(ColorStateList.valueOf(HOME_PRESS),homeOutline(HOME_LINE,17),null));
        ImageView icon = new ImageView(this);
        icon.setImageResource(image);
        icon.setColorFilter(color);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(icon,new LinearLayout.LayoutParams(dp(34),dp(34)));
        tile.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
        TextView label = text(title,17,true);
        label.setTextColor(color);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(label,new LinearLayout.LayoutParams(-1,-2));
        tile.setContentDescription(title);
        tile.setOnClickListener(action);
        tile.setFocusable(true);
        tile.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host,info);
                info.setClassName(Button.class.getName());
            }
        });
        return tile;
    }

    private void updateHomeNetwork() {
        if (homeNetworkLabel == null || homeRoot == null || !homeRoot.isShown()) return;
        ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        boolean wifi = false;
        boolean ethernet = false;
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null) continue;
            wifi |= caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            ethernet |= caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
        }
        String label=wifi ? "Wi-Fi 已连接" : ethernet ? "局域网已连接" : "请连接 Wi-Fi 或开启热点";
        if(label.contentEquals(homeNetworkLabel.getText()))return;
        homeNetworkLabel.setText(label);
        Drawable indicator = getDrawable(R.drawable.ic_wifi_connection).mutate();
        indicator.setTint(wifi || ethernet ? 0xff2b735d : HOME_MUTED);
        indicator.setBounds(0,0,dp(16),dp(16));
        homeNetworkLabel.setCompoundDrawables(indicator,null,null,null);
        homeNetworkLabel.setCompoundDrawablePadding(dp(7));
    }

    private void showHome() {
        dismissManagerMenu();
        managerRoot = null;
        settingsRoot = null;
        joinRoot = null;
        hostView = null;
        connectionProblem = false;
        scanning = false;
        closeCamera();
        closeWeb();
        LinearLayout screen = column();
        screen.setBackgroundColor(PhoneHostView.SURFACE);
        applyBars(PhoneHostView.SURFACE, true);
        LinearLayout header = horizontal();
        header.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20),dp(8),dp(20),dp(8));
        Button settings = homeControl("设置",0,false,view -> showSettings());
        header.addView(settings,new LinearLayout.LayoutParams(-2,dp(44)));
        screen.addView(header,new LinearLayout.LayoutParams(-1,-2));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout form = column();
        form.setBackgroundColor(PhoneHostView.SURFACE);
        form.setGravity(Gravity.CENTER);
        form.setPadding(dp(28),dp(16),dp(28),dp(72));
        LinearLayout content = column();
        content.setBackgroundColor(Color.TRANSPARENT);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        int width = Math.min(dp(360),getResources().getDisplayMetrics().widthPixels-dp(56));
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_share_devices);
        mark.setColorFilter(PhoneHostView.ACCENT);
        mark.setPadding(dp(15),dp(15),dp(15),dp(15));
        mark.setBackground(background(0xffe6edf1,18));
        content.addView(mark,new LinearLayout.LayoutParams(dp(68),dp(68)));
        TextView title = text("局域网分享",28,true);
        title.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        appendSpace(content,title,16,-2);
        if (hosted == null) {
            appendSpace(content,homeControl("加入分享",0,true,view->showJoin()),24,dp(51));
            appendSpace(content,homeControl("开启分享",0,false,view->requestPhoneHost()),9,dp(51));
        } else appendSpace(content,homeControl("返回分享",0,true,view->requestPhoneHost()),24,dp(51));
        homeNetworkLabel=text("",12,false);
        homeNetworkLabel.setTextColor(HOME_MUTED);
        homeNetworkLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams networkSpace=new LinearLayout.LayoutParams(-2,-2);
        networkSpace.topMargin=dp(16);
        content.addView(homeNetworkLabel,networkSpace);
        form.addView(content,new LinearLayout.LayoutParams(width,-2));
        scroll.addView(form,new ScrollView.LayoutParams(-1,-2));
        screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        homeRoot=screen;
        setContentView(screen);
        updateHomeNetwork();
    }

    private void showSettings() {
        dismissManagerMenu();
        managerRoot = null;
        LinearLayout screen = column();
        screen.setBackgroundColor(PhoneHostView.SURFACE);
        applyBars(PhoneHostView.SURFACE, true);
        screen.addView(settingsHeader("设置", this::showHome), new LinearLayout.LayoutParams(-1, dp(58)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = column();
        body.setBackgroundColor(PhoneHostView.SURFACE);
        body.setPadding(dp(16), dp(12), dp(16), dp(20));
        LinearLayout list = column();
        list.setBackground(homeOutline(HOME_LINE, 16));
        list.setPadding(dp(15), 0, dp(15), 0);
        list.addView(settingsRow("设备管理", "信任与屏蔽设备", "", R.drawable.ic_device_trust, view -> showTrustManager()));
        addSettingsDivider(list);
        list.addView(settingsRow("下载记录", "查看已接收的文件", "", R.drawable.ic_download_folder, view -> showDownloads()));
        addSettingsDivider(list);
        list.addView(settingsRow("检查更新", "", "v" + appVersion(), R.drawable.ic_refresh_share, view -> {
            if (hosted != null || startingHost) toast("请先结束分享再更新");
            else updater.check(true);
        }));
        body.addView(list, new LinearLayout.LayoutParams(-1, -2));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        settingsRoot = screen;
        setContentView(screen);
    }

    private FrameLayout settingsHeader(String title, Runnable navigateBack) {
        FrameLayout header = new FrameLayout(this);
        TextView heading = text(title, 19, true);
        heading.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        header.addView(heading, new FrameLayout.LayoutParams(-1, -1));
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back_share);
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setPadding(dp(10), dp(10), dp(10), dp(10));
        back.setBackground(homeRipple(Color.TRANSPARENT, 10));
        back.setContentDescription("返回");
        back.setOnClickListener(view -> navigateBack.run());
        FrameLayout.LayoutParams backSpace = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START | Gravity.CENTER_VERTICAL);
        backSpace.setMarginStart(dp(12));
        header.addView(back, backSpace);
        return header;
    }

    private LinearLayout settingsRow(String title, String description, String detail, int image, View.OnClickListener action) {
        LinearLayout row = horizontal();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(68));
        row.setPadding(dp(1), dp(10), dp(1), dp(10));
        row.setBackground(homeRipple(Color.TRANSPARENT, 10));

        ImageView icon = new ImageView(this);
        icon.setImageResource(image);
        icon.setColorFilter(PhoneHostView.ACCENT);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        icon.setBackground(background(0xffedf1f4, 10));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout labels = column();
        labels.setBackgroundColor(Color.TRANSPARENT);
        TextView name = text(title, 16, true);
        name.setTextColor(PhoneHostView.INK);
        labels.addView(name, new LinearLayout.LayoutParams(-1, -2));
        if (!description.isEmpty()) {
            TextView summary = text(description, 12, false);
            summary.setTextColor(HOME_MUTED);
            appendSpace(labels, summary, 2, -2);
        }
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout.LayoutParams labelSpace = new LinearLayout.LayoutParams(0, -2, 1);
        labelSpace.setMarginStart(dp(12));
        row.addView(labels, labelSpace);
        if (!detail.isEmpty()) {
            TextView value = text(detail, 12, false);
            value.setSingleLine(true);
            value.setTextColor(HOME_MUTED);
            value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams valueSpace = new LinearLayout.LayoutParams(-2, -2);
            valueSpace.setMarginStart(dp(8));
            row.addView(value, valueSpace);
        }
        ImageView arrow = new ImageView(this);
        arrow.setImageResource(R.drawable.ic_chevron_right);
        arrow.setColorFilter(0xff8a99a5);
        arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams arrowSpace = new LinearLayout.LayoutParams(dp(17), dp(17));
        arrowSpace.setMarginStart(dp(8));
        row.addView(arrow, arrowSpace);
        row.setContentDescription(title + (description.isEmpty() ? "" : "，" + description) + (detail.isEmpty() ? "" : "，" + detail));
        row.setOnClickListener(action);
        row.setFocusable(true);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
        return row;
    }

    private void addSettingsDivider(LinearLayout list) {
        View divider = new View(this);
        divider.setBackgroundColor(HOME_LINE);
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, dp(1));
        space.setMarginStart(dp(51));
        list.addView(divider, space);
    }

    private void showJoin() {
        if (hosted != null || startingHost) return;
        connectionProblem = false;
        scanning = false;
        closeCamera();
        closeWeb();
        applyBars(Color.WHITE, true);

        LinearLayout root = column();
        root.setBackgroundColor(0xfff2f5f8);
        LinearLayout header = horizontal();
        header.setBackgroundColor(Color.WHITE);
        header.setPadding(dp(11), dp(5), dp(16), dp(5));
        Button back = homeControl("", R.drawable.ic_back_share, false, view -> showHome());
        back.setBackground(homeRipple(Color.TRANSPARENT, 10));
        back.setContentDescription("返回");
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = text("加入分享", 19, true);
        title.setPadding(dp(8), 0, 0, 0);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        header.addView(title);
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        addHomeDivider(root);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        joinBody = new FrameLayout(this);
        joinRows = column();
        joinRows.setBackgroundColor(Color.TRANSPARENT);
        joinRows.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        joinBody.addView(joinRows, new FrameLayout.LayoutParams(-1, -2));
        scroll.addView(joinBody, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        addHomeDivider(root);
        LinearLayout actions = horizontal();
        actions.setBackgroundColor(Color.WHITE);
        actions.setPadding(dp(14), dp(12), dp(14), dp(7));
        LinearLayout.LayoutParams scanSpace = new LinearLayout.LayoutParams(0, dp(48), 1);
        scanSpace.rightMargin = dp(8);
        joinScan = homeControl("扫一扫", R.drawable.ic_scan_connection, false, view -> requestScan());
        joinScan.setBackground(homeRipple(0xffedf2f6, 10));
        joinAddressButton = homeControl("输入 IP 或链接", R.drawable.ic_connection_link, false, view -> showAddressSheet());
        actions.addView(joinScan, scanSpace);
        actions.addView(joinAddressButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        listSignature = "";
        joinRoot = root;
        setContentView(root);
        startJoinSearch();
    }

    private void startJoinSearch() {
        joinSearchUntil = SystemClock.uptimeMillis() + JOIN_SEARCH_MILLIS;
        discoveryHandler.removeCallbacks(joinSearchFinished);
        discoveryHandler.postAtTime(joinSearchFinished, joinSearchUntil);
        updateDiscovery();
    }

    private Button homeControl(String label,int image,boolean primary,View.OnClickListener action) {
        Button control=button(label,primary,action);
        control.setTextColor(primary?Color.WHITE:PhoneHostView.ACCENT);
        control.setStateListAnimator(null);
        control.setBackground(primary?homeRipple(PhoneHostView.ACCENT,10):new RippleDrawable(ColorStateList.valueOf(HOME_PRESS),homeOutline(HOME_LINE,10),null));
        if(image!=0)iconLabel(control,label,image,primary?Color.WHITE:PhoneHostView.ACCENT);
        return control;
    }
    private LinearLayout horizontal() {
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);return row;
    }
    private void appendSpace(LinearLayout parent,View view,int top,int height){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,height);params.topMargin=dp(top);parent.addView(view,params);
    }
    private EditText searchField(String hint,Runnable changed){
        EditText field=new EditText(this);field.setSingleLine(true);field.setTextSize(14);field.setTextColor(INK);field.setHintTextColor(HOME_MUTED);
        field.setHint(hint);field.setPadding(dp(12),0,dp(12),0);field.setBackground(homeOutline(HOME_LINE,9));
        field.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){changed.run();}public void afterTextChanged(Editable s){}});
        return field;
    }
    private void updateText(TextView view,String value){if(!value.contentEquals(view.getText()))view.setText(value);}
    private android.app.AlertDialog browserDialog;
    private PhoneShareServer.BrowserRequest shownBrowser;

    private void updateBrowserRequest() {
        PhoneShareServer server = hosted;
        PhoneShareServer.BrowserRequest request = server == null ? null : server.pendingBrowser();
        if (shownBrowser != request && browserDialog != null) {
            browserDialog.dismiss();
            browserDialog = null;
        }
        if (request == null || browserDialog != null || isFinishing() || isDestroyed() || !hasWindowFocus()) return;
        shownBrowser = request;
        browserDialog = new android.app.AlertDialog.Builder(this)
                .setTitle("浏览器申请加入")
                .setMessage("请核对 " + request.ip + " 浏览器上显示的号码\n\n" + request.code +
                        "\n\n允许后，对方可以查看本次分享的文件和消息。")
                .setNegativeButton("拒绝",(dialog,which) -> server.decideBrowser(request,false))
                .setPositiveButton("允许加入",(dialog,which) -> server.decideBrowser(request,true))
                .setOnCancelListener(dialog -> server.decideBrowser(request,false))
                .show();
        browserDialog.setCanceledOnTouchOutside(false);
    }

    private void updateDiscovery(){
        updateBrowserRequest();
        updateHomeNetwork();
        JSONObject state=discovery==null?null:discovery.snapshot();
        if(joinRoot!=null&&joinRoot.isShown())updateJoinRows(state);
        if(state==null)return;
        JSONArray trusted=state.optJSONArray("trusted"),blocked=state.optJSONArray("blocked");
        if(managerRoot!=null&&managerRoot.isShown()){
            boolean showingBlocked = "blocked".equals(managerTab);
            updateManagerTab(manageTrusted, trustedUnderline, "已信任", trusted.length(), !showingBlocked);
            updateManagerTab(manageBlocked, blockedUnderline, "已屏蔽", blocked.length(), showingBlocked);
            JSONArray list = showingBlocked ? blocked : trusted;
            int searchVisibility = list.length() == 0 ? View.GONE : View.VISIBLE;
            if (managerSearchBar.getVisibility() != searchVisibility) {
                managerSearchBar.setVisibility(searchVisibility);
                if (searchVisibility == View.GONE) {
                    hideManagerKeyboard();
                    managerSearch.setText("");
                }
            }
            String search=managerSearch.getText().toString(),signature=managerTab+list.toString()+search;
            if (!signature.equals(managerSignature) && managerMenu == null) {
                managerSignature = signature;
                renderDeviceRows(managerRows, list, search, showingBlocked);
            }
        }
        JSONObject pending=state.optJSONObject("pairing");
        if(pending==null){if(verifySheet!=null){shownPair="";verifySheet.dialog.dismiss();verifySheet=null;}return;}
        if (!pending.optString("id").equals(shownPair)) showVerification(pending);
        else if (verifySheet != null) updateVerificationState(pending);
    }

    private void updateVerificationState(JSONObject pending) {
        long seconds = Math.max(0,(pending.optLong("until") - System.currentTimeMillis() + 999) / 1000);
        boolean confirmed = pending.optBoolean("confirmed");
        updateText(verifyTime,(confirmed ? "等待对方确认 · " : "剩余 ") + seconds + " 秒");
        updateText(verifyConfirm,confirmed ? "已确认" : "确认连接");
        verifyConfirm.setEnabled(!confirmed && !verifySubmitting && seconds > 0);
        verifyRemember.setEnabled(verifyConfirm.isEnabled());
    }
    private void updateJoinRows(JSONObject state) {
        String error = state == null ? "" : state.optString("error");
        String connecting = state == null ? "" : state.optString("connecting");
        boolean unavailable = state != null && !state.optBoolean("ready") && !error.isEmpty();
        boolean searching = !unavailable && error.isEmpty() && connecting.isEmpty() && SystemClock.uptimeMillis() < joinSearchUntil;
        JSONArray hosts = new JSONArray();
        if (state != null) for (String key : new String[]{"trusted", "others"}) {
            JSONArray devices = state.optJSONArray(key);
            for (int index = 0; index < devices.length(); index++) {
                JSONObject device = devices.optJSONObject(index);
                if (device != null && device.optBoolean("online")) hosts.put(device);
            }
        }
        boolean hasHosts = hosts.length() > 0;
        String signature = hosts.toString() + "|" + connecting + "|" + error + "|" + unavailable + "|" + (!hasHosts && searching);
        if (signature.equals(listSignature)) return;
        listSignature = signature;
        joinScan.setEnabled(connecting.isEmpty());
        joinAddressButton.setEnabled(connecting.isEmpty());
        joinRows.removeAllViews();
        joinBody.setPadding(dp(14), dp(19), dp(14), dp(hasHosts ? 16 : 85));
        FrameLayout.LayoutParams rowsLayout = (FrameLayout.LayoutParams) joinRows.getLayoutParams();
        rowsLayout.gravity = hasHosts ? Gravity.TOP : Gravity.CENTER;
        joinRows.setLayoutParams(rowsLayout);
        joinRows.setPadding(dp(hasHosts ? 15 : 6), dp(hasHosts ? 15 : 0), dp(hasHosts ? 15 : 6), dp(hasHosts ? 15 : 0));
        joinRows.setBackground(hasHosts ? background(Color.WHITE, 16) : null);
        joinRows.setElevation(hasHosts ? dp(2) : 0);
        if (!hasHosts) {
            showJoinHint(searching, unavailable, connecting.isEmpty());
        } else for (int index = 0; index < hosts.length(); index++) {
            JSONObject device = hosts.optJSONObject(index);
            if (index > 0) addHomeDivider(joinRows);
            String id = device.optString("id");
            String action = id.equals(connecting) ? "连接中…" : "加入";
            LinearLayout row = deviceRow(device, device.optString("ip"));
            row.setBackground(homeRipple(Color.WHITE, 10));
            if (connecting.isEmpty()) {
                row.setOnClickListener(view -> { discovery.request(id); updateDiscovery(); });
                row.setFocusable(true);
            }
            row.setContentDescription(device.optString("name") + "，" + device.optString("ip") + "，" + action);
            TextView join = text(action, 13, true);
            join.setTextColor(PhoneHostView.ACCENT);
            join.setGravity(Gravity.CENTER);
            join.setPadding(dp(10), 0, dp(10), 0);
            join.setBackground(background(0xffeaf0f5, 8));
            row.addView(join, new LinearLayout.LayoutParams(-2, dp(32)));
            joinRows.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        if (!unavailable && !error.isEmpty() && connecting.isEmpty()) {
            TextView feedback = text(error, 12, false);
            feedback.setTextColor(HOME_MUTED);
            if (!hasHosts) feedback.setGravity(Gravity.CENTER);
            appendSpace(joinRows, feedback, 8, -2);
        }
    }

    private void showJoinHint(boolean searching, boolean unavailable, boolean canRetry) {
        LinearLayout status = column();
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        status.setBackgroundColor(Color.TRANSPARENT);
        if (searching) {
            JoinRadar radar = new JoinRadar();
            radar.setBackground(background(0xffe5edf9, 22));
            radar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            status.addView(radar, new LinearLayout.LayoutParams(dp(84), dp(84)));
        }
        String title = searching ? "正在查找附近的分享…" : unavailable ? "无法自动查找分享" : "未找到附近的分享";
        TextView heading = text(title, searching ? 18 : 24, true);
        heading.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        appendSpace(status, heading, searching ? 16 : 0, -2);
        if (!searching) {
            TextView help = text(!canRetry ? "正在连接…" : unavailable ? "可以扫码或粘贴对方的完整连接地址。" : "可直接输入分享方 IP，或让对方开启「附近设备直连」", 14, false);
            help.setTextColor(HOME_MUTED);
            help.setGravity(Gravity.CENTER);
            appendSpace(status, help, 10, -2);
            if (!unavailable) {
                Button retry = button("重新查找", true, view -> startJoinSearch());
                retry.setTextSize(15);
                retry.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                retry.setMinimumWidth(dp(144));
                retry.setStateListAnimator(null);
                retry.setBackground(homeRipple(BLUE, 12));
                retry.setEnabled(canRetry);
                LinearLayout.LayoutParams retrySpace = new LinearLayout.LayoutParams(-2, -2);
                retrySpace.topMargin = dp(24);
                retry.setMinHeight(dp(46));
                status.addView(retry, retrySpace);
            }
        }
        joinRows.addView(status, new LinearLayout.LayoutParams(-1, -2));
    }

    private final class JoinRadar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Shader gradient;
        private final ValueAnimator sweep = ValueAnimator.ofFloat(0f, 360f);
        private float angle;

        JoinRadar() {
            super(MainActivity.this);
            float center = dp(84) / 2f;
            gradient = new SweepGradient(center, center,
                    new int[]{Color.TRANSPARENT, Color.TRANSPARENT, 0x99244dc9},
                    new float[]{0f, .7f, 1f});
            sweep.setDuration(1700);
            sweep.setInterpolator(new LinearInterpolator());
            sweep.setRepeatCount(ValueAnimator.INFINITE);
            sweep.addUpdateListener(animation -> {
                angle = (float) animation.getAnimatedValue();
                invalidate();
            });
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (sweep == null) return;
            if (visibility == VISIBLE && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())) {
                if (!sweep.isStarted()) sweep.start();
            } else sweep.cancel();
        }

        @Override protected void onDetachedFromWindow() {
            sweep.cancel();
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float center = getWidth() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(gradient);
            canvas.save();
            canvas.rotate(angle - 90f, center, center);
            canvas.drawCircle(center, center, dp(31), paint);
            canvas.restore();
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0xff9db5ea);
            canvas.drawCircle(center, center, dp(31), paint);
            canvas.drawCircle(center, center, dp(21), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(BLUE);
            canvas.drawCircle(center, center, dp(3), paint);
        }
    }

    private LinearLayout deviceRow(JSONObject device,String details){
        LinearLayout row=horizontal();
        row.setPadding(dp(5),dp(9),dp(5),dp(9));
        ImageView mark=new ImageView(this);
        mark.setImageResource("computer".equals(device.optString("kind"))?R.drawable.ic_peer_monitor:R.drawable.ic_peer_phone);
        mark.setColorFilter(PhoneHostView.ACCENT);
        mark.setPadding(dp(9),dp(9),dp(9),dp(9));
        mark.setBackground(background(0xffe7edf1,10));
        LinearLayout.LayoutParams iconSpace=new LinearLayout.LayoutParams(dp(42),dp(42));
        iconSpace.rightMargin=dp(10);
        row.addView(mark,iconSpace);
        LinearLayout info=column();
        info.setBackgroundColor(Color.TRANSPARENT);
        TextView label=text(device.optString("name"),15,true);
        label.setMaxLines(2);
        info.addView(label);
        TextView detail=text(details,12,false);
        detail.setTextColor(HOME_MUTED);
        info.addView(detail);
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        return row;
    }

    private void updateManagerTab(Button tab, View underline, String title, int count, boolean selected) {
        String label = title + " " + count;
        if (!label.contentEquals(tab.getText())) {
            SpannableString styled = new SpannableString(label);
            styled.setSpan(new RelativeSizeSpan(0.8f), title.length() + 1, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tab.setText(styled);
        }
        tab.setSelected(selected);
        tab.setTextColor(selected ? PhoneHostView.INK : HOME_MUTED);
        tab.setTypeface(Typeface.create(selected ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        underline.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
    }

    private void hideManagerKeyboard() {
        if (managerSearch == null) return;
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(managerSearch.getWindowToken(), 0);
        managerSearch.clearFocus();
    }

    private void selectManagerTab(String tab) {
        if (tab.equals(managerTab)) return;
        dismissManagerMenu();
        managerTab = tab;
        managerSignature = "";
        hideManagerKeyboard();
        managerSearch.setText("");
        updateDiscovery();
    }

    private void renderDeviceRows(LinearLayout container, JSONArray devices, String search, boolean blocked) {
        container.removeAllViews();
        String query = search.toLowerCase(Locale.ROOT).trim();
        List<JSONObject> matches = new ArrayList<>();
        for (int i = 0; i < devices.length(); i++) {
            JSONObject device = devices.optJSONObject(i);
            if (device != null && (device.optString("name") + " " + device.optString("ip")).toLowerCase(Locale.ROOT).contains(query)) {
                matches.add(device);
            }
        }
        if (matches.isEmpty()) {
            container.setBackgroundColor(Color.TRANSPARENT);
            container.setPadding(0, 0, 0, 0);
            container.addView(managerEmptyState(devices.length() > 0, blocked), new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        container.setBackground(homeOutline(HOME_LINE, 15));
        container.setPadding(dp(12), 0, dp(12), 0);
        for (JSONObject device : matches) {
            if (container.getChildCount() > 0) addSettingsDivider(container);
            container.addView(managerDeviceRow(device, blocked), new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private LinearLayout managerEmptyState(boolean filtered, boolean blocked) {
        LinearLayout empty = column();
        empty.setBackgroundColor(Color.TRANSPARENT);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setPadding(dp(12), dp(39), dp(12), dp(20));
        ImageView icon = new ImageView(this);
        icon.setImageResource(filtered ? R.drawable.ic_search_share : blocked ? R.drawable.ic_device_blocked : R.drawable.ic_device_trust);
        icon.setColorFilter(0xff6b7d8c);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(dp(13), dp(13), dp(13), dp(13));
        icon.setBackground(background(0xffe7edf1, 17));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        empty.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView title = text(filtered ? "未找到匹配设备" : blocked ? "暂无屏蔽设备" : "暂无信任设备", 15, true);
        title.setTextColor(PhoneHostView.INK);
        title.setGravity(Gravity.CENTER);
        appendSpace(empty, title, 13, -2);
        TextView detail = text(filtered ? "试试其他设备名称或 IP 地址。" : blocked ? "屏蔽设备后，可在这里查看并解除屏蔽。" : "首次直连时勾选信任，设备将显示在这里。", 12, false);
        detail.setTextColor(HOME_MUTED);
        detail.setGravity(Gravity.CENTER);
        detail.setMaxWidth(dp(246));
        detail.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams detailSpace = new LinearLayout.LayoutParams(-2, -2);
        detailSpace.topMargin = dp(6);
        empty.addView(detail, detailSpace);
        return empty;
    }

    private LinearLayout managerDeviceRow(JSONObject device, boolean blocked) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(70));
        row.setPadding(0, dp(12), 0, dp(12));
        String id = device.optString("id"), name = device.optString("name"), ip = device.optString("ip");
        ImageView mark = new ImageView(this);
        mark.setImageResource("computer".equals(device.optString("kind")) ? R.drawable.ic_peer_monitor : R.drawable.ic_peer_phone);
        mark.setColorFilter(PhoneHostView.ACCENT);
        mark.setPadding(dp(9), dp(9), dp(9), dp(9));
        mark.setBackground(background(0xffe7edf1, 11));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconSpace = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconSpace.setMarginEnd(dp(10));
        row.addView(mark, iconSpace);

        LinearLayout labels = column();
        labels.setBackgroundColor(Color.TRANSPARENT);
        TextView title = text(name, 15, true);
        title.setTextColor(PhoneHostView.INK);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(title);
        boolean online = device.optBoolean("online");
        String status = online ? "● 在线" : "● 离线";
        TextView detail = text(ip, 12, false);
        detail.setTextColor(HOME_MUTED);
        if (!blocked) {
            SpannableString styled = new SpannableString(status + " · " + ip);
            styled.setSpan(new RelativeSizeSpan(0.7f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new ForegroundColorSpan(online ? 0xff2b735d : 0xff8a9aaa), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (online) styled.setSpan(new ForegroundColorSpan(0xff2b735d), 2, status.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            detail.setText(styled);
        }
        appendSpace(labels, detail, 3, -2);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));

        if (blocked) {
            Button unblock = homeControl("解除屏蔽", 0, false, view -> manageDevice(id, "unblock"));
            unblock.setTextSize(12);
            unblock.setPadding(dp(8), 0, dp(8), 0);
            row.addView(unblock, new LinearLayout.LayoutParams(-2, dp(44)));
        } else {
            ImageButton more = new ImageButton(this);
            more.setImageResource(R.drawable.ic_share_more);
            more.setRotation(90f);
            more.setColorFilter(HOME_MUTED);
            more.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            more.setPadding(dp(10), dp(10), dp(10), dp(10));
            more.setBackground(homeRipple(Color.TRANSPARENT, 9));
            more.setContentDescription(name + "的更多操作");
            more.setOnClickListener(view -> showManagerMenu(more, id));
            row.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));
        }
        return row;
    }

    private void manageDevice(String id, String action) {
        dismissManagerMenu();
        discovery.manage(id, action);
        updateDiscovery();
    }

    private void dismissManagerMenu() {
        if (managerMenu != null) managerMenu.dismiss();
    }

    private void showManagerMenu(ImageButton anchor, String id) {
        dismissManagerMenu();
        LinearLayout options = column();
        options.setBackgroundColor(Color.TRANSPARENT);
        options.setPadding(dp(4), dp(4), dp(4), dp(4));
        Button revoke = button("取消信任", false, view -> manageDevice(id, "revoke"));
        Button block = button("屏蔽设备", false, view -> manageDevice(id, "block"));
        for (Button item : new Button[]{revoke, block}) {
            item.setTextColor(item == block ? 0xff963e40 : PhoneHostView.INK);
            item.setTextSize(13);
            item.setStateListAnimator(null);
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            item.setPadding(dp(12), 0, dp(10), 0);
            item.setBackground(homeRipple(Color.TRANSPARENT, 8));
            options.addView(item, new LinearLayout.LayoutParams(-1, dp(44)));
        }
        PopupWindow menu = new PopupWindow(options, dp(152), -2, true);
        menu.setBackgroundDrawable(homeOutline(HOME_LINE, 12));
        menu.setElevation(dp(8));
        menu.setOutsideTouchable(true);
        menu.setOnDismissListener(() -> {
            if (managerMenu == menu) managerMenu = null;
            anchor.setBackground(homeRipple(Color.TRANSPARENT, 9));
        });
        managerMenu = menu;
        anchor.setBackground(homeRipple(0xffe7edf1, 9));
        menu.showAsDropDown(anchor, 0, dp(3), Gravity.END);
    }

    private void showTrustManager() {
        if (discovery == null) { toast("自动发现暂不可用"); return; }
        settingsRoot = null;
        managerTab = "trusted";
        managerSignature = "";
        LinearLayout root = column();
        root.setBackgroundColor(PhoneHostView.SURFACE);
        root.addView(settingsHeader("设备管理", this::showSettings), new LinearLayout.LayoutParams(-1, dp(58)));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = column();
        body.setBackgroundColor(PhoneHostView.SURFACE);
        body.setPadding(dp(16), dp(12), dp(16), dp(24));

        LinearLayout preference = horizontal();
        preference.setMinimumHeight(dp(88));
        preference.setPadding(dp(14), dp(12), dp(12), dp(12));
        preference.setBackground(homeOutline(HOME_LINE, 16));
        LinearLayout preferenceLabels = column();
        preferenceLabels.setBackgroundColor(Color.TRANSPARENT);
        preferenceLabels.addView(text("信任设备自动发现", 15, true));
        TextView summary = text("附近设备直连开启后，\n5 分钟发现期结束仍可加入。", 12, false);
        summary.setTextColor(HOME_MUTED);
        summary.setLineSpacing(dp(2), 1f);
        appendSpace(preferenceLabels, summary, 5, -2);
        preference.addView(preferenceLabels, new LinearLayout.LayoutParams(0, -2, 1));
        Switch discoveryPreference = new Switch(this);
        discoveryPreference.setShowText(false);
        discoveryPreference.setSwitchMinWidth(dp(44));
        discoveryPreference.setSplitTrack(false);
        discoveryPreference.setThumbTintList(null);
        discoveryPreference.setTrackTintList(null);
        GradientDrawable onTrack = background(PhoneHostView.ACCENT, 13);
        onTrack.setSize(dp(44), dp(26));
        GradientDrawable offTrack = background(0xffc5cfd6, 13);
        offTrack.setSize(dp(44), dp(26));
        StateListDrawable track = new StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked}, onTrack);
        track.addState(new int[0], offTrack);
        GradientDrawable thumb = background(Color.WHITE, 10);
        thumb.setSize(dp(20), dp(20));
        thumb.setStroke(dp(1), 0xffedf1f4);
        discoveryPreference.setTrackDrawable(track);
        discoveryPreference.setThumbDrawable(new InsetDrawable(thumb, dp(3)));
        discoveryPreference.setContentDescription("信任设备自动发现");
        discoveryPreference.setChecked(!"hidden".equals(discovery.snapshot().optString("visibility")));
        discoveryPreference.setOnCheckedChangeListener((control, enabled) -> discovery.setTrustedDiscovery(enabled));
        LinearLayout.LayoutParams switchSpace = new LinearLayout.LayoutParams(-2, dp(48));
        switchSpace.setMarginStart(dp(12));
        preference.addView(discoveryPreference, switchSpace);
        body.addView(preference, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout tabs = horizontal();
        manageTrusted = button("已信任", false, view -> selectManagerTab("trusted"));
        manageBlocked = button("已屏蔽", false, view -> selectManagerTab("blocked"));
        trustedUnderline = new View(this);
        blockedUnderline = new View(this);
        for (Button item : new Button[]{manageTrusted, manageBlocked}) {
            item.setBackground(homeRipple(Color.TRANSPARENT, 8));
            item.setStateListAnimator(null);
            item.setMinWidth(0);
            item.setTextSize(15);
            item.setPadding(dp(2), 0, dp(2), 0);
            FrameLayout tab = new FrameLayout(this);
            tab.addView(item, new FrameLayout.LayoutParams(-2, -1));
            View line = item == manageTrusted ? trustedUnderline : blockedUnderline;
            line.setBackground(background(0xff2852ce, 2));
            tab.addView(line, new FrameLayout.LayoutParams(dp(56), dp(3), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            LinearLayout.LayoutParams tabSpace = new LinearLayout.LayoutParams(-2, dp(45));
            if (item == manageBlocked) tabSpace.setMarginStart(dp(24));
            tabs.addView(tab, tabSpace);
        }
        appendSpace(body, tabs, 22, -2);
        addHomeDivider(body);

        managerSearchBar = horizontal();
        managerSearchBar.setMinimumHeight(dp(44));
        managerSearchBar.setBackground(homeOutline(HOME_LINE, 11));
        managerSearchBar.setPadding(dp(12), 0, dp(12), 0);
        ImageView searchMark = new ImageView(this);
        searchMark.setImageResource(R.drawable.ic_search_share);
        searchMark.setColorFilter(HOME_MUTED);
        searchMark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams searchIconSpace = new LinearLayout.LayoutParams(dp(18), dp(18));
        searchIconSpace.setMarginEnd(dp(9));
        managerSearchBar.addView(searchMark, searchIconSpace);
        managerSearch = searchField("搜索设备", () -> { managerSignature = ""; updateDiscovery(); });
        managerSearch.setBackgroundColor(Color.TRANSPARENT);
        managerSearch.setPadding(0, 0, 0, 0);
        managerSearch.setMinHeight(dp(44));
        managerSearchBar.addView(managerSearch, new LinearLayout.LayoutParams(0, -2, 1));
        appendSpace(body, managerSearchBar, 13, -2);
        managerRows = column();
        appendSpace(body, managerRows, 12, -2);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        managerRoot = root;
        setContentView(root);
        updateDiscovery();
    }
    private void showVerification(JSONObject pending) {
        if (verifySheet != null) {
            shownPair = "";
            verifySheet.dialog.dismiss();
        }
        String id = pending.optString("id");
        shownPair = id;
        verifySubmitting = false;
        ImageButton more = new ImageButton(this);
        more.setImageResource(R.drawable.ic_share_more);
        more.setContentDescription("更多");
        more.setBackground(homeRipple(Color.TRANSPARENT,8));
        PhoneSheet sheet = new PhoneSheet(this,"核对验证码",more);
        verifySheet = sheet;

        TextView instruction = text("与「" + pending.optString("peer") + "」上的验证码一致后确认",14,false);
        instruction.setTextColor(HOME_MUTED);
        sheet.body.addView(instruction,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout panel = column();
        GradientDrawable panelBackground = background(0xffedf3f9,12);
        panelBackground.setStroke(dp(1),HOME_LINE);
        panel.setBackground(panelBackground);
        panel.setPadding(dp(12),dp(12),dp(12),dp(12));
        panel.setGravity(Gravity.CENTER);
        String code = pending.optString("code");
        if (code.length() == 6) code = code.substring(0,3) + " " + code.substring(3);
        TextView number = text(code,32,true);
        number.setLetterSpacing(.16f);
        number.setGravity(Gravity.CENTER);
        panel.addView(number);
        verifyTime = text("",13,false);
        verifyTime.setTextColor(HOME_MUTED);
        verifyTime.setGravity(Gravity.CENTER);
        panel.addView(verifyTime);
        appendSpace(sheet.body,panel,12,-2);

        LinearLayout options = column();
        options.setBackgroundColor(Color.TRANSPARENT);
        options.setPadding(dp(12),dp(8),dp(12),dp(8));
        TextView address = text("设备地址 · " + pending.optString("ip"),12,false);
        address.setTextColor(HOME_MUTED);
        options.addView(address);
        verifyRemember = new CheckBox(this);
        verifyRemember.setText("信任此设备，下次直接连接");
        verifyRemember.setTextColor(INK);
        verifyRemember.setTextSize(13);
        verifyRemember.setButtonTintList(ColorStateList.valueOf(PhoneHostView.ACCENT));
        options.addView(verifyRemember,new LinearLayout.LayoutParams(-1,-2));
        Button block = homeControl("屏蔽设备",0,false,view -> {
            if (id.equals(shownPair)) {
                discovery.cancel(id,true);
                shownPair = "";
                sheet.dialog.dismiss();
            }
        });
        options.addView(block,new LinearLayout.LayoutParams(-1,dp(44)));
        PopupWindow menu = new PopupWindow(options,
                Math.min(dp(270),getResources().getDisplayMetrics().widthPixels - dp(36)),-2,true);
        menu.setBackgroundDrawable(homeOutline(HOME_LINE,12));
        menu.setElevation(dp(8));
        menu.setOutsideTouchable(true);
        more.setOnClickListener(view -> menu.showAsDropDown(more,0,dp(3),Gravity.END));

        LinearLayout buttons = horizontal();
        Button cancel = homeControl("取消",0,false,view -> sheet.dialog.dismiss());
        LinearLayout.LayoutParams cancelSpace = new LinearLayout.LayoutParams(0,dp(46),1);
        cancelSpace.rightMargin = dp(10);
        buttons.addView(cancel,cancelSpace);
        verifyConfirm = homeControl("确认连接",0,true,view -> {
            if (verifySubmitting || !id.equals(shownPair)) return;
            boolean remember = verifyRemember.isChecked();
            verifySubmitting = true;
            verifyConfirm.setEnabled(false);
            verifyRemember.setEnabled(false);
            menu.dismiss();
            worker.execute(() -> {
                String error = null;
                try { discovery.confirm(id,remember); }
                catch (IOException failure) { error = failure.getMessage(); }
                String message = error;
                runOnUiThread(() -> {
                    if (!id.equals(shownPair)) return;
                    verifySubmitting = false;
                    if (message != null) toast(message);
                    updateDiscovery();
                });
            });
        });
        int[][] enabledStates = {{-android.R.attr.state_enabled},{}};
        StateListDrawable confirmFill = new StateListDrawable();
        confirmFill.addState(enabledStates[0],background(0xffe7edf1,10));
        confirmFill.addState(enabledStates[1],background(PhoneHostView.ACCENT,10));
        verifyConfirm.setBackground(new RippleDrawable(ColorStateList.valueOf(HOME_PRESS),confirmFill,null));
        verifyConfirm.setTextColor(new ColorStateList(enabledStates,new int[]{HOME_MUTED,Color.WHITE}));
        buttons.addView(verifyConfirm,new LinearLayout.LayoutParams(0,dp(46),1));
        appendSpace(sheet.body,buttons,12,-2);
        sheet.dialog.setOnDismissListener(d -> {
            menu.dismiss();
            if (id.equals(shownPair)) {
                discovery.cancel(id,false);
                shownPair = "";
            }
            if (verifySheet == sheet) verifySheet = null;
        });
        updateVerificationState(pending);
        sheet.show(null);
    }
    private PeerDiscovery.Share openNativeHost(PeerDiscovery.NetworkInfo network)throws IOException{
        if(isFinishing()||isDestroyed()||guestActive||hosted==null||network==null||!hosted.localIp().equals(network.address.getHostAddress()))throw new IOException("分享已结束");
        PhoneShareServer server=hosted;return new PeerDiscovery.Share(server.internalUrl(),server::listening,server::associate);
    }

    private void iconLabel(Button button, String label, int icon, int tint) {
        Drawable drawable = getDrawable(icon).mutate();
        drawable.setTint(tint);
        drawable.setBounds(0, 0, dp(18), dp(18));
        SpannableString title = new SpannableString("  " + label);
        title.setSpan(new ImageSpan(drawable, ImageSpan.ALIGN_BOTTOM), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        button.setText(title);
        button.setContentDescription(label);
    }

    private void applyBars(int color, boolean light) {
        Window window = getWindow();
        window.setStatusBarColor(color);
        window.setNavigationBarColor(light && Build.VERSION.SDK_INT < 26 ? INK : color);
        int flags = light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0;
        if (light && Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private void requestPhoneHost() {
        if (hosted != null) { showPhoneHost(); return; }
        if (Build.VERSION.SDK_INT <= 28
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, HOST_STORAGE_REQUEST);
            return;
        }
        if (startingHost) return;
        startingHost = true;
        connector.execute(() -> {
            PhoneShareServer session = null;
            try {
                HostAddress endpoint = hostAddress();
                if (endpoint != null) {
                    session = new PhoneShareServer(this, endpoint.address, endpoint.prefixLength, endpoint.wifi,true);
                    try { session.enableQr(); }
                    catch (IOException error) { android.util.Log.w("LanShare", "Cannot open QR listener", error); }
                }
            } catch (IOException | RuntimeException ignored) {}
            PhoneShareServer created = session;
            runOnUiThread(() -> {
                startingHost = false;
                if (isFinishing() || isDestroyed()) {
                    if (created != null) connectorClose(created);
                    return;
                }
                if (created == null) { toast("请先连接 Wi-Fi 或开启手机热点"); return; }
                hosted = created;
                nativeHostActive = true;
                showPhoneHost();
            });
        });
    }

    private static final class HostAddress {
        final InetAddress address;
        final int prefixLength;
        final boolean wifi;
        HostAddress(InetAddress address, int prefixLength, boolean wifi) {
            this.address = address;
            this.prefixLength = prefixLength;
            this.wifi = wifi;
        }
    }

    private HostAddress hostAddress() throws IOException {
        ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            LinkProperties properties = manager.getLinkProperties(network);
            if (caps == null || properties == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    || (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
            for (LinkAddress address : properties.getLinkAddresses()) {
                if (address.getAddress().getAddress().length == 4
                        && privateAddress(address.getAddress().getHostAddress())) {
                    return new HostAddress(address.getAddress(), address.getPrefixLength(), caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
                }
            }
        }
        Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface iface = interfaces.nextElement();
            String name = iface.getName();
            if (!(name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) || !iface.isUp()) continue;
            for (InterfaceAddress item : iface.getInterfaceAddresses()) {
                InetAddress address = item.getAddress();
                if (address != null && address.getAddress().length == 4 && item.getNetworkPrefixLength() > 0
                        && privateAddress(address.getHostAddress())) return new HostAddress(address, item.getNetworkPrefixLength(), true);
            }
        }
        return null;
    }

    private void showPhoneHost() {
        scanning = false;
        closeCamera();
        closeWeb();
        applyBars(PhoneHostView.SURFACE, true);
        hostView = new PhoneHostView(this, hosted, this::requestEndPhoneHost,
                this::pickHostFiles, () -> showDownloads(true), () -> discovery == null ? null : discovery.snapshot(),
                this::setNearbyDiscovery, entry -> {
                    if (entry.file != null) worker.execute(() -> openLocalFile(null, entry.file, PhoneShareStorage.mime(entry.name)));
                });
        setContentView(hostView);
    }

    private void setNearbyDiscovery(boolean enabled) {
        if (!nativeHostActive || discovery == null) return;
        if (enabled && !discovery.snapshot().optBoolean("ready")) {
            toast("附近设备直连暂不可用");
            return;
        }
        discovery.makeDiscoverable(enabled);
    }

    private void requestEndPhoneHost() {
        if (hosted == null) return;
        for (PhoneShareServer.Entry entry : hosted.entries()) {
            if (!"done".equals(entry.status)) {
                new android.app.AlertDialog.Builder(this).setTitle("结束分享？")
                        .setMessage("未完成的传输将停止，已保存的文件会保留。")
                        .setNegativeButton("继续分享", null)
                        .setPositiveButton("结束分享", (dialog, button) -> endPhoneHost()).show();
                return;
            }
        }
        endPhoneHost();
    }

    private void endPhoneHost() {
        PhoneShareServer session = hosted;
        PhoneShareServer previous = retiredHost;
        hosted = null;
        nativeHostActive = false;
        if(discovery!=null)discovery.endHosting();
        retiredHost = session;
        if (previous != null) connectorClose(previous);
        if (session != null) {
            session.stopAcceptingTransfers();
            worker.execute(session::end);
            new android.os.Handler(getMainLooper()).postDelayed(() -> {
                if (retiredHost == session) retiredHost = null;
                connectorClose(session);
            }, 5 * 60 * 1000L);
        }
        showHome();
    }

    private void connectorClose(PhoneShareServer session) {
        if (!connector.isShutdown()) connector.execute(session::close);
        else new Thread(session::close, "LanShare-Close").start();
    }

    private void pickHostFiles() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("*/*");
        picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(picker, HOST_FILE_REQUEST); }
        catch (ActivityNotFoundException ignored) { toast("无法打开文件选择器"); }
    }

    private void showAddressSheet() {
        PhoneSheet sheet = new PhoneSheet(this,"输入 IP 或链接");
        LinearLayout fields = sheet.body;
        EditText addressField = new EditText(this);
        addressField.setId(View.generateViewId());
        addressField.setTextColor(INK);
        addressField.setTextSize(16);
        addressField.setHintTextColor(HOME_MUTED);
        addressField.setHint("输入 IP 地址或粘贴分享链接");
        addressField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addressField.setSingleLine(true);
        addressField.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressField.setSelectAllOnFocus(true);
        addressField.setText(lastLink);
        addressField.setPadding(dp(10), dp(8), dp(10), dp(8));
        addressField.setMinHeight(dp(44));
        StateListDrawable outline = new StateListDrawable();
        outline.addState(new int[]{android.R.attr.state_focused}, homeOutline(HOME_ACCENT));
        outline.addState(new int[]{}, homeOutline(HOME_LINE));
        addressField.setBackground(outline);

        addressField.setContentDescription("连接地址");
        LinearLayout.LayoutParams fieldSpace = new LinearLayout.LayoutParams(-1, -2);
        fieldSpace.setMargins(0, dp(5), 0, dp(8));
        fields.addView(addressField, fieldSpace);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.END);
        Button paste = button("粘贴", false, view -> pasteLink(addressField));
        paste.setTextColor(HOME_MUTED);
        paste.setBackground(new RippleDrawable(ColorStateList.valueOf(HOME_PRESS), homeOutline(HOME_LINE), null));
        LinearLayout.LayoutParams pasteSpace = new LinearLayout.LayoutParams(-2, -2);
        pasteSpace.setMargins(0, 0, dp(8), 0);
        buttons.addView(paste, pasteSpace);

        Button submit = button("连接", true, view -> {
            if (connect(addressField.getText().toString())) sheet.dialog.dismiss();
        });
        StateListDrawable submitBackground = new StateListDrawable();
        submitBackground.addState(new int[]{-android.R.attr.state_enabled}, background(0xff6a798b, 8));
        submitBackground.addState(new int[]{}, homeRipple(HOME_ACCENT, 8));
        submit.setBackground(submitBackground);
        submit.setEnabled(!lastLink.isEmpty());
        addressField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                submit.setEnabled(!value.toString().trim().isEmpty());
            }
            @Override public void afterTextChanged(Editable value) {}
        });
        addressField.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            if (submit.isEnabled()) submit.performClick();
            return true;
        });
        buttons.addView(submit, new LinearLayout.LayoutParams(0,dp(46),1));
        fields.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        sheet.show(addressField);
    }

    private void pasteLink(EditText addressField) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = clipboard.getPrimaryClip();
        if (clip != null && clip.getItemCount() != 0) {
            addressField.setText(clip.getItemAt(0).coerceToText(this));
        }
    }

    private void hideAddressKeyboard() {
        View focused = getCurrentFocus();
        if (focused instanceof EditText) {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(focused.getWindowToken(), 0);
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

    private boolean connect(String raw) {
        Matcher link = LINK.matcher(raw.trim());
        String ip = raw.trim();
        if (ip.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) {
            if (!privateAddress(ip)) { toast("请输入有效的局域网 IP 地址"); return false; }
            PeerDiscovery service = discovery;
            if (service == null) { toast("IP 连接暂不可用，请扫码或粘贴完整链接"); return false; }
            boolean started = service.requestIp(ip);
            if (!started) { toast(service.snapshot().optString("error")); return false; }
            lastLink = ip;
            hideAddressKeyboard();
            updateDiscovery();
            return true;
        }
        if (!link.matches() || !privateAddress(link.group(1))) {
            toast("请输入局域网 IP 地址或完整分享链接");
            return false;
        }
        int port = Integer.parseInt(link.group(2));
        if (port < 1 || port > 65535) {
            toast("连接地址无效");
            return false;
        }
        connection = "http://" + link.group(1) + ":" + port + link.group(3);
        discoveredHostName = "";
        lastLink = connection;
        hideAddressKeyboard();
        scanning = false;
        closeCamera();
        showWeb();
        return true;
    }

    private void showWeb() {
        connectionProblem = false;
        closeWeb();
        guestActive = true;
        applyBars(Color.WHITE, true);
        getWindow().setNavigationBarColor(Build.VERSION.SDK_INT >= 26 ? PAPER : INK);
        LinearLayout screen = column();
        web = new WebView(this);
        WebView page = web;
        Runnable timeout = () -> showConnectionProblem(page, 0);
        web.setBackgroundColor(PAPER);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        String shareName=PhoneShareServer.nickname(this);
        if(secureRoutes.containsKey(connection)&&shareName.isEmpty())shareName=Build.MODEL;
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() +
                " LanShareAndroid/" + appVersion() + " LanShareNativeDownloads/1 LanShareNativeReconnect/1 LanShareNativeOpenFiles/1 LanShareNativeMessages/1" +
                " LanShareNativeLeave/1 LanShareDeviceId/" + PhoneShareServer.clientId(this) + " LanShareName/" + Uri.encode(shareName) +
                " LanShareHostName/" + Uri.encode(discoveredHostName));
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !request.isForMainFrame() || navigate(request.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return navigate(Uri.parse(url));
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (url.equals(pageConnection)) view.removeCallbacks(timeout);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame() && request.getUrl().toString().equals(pageConnection)) {
                    view.removeCallbacks(timeout);
                    view.post(() -> showConnectionProblem(view, 0));
                }
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                    WebResourceResponse response) {
                if (request.isForMainFrame() && request.getUrl().toString().equals(pageConnection)) {
                    view.removeCallbacks(timeout);
                    int status = response.getStatusCode();
                    view.post(() -> showConnectionProblem(view,status));
                }
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (("http".equals(url.getScheme()) || "https".equals(url.getScheme())) && !sameOrigin(url)) {
                    return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                }
                if ("GET".equals(request.getMethod()) && sameOrigin(url)) return bundledWebAsset(url.getPath());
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
        String requested = connection;
        WifiShareRelay secureRelay = secureRoutes.get(requested);
        if(secureRelay != null) {
            page.getSettings().setUserAgentString(page.getSettings().getUserAgentString()+" LanShareWifiDirect/1 LanShareSecure/1");
            pageConnection=secureRelay.url();
            pageOrigin="http://"+Uri.parse(pageConnection).getEncodedAuthority();
            page.postDelayed(timeout,INITIAL_CONNECTION_TIMEOUT);
            page.loadUrl(pageConnection);
            return;
        }
        WifiRoute prior = wifiRoutes.get(requested);
        connector.execute(() -> {
            WifiRoute selected = findWifiRoute(requested, prior);
            if (selected == null) {
                if (prior != null && prior.network == null) selected = prior;
                else try {
                    selected = new WifiRoute(null, new WifiShareRelay(new URL(requested), SocketFactory.getDefault()));
                } catch (IOException ignored) {}
            }
            WifiRoute wifi = selected;
            runOnUiThread(() -> {
                if (web != page) {
                    if (wifi != null && wifi != prior) wifi.relay.close();
                    return;
                }
                if (wifi != null) {
                    if (wifi != prior) {
                        WifiRoute previous = wifiRoutes.put(requested, wifi);
                        if (previous != null) previous.relay.close();
                    }
                    page.getSettings().setUserAgentString(page.getSettings().getUserAgentString()
                            + " LanShareWifiDirect/1");
                }
                pageConnection = wifi == null ? requested : wifi.relay.url();
                pageOrigin = "http://" + Uri.parse(pageConnection).getEncodedAuthority();
                page.postDelayed(timeout, INITIAL_CONNECTION_TIMEOUT);
                page.loadUrl(pageConnection);
            });
        });
    }

    private static final class WifiRoute {
        final Network network;
        final WifiShareRelay relay;

        WifiRoute(Network network, WifiShareRelay relay) {
            this.network = network;
            this.relay = relay;
        }
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
            return "0";
        }
    }

    private WifiRoute findWifiRoute(String requested, WifiRoute prior) {
        try {
            URL endpoint = new URL(requested);
            byte[] computer = InetAddress.getByName(endpoint.getHost()).getAddress();
            ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network active = manager.getActiveNetwork();
            for (Network network : manager.getAllNetworks()) {
                NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
                LinkProperties properties = manager.getLinkProperties(network);
                if (capabilities == null || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        || properties == null || !onWifiSubnet(computer, properties)) continue;
                if (network.equals(active)) return null;
                HttpURLConnection probe = (HttpURLConnection) network.openConnection(endpoint, Proxy.NO_PROXY);
                try {
                    probe.setRequestMethod("HEAD");
                    probe.setInstanceFollowRedirects(false);
                    probe.setConnectTimeout(2600);
                    probe.setReadTimeout(2600);
                    if (probe.getResponseCode() < 200) return null;
                } finally {
                    probe.disconnect();
                }
                Log.i("LanShare", "Wi-Fi reached the computer");
                if (prior != null && prior.network.equals(network)) return prior;
                return new WifiRoute(network, new WifiShareRelay(endpoint, network.getSocketFactory()));
            }
        } catch (IOException | RuntimeException failure) {
            Log.i("LanShare", "Wi-Fi connection unavailable: " + failure.getClass().getSimpleName());
        }
        return null;
    }

    private static boolean onWifiSubnet(byte[] destination, LinkProperties properties) {
        for (LinkAddress address : properties.getLinkAddresses()) {
            byte[] local = address.getAddress().getAddress();
            int bits = address.getPrefixLength();
            if (local.length != 4 || destination.length != 4 || bits == 0) continue;
            boolean matches = true;
            for (int i = 0; i < local.length && bits > 0; i++, bits -= 8) {
                int mask = 0xff << (8 - Math.min(bits, 8));
                if (((local[i] ^ destination[i]) & mask) != 0) {
                    matches = false;
                    break;
                }
            }
            if (matches) return true;
        }
        return false;
    }

    private void showConnectionProblem(WebView page, int status) {
        if (web != page) return;
        String session = pageConnection;
        closeWeb();
        connectionProblem = true;
        getWindow().setNavigationBarColor(Build.VERSION.SDK_INT >= 26 ? Color.WHITE : INK);
        if (status == HttpURLConnection.HTTP_NOT_FOUND || status == HttpURLConnection.HTTP_GONE) {
            showEndedShare(status == HttpURLConnection.HTTP_GONE,session);
            return;
        }
        LinearLayout screen = column();
        screen.setBackgroundColor(Color.WHITE);
        screen.addView(toolbar("局域网分享", false, true));
        addHomeDivider(screen);

        LinearLayout panel = column();
        panel.setBackgroundColor(Color.WHITE);
        panel.setPadding(dp(16), dp(27), dp(16), dp(24));
        TextView title = text("暂时连不上电脑",24,true);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        panel.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView detail = text("确认对方正在分享。使用 VPN 时，请允许访问局域网。",14,false);
        detail.setTextColor(HOME_MUTED);
        LinearLayout.LayoutParams detailSpace = new LinearLayout.LayoutParams(-1, -2);
        detailSpace.topMargin = dp(6);
        detailSpace.bottomMargin = dp(19);
        panel.addView(detail, detailSpace);

        Button primary = button("重试",true,view -> showWeb());
        primary.setBackground(homeRipple(HOME_ACCENT, 9));
        panel.addView(primary, new LinearLayout.LayoutParams(-1, -2));
        Button reconnect = button("重新连接",false,view -> returnToPairing());
        reconnect.setTextColor(HOME_ACCENT);
        reconnect.setBackground(homeRipple(Color.TRANSPARENT,9));
        reconnect.setStateListAnimator(null);
        appendSpace(panel,reconnect,7,-2);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel, new ScrollView.LayoutParams(-1, -2));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(screen);
    }

    private void showEndedShare(boolean ended,String session) {
        LinearLayout screen = column();
        screen.setBackgroundColor(PhoneHostView.SURFACE);
        LinearLayout bar = toolbar("局域网分享",false,true);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.app_icon);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.addView(logo,0,new LinearLayout.LayoutParams(dp(32),dp(32)));
        bar.getChildAt(1).setPadding(dp(10),0,0,0);
        screen.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        addHomeDivider(screen);

        LinearLayout card = column();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(18),dp(22),dp(18),dp(22));
        card.setBackground(homeOutline(HOME_LINE,18));
        card.setElevation(dp(2));
        ImageView state = new ImageView(this);
        state.setImageResource(R.drawable.ic_share_ended);
        state.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        state.setBackground(background(0xffe7efff,12));
        state.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(state,new LinearLayout.LayoutParams(dp(53),dp(48)));
        TextView title = text(ended ? "对方已结束分享" : "连接码已失效",20,true);
        title.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        appendSpace(card,title,13,-2);
        Button join = homeControl("返回加入分享",0,true,view -> exitGuest(session));
        join.setMinimumWidth(dp(156));
        join.setBackground(homeRipple(HOME_ACCENT,10));
        LinearLayout.LayoutParams joinSpace = new LinearLayout.LayoutParams(-2,dp(46));
        joinSpace.topMargin = dp(16);
        card.addView(join,joinSpace);

        FrameLayout body = new FrameLayout(this);
        body.setPadding(dp(18),dp(18),dp(18),dp(34));
        int width = Math.min(dp(420),getResources().getDisplayMetrics().widthPixels - dp(36));
        body.addView(card,new FrameLayout.LayoutParams(width,-2,Gravity.CENTER));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(screen);
    }

    private void returnToPairing() {
        lastLink = "";
        showHome();
    }

    private boolean sameOrigin(Uri target) {
        String allowed = pageOrigin;
        return allowed != null && allowed.equals(target.getScheme() + "://" + target.getEncodedAuthority());
    }

    private WebResourceResponse bundledWebAsset(String path) {
        String contentType;
        if ("/app.js".equals(path) || "/qr.js".equals(path)) contentType = "text/javascript";
        else if ("/app.css".equals(path)) contentType = "text/css";
        else if ("/icon.svg".equals(path)) contentType = "image/svg+xml";
        else return null;
        try { return new WebResourceResponse(contentType, "utf-8", getAssets().open("lan-web-" + path.substring(1))); }
        catch (IOException error) { return null; }
    }

    private boolean navigate(Uri target) {
        String url = target.toString();
        String session = pageConnection;
        if (session == null || web == null) return true;
        if (session.equals(url)) return false;
        if (url.equals(session + "/reconnect")) {
            web.post(this::returnToPairing);
        } else if (url.equals(session + "/leave?upload=0") || url.equals(session + "/leave?upload=1")) {
            askToLeave(web, session, url.endsWith("=1"));
        } else if (url.equals(session + "/downloads")) {
            showDownloads();
        } else if (url.startsWith(session + "/message-nickname#")) {
            String nickname = target.getFragment();
            if (PhoneShareServer.validNickname(nickname)) PhoneShareServer.saveNickname(this, nickname);
        } else if (url.startsWith(session + "/copy-message#")) {
            String text = target.getFragment();
            if (text != null && text.length() <= 4000 && !text.isEmpty()) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("局域网消息", text));
                toast("已复制");
            }
        } else if (url.startsWith(session + "/open-received/")) {
            String id = url.substring((session + "/open-received/").length());
            if (FILE_ID.matcher(id).matches()) openReceived(web, id, session + "/api/download/" + id, connection + "/api/download/" + id);
        } else if (url.startsWith(session + "/open-sent/")) {
            String token = url.substring((session + "/open-sent/").length());
            if (FILE_ID.matcher(token).matches()) openSent(web, pickedSources.get(token));
        } else if (validDownload(url)) {
            queueDownloads(Collections.singletonList(url));
        } else if (sameOrigin(target) && target.getFragment() != null &&
                url.startsWith(session + "/batch#")) {
            List<String> batch = new ArrayList<>();
            for (String id : target.getFragment().split(",")) {
                if (FILE_ID.matcher(id).matches()) batch.add(session + "/api/download/" + id);
            }
            queueDownloads(batch);
        }
        return true;
    }

    private boolean validDownload(String url) {
        String prefix = pageConnection + "/api/download/";
        return pageConnection != null && url.startsWith(prefix) && FILE_ID.matcher(url.substring(prefix.length())).matches();
    }

    private void queueDownloads(List<String> urls) {
        if (urls.isEmpty() || guestLeavePending) return;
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
                String page = pageConnection;
                if (page == null || !url.startsWith(page + "/api/download/")) break;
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

    private List<Long> activeDownloads(String session) {
        DownloadManager downloads = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        DownloadManager.Query query = new DownloadManager.Query().setFilterByStatus(
                DownloadManager.STATUS_PENDING | DownloadManager.STATUS_RUNNING | DownloadManager.STATUS_PAUSED);
        try (Cursor rows = downloads.query(query)) {
            if (rows == null) return Collections.emptyList();
            int source = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_URI);
            int id = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_ID);
            List<Long> ids = new ArrayList<>();
            while (rows.moveToNext()) {
                String url = rows.getString(source);
                if (url != null && url.startsWith(session + "/api/download/")) ids.add(rows.getLong(id));
            }
            return ids;
        } catch (RuntimeException error) {
            return Collections.emptyList();
        }
    }

    private void askToLeave(WebView page, String session, boolean uploading) {
        if (guestLeavePending) return;
        guestLeavePending = true;
        worker.execute(() -> {
            boolean receiving = !activeDownloads(session).isEmpty();
            runOnUiThread(() -> {
                if (page != web || !session.equals(pageConnection)) return;
                if (!uploading && !receiving) {
                    exitGuest(session);
                    return;
                }
                new android.app.AlertDialog.Builder(this).setTitle("退出分享？")
                        .setMessage("未完成的传输将停止，已保存的文件会保留。")
                        .setNegativeButton("继续传输", (dialog, button) -> guestLeavePending = false)
                        .setOnCancelListener(dialog -> guestLeavePending = false)
                        .setPositiveButton("退出分享", (dialog, button) -> exitGuest(session)).show();
            });
        });
    }

    private void exitGuest(String session) {
        WifiShareRelay secure = secureRoutes.remove(connection);
        WifiRoute wifi = wifiRoutes.remove(connection);
        String client = PhoneShareServer.clientId(this);
        connection = null;
        discoveredHostName = "";
        lastLink = "";
        pendingDownloads.clear();
        showJoin();
        worker.execute(() -> {
            try {
                HttpURLConnection request = (HttpURLConnection) new URL(session + "/api/leave?client=" + client).openConnection(Proxy.NO_PROXY);
                try {
                    request.setRequestMethod("POST");
                    request.setInstanceFollowRedirects(false);
                    request.setConnectTimeout(1500);
                    request.setReadTimeout(1500);
                    request.getResponseCode();
                } finally { request.disconnect(); }
            } catch (IOException | RuntimeException ignored) {
                // The host expires disconnected devices when it cannot receive the leave notification.
            } finally {
                if (secure != null) secure.close();
                if (wifi != null) wifi.relay.close();
            }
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
        request.setMimeType(fileMimeType(null, target));
        request.setAllowedOverRoaming(false);
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "局域网分享/" + target);
        long download = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(request);
        if ("127.0.0.1".equals(Uri.parse(url).getHost())) {
            String id = Uri.parse(url).getLastPathSegment();
            getSharedPreferences("wifi-downloads", MODE_PRIVATE).edit().putLong(id, download).apply();
        }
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
        showDownloads(false);
    }

    private void showDownloads(boolean fromHostMenu) {
        Intent downloads = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
        try {
            if (fromHostMenu) startActivityForResult(downloads,HOST_DOWNLOADS_REQUEST);
            else startActivity(downloads);
        } catch (RuntimeException ignored) {
            toast("在文件管理器中打开「下载 / 局域网分享」");
            if (fromHostMenu && hostView != null) hostView.restoreConnectionMenu();
        }
    }

    private void openReceived(WebView page, String fileId, String source, String originalSource) {
        worker.execute(() -> {
            DownloadManager downloads = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            long previous = getSharedPreferences("wifi-downloads", MODE_PRIVATE).getLong(fileId, -1);
            boolean stillSaving = false;
            try (Cursor records = downloads.query(new DownloadManager.Query())) {
                if (records != null) {
                    int urlColumn = records.getColumnIndexOrThrow(DownloadManager.COLUMN_URI);
                    int statusColumn = records.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS);
                    int idColumn = records.getColumnIndexOrThrow(DownloadManager.COLUMN_ID);
                    int titleColumn = records.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE);
                    while (records.moveToNext()) {
                        String recorded = records.getString(urlColumn);
                        long id = records.getLong(idColumn);
                        if (!source.equals(recorded) && !originalSource.equals(recorded) && id != previous) continue;
                        int status = records.getInt(statusColumn);
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            Uri file = downloads.getUriForDownloadedFile(id);
                            if (file == null) continue;
                            String type = fileMimeType(downloads.getMimeTypeForDownloadedFile(id),
                                    records.getString(titleColumn));
                            openLocalFile(page, file, type);
                            return;
                        }
                        if (status != DownloadManager.STATUS_FAILED) stillSaving = true;
                    }
                }
            } catch (RuntimeException ignored) {
                fileNotice(page, "暂时无法读取下载记录");
                return;
            }
            fileNotice(page, stillSaving ? "文件还在保存，请稍后再打开" : "下载记录中没有找到这份文件");
        });
    }

    private void openSent(WebView page, Uri file) {
        if (file == null) {
            fileNotice(page, "找不到发送时选中的文件");
            return;
        }
        worker.execute(() -> {
            String type;
            String name = null;
            try {
                type = getContentResolver().getType(file);
                if (TextUtils.isEmpty(type) || BINARY_MIME.equals(type)) {
                    try (Cursor info = getContentResolver().query(file,
                            new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (info != null && info.moveToFirst()) name = info.getString(0);
                    }
                }
            } catch (RuntimeException ignored) {
                fileNotice(page, "文件已移动、删除或无法读取");
                return;
            }
            openLocalFile(page, file, fileMimeType(type, name));
        });
    }

    private String fileMimeType(String knownType, String name) {
        if (!TextUtils.isEmpty(knownType) && !BINARY_MIME.equals(knownType)) return knownType;
        int dot = name == null ? -1 : name.lastIndexOf('.');
        if (dot < 0) return BINARY_MIME;
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type == null ? BINARY_MIME : type;
    }

    private void openLocalFile(WebView page, Uri file, String type) {
        try (AssetFileDescriptor readable = getContentResolver().openAssetFileDescriptor(file, "r")) {
            if (readable == null) throw new IOException("File unavailable");
        } catch (IOException | RuntimeException ignored) {
            fileNotice(page, "文件已移动、删除或无法读取");
            return;
        }
        runOnUiThread(() -> {
            if (web != page) return;
            Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(file, type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(view);
            } catch (ActivityNotFoundException ignored) {
                toast("手机上没有可打开此类文件的应用");
            } catch (RuntimeException ignored) {
                toast("暂时无法打开这份文件");
            }
        });
    }

    private void fileNotice(WebView page, String message) {
        runOnUiThread(() -> {
            if (web == page) toast(message);
        });
    }

    private void requestScan() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) showScanner();
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
    }

    private void showScanner() {
        hostView = null;
        scanning = true;
        applyBars(0xff191f24, false);
        FrameLayout preview = new FrameLayout(this);
        preview.setBackgroundColor(Color.BLACK);
        SurfaceView surface = new SurfaceView(this);
        preview.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        preview.addView(new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private float scanProgress = .5f;
            private final ValueAnimator sweep = ValueAnimator.ofFloat(0f, 1f);
            {
                sweep.setDuration(2400);
                sweep.setInterpolator(new LinearInterpolator());
                sweep.setRepeatCount(ValueAnimator.INFINITE);
                sweep.addUpdateListener(animation -> {
                    scanProgress = (float) animation.getAnimatedValue();
                    invalidate();
                });
            }

            private void updateSweep() {
                boolean visible = isAttachedToWindow() && getWindowVisibility() == VISIBLE && scanning;
                boolean motion = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
                if (visible && motion) {
                    if (!sweep.isStarted()) sweep.start();
                } else {
                    sweep.cancel();
                    scanProgress = .5f;
                    invalidate();
                }
            }

            @Override protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                updateSweep();
            }

            @Override protected void onWindowVisibilityChanged(int visibility) {
                super.onWindowVisibilityChanged(visibility);
                if (sweep != null) updateSweep();
            }

            @Override protected void onDetachedFromWindow() {
                sweep.cancel();
                super.onDetachedFromWindow();
            }

            @Override protected void onDraw(Canvas canvas) {
                float edge = Math.min(getWidth(), getHeight()) * 0.65f;
                float x = (getWidth() - edge) / 2;
                float y = (getHeight() - edge) / 2 - dp(13);
                float radius = dp(15);
                Path shade = new Path();
                shade.setFillType(Path.FillType.EVEN_ODD);
                shade.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
                shade.addRoundRect(new RectF(x, y, x + edge, y + edge), radius, radius, Path.Direction.CW);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xad10171b);
                canvas.drawPath(shade, paint);
                paint.setColor(Color.WHITE);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(dp(2));
                Path corner = new Path();
                corner.moveTo(x, y + dp(24));
                corner.lineTo(x, y + radius);
                corner.quadTo(x, y, x + radius, y);
                corner.lineTo(x + dp(24), y);
                for (int rotation = 0; rotation < 4; rotation++) {
                    canvas.save();
                    canvas.rotate(rotation * 90, x + edge / 2, y + edge / 2);
                    canvas.drawPath(corner, paint);
                    canvas.restore();
                }
                float inset = dp(11);
                float lineY = y + inset + (edge - 2 * inset) * scanProgress;
                float opacity = Math.min(1f, Math.min(scanProgress, 1f - scanProgress) * 8f);
                canvas.save();
                canvas.clipRect(x + inset, y + inset, x + edge - inset, y + edge - inset);
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new LinearGradient(0, lineY - dp(28), 0, lineY, 0x00afdafa,
                        Color.argb((int) (52 * opacity), 175, 218, 250), Shader.TileMode.CLAMP));
                canvas.drawRect(x + inset, lineY - dp(28), x + edge - inset, lineY, paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(Color.argb((int) (235 * opacity), 175, 218, 250));
                canvas.drawLine(x + inset, lineY, x + edge - inset, lineY, paint);
                canvas.restore();
            }
        }, new FrameLayout.LayoutParams(-1, -1));
        TextView scannerTitle = text("扫一扫", 17, true);
        scannerTitle.setTextColor(Color.WHITE);
        scannerTitle.setGravity(Gravity.CENTER);
        preview.addView(scannerTitle, new FrameLayout.LayoutParams(-1, dp(53), Gravity.TOP));
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back_share);
        back.setColorFilter(Color.WHITE);
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setContentDescription(joinRoot==null?"返回首页":"返回加入分享");
        back.setBackground(homeRipple(0x99131b21, 22));
        back.setFocusable(true);
        back.setOnClickListener(view -> {if(joinRoot!=null)showJoin();else showHome();});
        FrameLayout.LayoutParams backSpace = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.START);
        backSpace.leftMargin = dp(12);
        backSpace.topMargin = dp(5);
        preview.addView(back, backSpace);
        TextView guide = text("对准电脑或手机上的连接码", 14, false);
        guide.setTextColor(Color.WHITE);
        guide.setGravity(Gravity.CENTER);
        preview.addView(guide, new FrameLayout.LayoutParams(-1, dp(37), Gravity.CENTER));
        preview.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) ->
                guide.setTranslationY(Math.min(view.getWidth(), view.getHeight()) * 0.325f + dp(22)));
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder holder) { openCamera(holder); }
            @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}
            @Override public void surfaceDestroyed(SurfaceHolder holder) { closeCamera(); }
        });
        setContentView(preview);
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
        guestActive = false;
        guestLeavePending = false;
        pageConnection = null;
        pageOrigin = null;
        pickedSources.clear();
        if (chooser != null) {
            chooser.onReceiveValue(null);
            chooser = null;
        }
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
        if (request == HOST_STORAGE_REQUEST && allowed) requestPhoneHost();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request == HOST_DOWNLOADS_REQUEST) {
            if (hostView != null) hostView.restoreConnectionMenu();
            return;
        }
        if (request == AppUpdater.INSTALL_PERMISSION) { updater.permissionResult(); return; }
        if (request != HOST_FILE_REQUEST && (request != FILE_REQUEST || chooser == null)) return;
        List<Uri> files = new ArrayList<>();
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) files.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) files.add(data.getData());
        }
        files.removeAll(Collections.singleton(null));
        if (request == HOST_FILE_REQUEST) {
            PhoneShareServer session = hosted;
            if (session != null && !files.isEmpty()) worker.execute(() -> {
                for (Uri file : files) {
                    try { PhoneShareStorage.offer(getContentResolver(), session, file); }
                    catch (IOException | RuntimeException failure) {
                        runOnUiThread(() -> toast("部分文件无法读取"));
                    }
                }
            });
            return;
        }
        ValueCallback<Uri[]> resultCallback = chooser;
        chooser = null;
        WebView page = web;
        if (page == null || files.isEmpty()) {
            resultCallback.onReceiveValue(null);
            return;
        }
        JSONArray tokens = new JSONArray();
        for (Uri file : files) {
            if (!"content".equals(file.getScheme())) {
                tokens.put("");
                continue;
            }
            String token = UUID.randomUUID().toString().replace("-", "");
            pickedSources.put(token, file);
            tokens.put(token);
        }
        // Pass only opaque tokens, in the same order as the WebView's chosen files.
        page.evaluateJavascript("window.lanSharePickedFileTokens = " + tokens, ignored ->
                resultCallback.onReceiveValue(web == page ? files.toArray(new Uri[0]) : null));
    }

    @Override protected void onPause() {
        super.onPause();
        if(discovery!=null)discovery.foreground(false);
        if (scanning) closeCamera();
    }
    @Override protected void onResume() {
        super.onResume();
        if(discovery!=null)discovery.foreground(true);
        if (scanning && camera == null) showScanner();
        updateHomeNetwork();
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) updateHomeNetwork();
    }
    @Override public void onBackPressed() {
        if(scanning && joinRoot!=null)showJoin();
        else if(web!=null){
            WebView page = web;
            page.evaluateJavascript("typeof lanShareGuestBack === 'function' && lanShareGuestBack()", result -> {
                if (page == web && !"true".equals(result)) showJoin();
            });
        }
        else if (hostView != null && hostView.isShown()) requestEndPhoneHost();
        else if (managerRoot != null && managerRoot.isShown()) showSettings();
        else if ((settingsRoot != null && settingsRoot.isShown()) || (joinRoot!=null&&joinRoot.isShown()) || scanning || connectionProblem) showHome();
        else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        dismissManagerMenu();
        if (browserDialog != null) browserDialog.dismiss();
        discoveryHandler.removeCallbacks(discoveryTick);
        discoveryHandler.removeCallbacks(joinSearchFinished);
        if(discovery!=null)connector.execute(discovery::close);
        if(verifySheet!=null){shownPair="";verifySheet.dialog.dismiss();}
        if (updater != null) updater.close();
        closeCamera();
        closeWeb();
        if (hosted != null) { hosted.stopAcceptingTransfers(); connectorClose(hosted); }
        if (retiredHost != null) connectorClose(retiredHost);
        connector.shutdown();
        for (WifiRoute wifi : wifiRoutes.values()) wifi.relay.close();
        for(WifiShareRelay relay:secureRoutes.values())relay.close();
        worker.shutdownNow();
        super.onDestroy();
    }
}
