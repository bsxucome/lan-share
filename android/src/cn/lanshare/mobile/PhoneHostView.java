package cn.lanshare.mobile;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.RotateDrawable;
import android.os.Handler;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONObject;

final class PhoneHostView extends LinearLayout {
    static final int SURFACE = 0xfff5f7f9;
    static final int INK = 0xff172b3b;
    static final int ACCENT = 0xff233d52;
    private static final int MUTED = 0xff51616e;
    private static final int RULE = 0xffd9e0e5;
    private static final int END_SHARE = 0xff963e40;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final PhoneShareServer share;
    private final Runnable end;
    private final Runnable pick;
    private final Runnable downloads;
    private final Supplier<JSONObject> discovery;
    private final Consumer<Boolean> setNearbyDiscovery;
    interface EntryAction { void open(PhoneShareServer.Entry entry); }
    private final EntryAction open;
    private final Handler updates = new Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = this::update;
    private boolean waiting;
    private boolean sending;
    private boolean messaging;
    private String messageDraft = "";
    private Button messageTab;
    private TextView messageBadge;
    private Button receiveTab;
    private TextView receiveBadge;
    private ScrollView messageScroll;
    private int largestHeight;
    private NearbyGuide waitingGuide;
    private TextView waitingIp;
    private PhoneSheet shareSheet;
    private NearbyGuide shareGuide;
    private PopupWindow connectionMenu;
    private boolean connectionMenuRestorePending;
    private ScrollView deviceScroll;
    private String deviceSignature = "";
    private Button connectionButton;
    private LinearLayout rows;
    private String rendered = "";

    PhoneHostView(Context context, PhoneShareServer share, Runnable end, Runnable pick,
            Runnable downloads, Supplier<JSONObject> discovery, Consumer<Boolean> setNearbyDiscovery, EntryAction open) {
        super(context);
        this.share = share;
        this.end = end;
        this.pick = pick;
        this.downloads = downloads;
        this.discovery = discovery;
        this.setNearbyDiscovery = setNearbyDiscovery;
        this.open = open;
        setOrientation(VERTICAL);
        setBackgroundColor(SURFACE);
        if (share.linked() || !share.entries().isEmpty()) showTransfers();
        else showWaiting();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        update();
    }

    @Override protected void onDetachedFromWindow() {
        updates.removeCallbacks(tick);
        if (shareSheet != null) shareSheet.dialog.dismiss();
        if (connectionMenu != null) connectionMenu.dismiss();
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && connectionMenuRestorePending) post(this::restoreConnectionMenuIfReady);
    }

    void restoreConnectionMenu() {
        connectionMenuRestorePending = true;
        post(this::restoreConnectionMenuIfReady);
    }

    private void restoreConnectionMenuIfReady() {
        if (!connectionMenuRestorePending || !isAttachedToWindow() || !hasWindowFocus() || waiting
                || shareSheet != null || connectionMenu != null || !connectionButton.isShown()) return;
        connectionMenuRestorePending = false;
        showConnectionMenu();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        if (width != oldWidth) largestHeight = height;
        largestHeight = Math.max(largestHeight,height);
        post(this::updateKeyboardLayout);
    }

    private void updateKeyboardLayout() {
        if (waiting || !messaging || messageScroll == null) return;
        boolean typing = messaging && largestHeight - getHeight() > dp(90);
        if (typing) messageScroll.post(() -> { if(messageScroll != null && messaging) messageScroll.scrollTo(0,rows.getHeight()); });
    }

    private void update() {
        if (!waiting && getWindowVisibility() == VISIBLE) {
            if (messaging) share.markHostMessagesRead();
            else if (!sending) share.markHostFilesRead();
        }
        if (waiting && share.linked()) showTransfers();
        if (waiting) {
            waitingIp.setVisibility(canJoinByIp() ? VISIBLE : GONE);
            if (waitingGuide.isShown()) waitingGuide.refresh();
        } else {
            List<PhoneShareServer.Peer> peers = share.connectedPeers();
            updateConnectionButton(peers.size());
            if (connectionMenu != null) updateDeviceList(peers);
            if (shareGuide != null && shareGuide.isShown()) shareGuide.refresh();
            updateRows();
            styleTabBadges();
        }
        updates.postDelayed(tick, 650);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView label(String text, int size, boolean strong) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(INK);
        if (strong) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable block(int color, int radius, boolean border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (border) drawable.setStroke(dp(1), RULE);
        return drawable;
    }

    private Button button(String name, boolean primary, Runnable action) {
        Button view = new Button(getContext());
        view.setText(name);
        view.setTextColor(primary ? Color.WHITE : INK);
        view.setTextSize(14);
        view.setAllCaps(false);
        view.setMinHeight(dp(44));
        view.setMinimumWidth(dp(44));
        view.setStateListAnimator(null);
        view.setPadding(dp(12), dp(4), dp(12), dp(4));
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25233d52),
                block(primary ? ACCENT : Color.WHITE, 10, !primary), null));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private FrameLayout header(String title) {
        FrameLayout header = new FrameLayout(getContext());
        TextView text = label(title, 17, true);
        text.setGravity(Gravity.CENTER);
        header.addView(text, new FrameLayout.LayoutParams(-1, -1));
        ImageView back = new ImageView(getContext());
        back.setImageResource(R.drawable.ic_back_share);
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setContentDescription("结束分享并返回首页");
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25233d52), null, block(Color.WHITE, 22, false)));
        back.setOnClickListener(v -> end.run());
        back.setFocusable(true);
        FrameLayout.LayoutParams backSpace = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START | Gravity.CENTER_VERTICAL);
        backSpace.leftMargin = dp(12);
        header.addView(back, backSpace);
        return header;
    }

    private void showWaiting() {
        waiting = true;
        removeAllViews();
        FrameLayout top = header("分享中");
        Button finish = button("结束分享",false,end);
        FrameLayout.LayoutParams finishSpace = new FrameLayout.LayoutParams(-2,dp(44),Gravity.END|Gravity.CENTER_VERTICAL);
        finishSpace.rightMargin = dp(12);
        top.addView(finish,finishSpace);
        addView(top,new LayoutParams(-1,dp(58)));

        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        LinearLayout center = new LinearLayout(getContext());
        center.setGravity(Gravity.CENTER);
        center.setPadding(dp(16),dp(16),dp(16),dp(24));
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(16),dp(22),dp(16),dp(16));
        card.setBackground(block(Color.WHITE,20,true));
        int width = Math.min(dp(410), getResources().getDisplayMetrics().widthPixels-dp(32));
        TextView heading = label("扫码加入分享",23,true);
        heading.setGravity(Gravity.CENTER);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        addSpaced(card,heading,0,-2);
        TextView help = label("两台设备需连接同一局域网",14,false);
        help.setGravity(Gravity.CENTER);
        help.setTextColor(MUTED);
        addSpaced(card,help,6,-2);
        if (share.secureOnly()) {
            addSpaced(card,button("启用二维码",false,() -> withQr(this::showWaiting)),12,dp(44));
        } else {
            int length = Math.min(dp(210),width-dp(32));
            LayoutParams qrSpace = new LayoutParams(length,length);
            qrSpace.topMargin = dp(12);
            card.addView(qrImage(length),qrSpace);
        }
        waitingIp = ipControl();
        addSpaced(card,waitingIp,6,dp(44));
        addWaitingOptions(card);
        center.addView(card,new LayoutParams(width,-2));
        scroll.addView(center,new ScrollView.LayoutParams(-1,-2));
        addView(scroll,new LayoutParams(-1,0,1));
    }

    private void addWaitingOptions(LinearLayout card) {
        LinearLayout options = new LinearLayout(getContext());
        options.setOrientation(VERTICAL);
        options.setVisibility(GONE);
        LinearLayout methods = new LinearLayout(getContext());
        methods.setOrientation(VERTICAL);
        methods.setMeasureWithLargestChildEnabled(true);
        LinearLayout nearby = waitingMethod("附近设备直连","从另一台设备的列表加入",R.drawable.ic_share_devices);
        ImageView chevron = new ImageView(getContext());
        chevron.setImageResource(R.drawable.ic_chevron_right);
        chevron.setColorFilter(ACCENT);
        nearby.addView(chevron,new LayoutParams(dp(17),dp(17)));
        LinearLayout copy = waitingMethod("复制地址","在另一台设备粘贴",R.drawable.ic_copy_message);
        copy.setOnClickListener(v -> copyAddress());
        copy.setEnabled(!share.secureOnly());
        if (!copy.isEnabled()) copy.setAlpha(0.5f);
        methods.addView(nearby,new LayoutParams(-1,-2,1));
        LayoutParams copySpace = new LayoutParams(-1,-2,1);
        copySpace.topMargin = dp(8);
        methods.addView(copy,copySpace);
        options.addView(methods,new LayoutParams(-1,-2));

        waitingGuide = new NearbyGuide(false);
        addSpaced(options,waitingGuide,8,-2);
        nearby.setOnClickListener(v -> {
            boolean expanded = waitingGuide.getVisibility() != VISIBLE;
            nearby.setSelected(expanded);
            chevron.setRotation(expanded ? 90 : 0);
            if (expanded) waitingGuide.open();
            else waitingGuide.setVisibility(GONE);
        });
        Drawable down = getContext().getDrawable(R.drawable.ic_chevron_down).mutate();
        down.setTint(MUTED);
        RotateDrawable arrow = new RotateDrawable();
        arrow.setDrawable(down);
        arrow.setFromDegrees(0);
        arrow.setToDegrees(180);
        arrow.setBounds(0,0,dp(16),dp(16));
        Button toggle = button("其他加入方式",false,() -> {
            boolean expanded = options.getVisibility() != VISIBLE;
            options.setVisibility(expanded ? VISIBLE : GONE);
            arrow.setLevel(expanded ? 10000 : 0);
            if (!expanded && nearby.isSelected()) nearby.performClick();
        });
        toggle.setTextColor(MUTED);
        toggle.setBackground(new RippleDrawable(ColorStateList.valueOf(0x18233d52),block(Color.WHITE,10,false),null));
        toggle.setCompoundDrawablePadding(dp(5));
        toggle.setCompoundDrawables(null,null,arrow,null);
        LayoutParams toggleSpace = new LayoutParams(-2,-2);
        toggleSpace.topMargin = dp(6);
        card.addView(toggle,toggleSpace);
        addSpaced(card,options,6,-2);
    }

    private void revealGuide(View guide) {
        ViewTreeObserver observer = guide.getViewTreeObserver();
        observer.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                if (observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
                if (guide.isShown()) {
                    guide.requestRectangleOnScreen(new Rect(0,0,guide.getWidth(),guide.getHeight()),true);
                }
            }
        });
    }

    private LinearLayout waitingMethod(String title,String description,int icon) {
        LinearLayout option = new LinearLayout(getContext());
        option.setGravity(Gravity.CENTER_VERTICAL);
        option.setMinimumHeight(dp(62));
        option.setPadding(dp(12),dp(9),dp(12),dp(9));
        option.setFocusable(true);
        GradientDrawable selected = block(0xffeaf1f7,12,false);
        selected.setStroke(dp(1),ACCENT);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected},selected);
        states.addState(new int[0],block(Color.WHITE,12,true));
        option.setBackground(new RippleDrawable(ColorStateList.valueOf(0x18233d52),states,null));
        ImageView mark = new ImageView(getContext());
        mark.setImageResource(icon);
        mark.setColorFilter(ACCENT);
        LayoutParams markSpace = new LayoutParams(dp(22),dp(22));
        markSpace.rightMargin = dp(10);
        option.addView(mark,markSpace);
        LinearLayout labels = new LinearLayout(getContext());
        labels.setOrientation(VERTICAL);
        labels.addView(label(title,14,true),new LayoutParams(-1,-2));
        TextView hint = label(description,12,false);
        hint.setTextColor(MUTED);
        addSpaced(labels,hint,2,-2);
        option.addView(labels,new LayoutParams(0,-2,1));
        return option;
    }

    private final class NearbyGuide extends LinearLayout {
        private final TextView countdown;
        private final TextView hint;
        private final TextView pairing;
        private final Button enable;
        private final Button stop;

        NearbyGuide(boolean showCountdown) {
            super(PhoneHostView.this.getContext());
            setOrientation(VERTICAL);
            setPadding(dp(12),dp(9),dp(12),dp(9));
            setBackground(block(0xffeaf1f7,12,false));
            setVisibility(GONE);
            countdown = showCountdown ? label("",13,true) : null;
            if (countdown != null) {
                countdown.setTextColor(0xff2b735d);
                addView(countdown,new LayoutParams(-1,-2));
            }
            hint = label("",14,false);
            addSpaced(this,hint,showCountdown ? 4 : 0,-2);
            pairing = label(showCountdown ? "首次连接时，双方确认配对码。"
                    : "新设备可发现 5 分钟。首次连接时，双方确认配对码。",12,false);
            pairing.setTextColor(MUTED);
            addSpaced(this,pairing,3,-2);

            LinearLayout actions = new LinearLayout(getContext());
            actions.setGravity(Gravity.END);
            enable = button("开启直连",false,() -> setEnabledMode(true));
            stop = button("关闭直连",false,() -> setEnabledMode(false));
            actions.addView(enable,new LayoutParams(-2,-2));
            LayoutParams stopSpace = new LayoutParams(-2,-2);
            stopSpace.setMarginStart(dp(6));
            actions.addView(stop,stopSpace);
            addSpaced(this,actions,5,-2);
        }

        void open() {
            setVisibility(VISIBLE);
            JSONObject state = discovery.get();
            if (state != null && state.optBoolean("ready") && "off".equals(state.optString("mode"))) {
                setNearbyDiscovery.accept(true);
            }
            refresh();
            revealGuide(this);
        }

        private void setEnabledMode(boolean enabled) {
            setNearbyDiscovery.accept(enabled);
            refresh();
            if (enabled) revealGuide(this);
        }

        void refresh() {
            JSONObject state = discovery.get();
            boolean ready = state != null && state.optBoolean("ready");
            String mode = state == null ? "off" : state.optString("mode");
            boolean discoverable = "public".equals(mode);
            boolean trustedOnly = "trusted".equals(mode);
            String name = PhoneShareServer.nickname(getContext());
            if (name.isEmpty()) name = android.os.Build.MODEL;
            String text = !ready ? "附近设备直连暂不可用，可以扫码加入。"
                    : discoverable ? "在另一台设备打开「加入分享」，选择「" + name + "」。"
                    : trustedOnly ? "新设备发现已到期，信任设备仍可加入。" : "附近设备直连已关闭。";
            if (!text.contentEquals(hint.getText())) hint.setText(text);
            if (countdown != null) {
                if (ready && discoverable) {
                    long seconds = Math.max(0,(state.optLong("until") - System.currentTimeMillis() + 999) / 1000);
                    String remaining = String.format(Locale.ROOT,"已开启 · %02d:%02d",seconds / 60,seconds % 60);
                    if (!remaining.contentEquals(countdown.getText())) countdown.setText(remaining);
                }
                countdown.setVisibility(ready && discoverable ? VISIBLE : GONE);
            }
            pairing.setVisibility(ready && discoverable ? VISIBLE : GONE);
            String enableText = trustedOnly ? "允许新设备加入" : "开启直连";
            if (!enableText.contentEquals(enable.getText())) enable.setText(enableText);
            enable.setVisibility(ready && !discoverable ? VISIBLE : GONE);
            stop.setVisibility(discoverable || trustedOnly ? VISIBLE : GONE);
        }
    }

    private ImageView qrImage(int length) {
        ImageView qr = new ImageView(getContext());
        qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qr.setContentDescription("分享连接码");
        try {
            BitMatrix matrix = new QRCodeWriter().encode(share.url(), BarcodeFormat.QR_CODE, length, length);
            int width = matrix.getWidth(), height = matrix.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) pixels[y * width + x] = matrix.get(x,y) ? INK : Color.WHITE;
            }
            qr.setImageBitmap(Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888));
        } catch (WriterException ignored) {}
        return qr;
    }

    private boolean canJoinByIp() {
        JSONObject state = discovery.get();
        return state != null && state.optBoolean("ipReady");
    }

    private TextView ipControl() {
        String ip = share.localIp();
        TextView view = label("IP 地址 · " + ip, 15, true);
        view.setTextColor(ACCENT);
        view.setGravity(Gravity.CENTER);
        view.setCompoundDrawablesRelative(null,null,menuIcon(R.drawable.ic_copy_message,16,MUTED),null);
        view.setCompoundDrawablePadding(dp(7));
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x18233d52),null,block(Color.WHITE,10,false)));
        view.setFocusable(true);
        view.setContentDescription("复制分享方 IP 地址，" + ip);
        view.setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("分享方 IP",ip));
            if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(getContext(),"IP 地址已复制",Toast.LENGTH_SHORT).show();
        });
        view.setVisibility(canJoinByIp() ? VISIBLE : GONE);
        return view;
    }

    private void copyAddress() {
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("连接地址", share.url()));
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(getContext(), "连接地址已复制", Toast.LENGTH_SHORT).show();
    }

    private void addSpaced(LinearLayout parent,View child,int top,int height) {
        LayoutParams params = new LayoutParams(-1,height);
        params.topMargin = dp(top);
        parent.addView(child,params);
    }

    private void withQr(Runnable show) {
        withQr(show,null);
    }

    private void withQr(Runnable show, Runnable onQrUnavailable) {
        if (!share.secureOnly()) { show.run(); return; }
        android.app.AlertDialog prompt = new android.app.AlertDialog.Builder(getContext()).setTitle("连接码分享")
                .setMessage("开启后，持有连接码的浏览器设备可加入当前分享。浏览器使用 HTTP 传输。")
                .setNegativeButton("取消",null).setPositiveButton("显示连接码",(dialog,which) -> {
                    try { share.enableQr(); show.run(); }
                    catch (IOException error) { Toast.makeText(getContext(),"暂时无法开启连接码分享",Toast.LENGTH_SHORT).show(); }
                }).create();
        if (onQrUnavailable != null) prompt.setOnDismissListener(d -> {
            if (share.secureOnly()) onQrUnavailable.run();
        });
        prompt.show();
    }

    private void updateDeviceList(List<PhoneShareServer.Peer> peers) {
        if (deviceScroll == null) return;
        StringBuilder signature = new StringBuilder("peers:");
        for (PhoneShareServer.Peer peer : peers) signature.append(peer.name).append('|').append(peer.ip).append('|').append(peer.kind).append('\n');
        if (signature.toString().equals(deviceSignature)) return;
        deviceSignature = signature.toString();
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(VERTICAL);
        if (peers.isEmpty()) {
            TextView empty = label("暂无设备加入", 14, false);
            empty.setTextColor(MUTED);
            empty.setPadding(dp(8), dp(12), dp(8), dp(12));
            list.addView(empty, new LayoutParams(-1, -2));
        }
        for (PhoneShareServer.Peer peer : peers) {
            if (list.getChildCount() != 0) {
                View divider = new View(getContext());
                divider.setBackgroundColor(RULE);
                list.addView(divider, new LayoutParams(-1, dp(1)));
            }
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(32));
            row.setPadding(dp(8), dp(4), dp(8), dp(4));
            ImageView icon = new ImageView(getContext());
            icon.setImageResource("computer".equals(peer.kind) ? R.drawable.ic_peer_monitor :
                    "browser".equals(peer.kind) ? R.drawable.ic_share_devices : R.drawable.ic_peer_phone);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(icon, new LayoutParams(dp(18), dp(18)));
            TextView name = label(peer.name,13,false);
            name.setTypeface(MEDIUM);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams nameSpace = new LayoutParams(0,-2,1);
            nameSpace.setMarginStart(dp(8));
            nameSpace.setMarginEnd(dp(8));
            row.addView(name,nameSpace);
            TextView kind = label(deviceKind(peer.kind),11,false);
            kind.setTextColor(MUTED);
            kind.setSingleLine(true);
            kind.setEllipsize(TextUtils.TruncateAt.END);
            kind.setMaxWidth(dp(105));
            row.addView(kind,new LayoutParams(-2,-2));
            if (android.os.Build.VERSION.SDK_INT >= 26) row.setTooltipText(peer.name + " · " + peer.ip);
            list.addView(row, new LayoutParams(-1, -2));
        }
        deviceScroll.removeAllViews();
        deviceScroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        ViewGroup.LayoutParams size = deviceScroll.getLayoutParams();
        size.height = peers.size() > 3 ? dp(132) : LayoutParams.WRAP_CONTENT;
        deviceScroll.setLayoutParams(size);
    }

    private String deviceKind(String kind) {
        switch (kind) {
            case "computer": return "电脑浏览器";
            case "android-app": return "安卓应用";
            case "android-web": return "安卓浏览器";
            case "ios": return "iPhone / iPad";
            default: return "浏览器";
        }
    }

    private void showTransfers() {
        waiting = false;
        connectionMenuRestorePending = false;
        if (connectionMenu != null) connectionMenu.dismiss();
        removeAllViews();
        messageScroll = null;
        LinearLayout tabs = new LinearLayout(getContext());
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(dp(12),0,dp(12),0);
        tabs.setBackgroundColor(Color.WHITE);
        receiveTab = addTab(tabs,"接收",!sending && !messaging,() -> { messaging = false; sending = false; showTransfers(); });
        addTab(tabs,"发送",sending && !messaging,() -> { messaging = false; sending = true; showTransfers(); });
        messageTab = addTab(tabs,"消息",messaging,() -> { messaging = true; share.markHostMessagesRead(); showTransfers(); });
        receiveBadge = addTabBadge(receiveTab);
        messageBadge = addTabBadge(messageTab);
        if (!sending && !messaging && getWindowVisibility() == VISIBLE) share.markHostFilesRead();
        styleTabBadges();
        connectionButton=button("",false,this::showConnectionMenu);
        connectionButton.setTextSize(13);
        connectionButton.setSingleLine(true);
        connectionButton.setMinWidth(0);
        connectionButton.setMinimumWidth(0);
        connectionButton.setPadding(dp(9),0,dp(9),0);
        StateListDrawable statusBackground = new StateListDrawable();
        statusBackground.addState(new int[]{android.R.attr.state_selected},block(0xffedf1f4,10,true));
        statusBackground.addState(new int[0],block(Color.WHITE,10,true));
        connectionButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x15233d52),statusBackground,null));
        LayoutParams statusSpace=new LayoutParams(-2,dp(44));
        statusSpace.leftMargin=dp(4);
        tabs.addView(connectionButton,statusSpace);
        updateConnectionButton(share.connectedPeers().size());
        addView(tabs,new LayoutParams(-1,dp(52)));
        View rule = new View(getContext());
        rule.setBackgroundColor(RULE);
        addView(rule,new LayoutParams(-1,dp(1)));

        ScrollView scroll = new ScrollView(getContext());
        rows = new LinearLayout(getContext());
        rows.setOrientation(VERTICAL);
        rows.setPadding(dp(14),dp(messaging ? 3 : 14),dp(14),dp(10));
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, 0, 1));
        if (messaging) {
            messageScroll = scroll;
            showMessageComposer();
        }
        rendered = "";
        updateRows();
        updateKeyboardLayout();
    }

    private Button addTab(LinearLayout tabs,String title,boolean active,Runnable action) {
        FrameLayout wrapper = new FrameLayout(getContext());
        Button tab = button(title,false,action);
        tab.setTextColor(active ? INK : MUTED);
        tab.setTextSize(16);
        tab.setTypeface(Typeface.DEFAULT,active ? Typeface.BOLD : Typeface.NORMAL);
        tab.setMinWidth(0);
        tab.setMinimumWidth(0);
        tab.setPadding(0,0,0,0);
        tab.setBackground(new RippleDrawable(ColorStateList.valueOf(0x15233d52),null,block(Color.WHITE,0,false)));
        tab.setSelected(active);
        wrapper.addView(tab,new FrameLayout.LayoutParams(-1,-1));
        if(active){View underline=new View(getContext());underline.setBackground(block(0xff2852ce,2,false));wrapper.addView(underline,new FrameLayout.LayoutParams(dp(34),dp(2),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL));}
        tabs.addView(wrapper,new LayoutParams(0,-1,1));
        return tab;
    }

    private void updateConnectionButton(int count) {
        String text = count > 0 ? count + "台设备连接" : "等待加入";
        boolean expanded = connectionMenu != null;
        if (text.contentEquals(connectionButton.getText()) && connectionButton.isSelected() == expanded) return;
        connectionButton.setSelected(expanded);
        connectionButton.setText(text);
        connectionButton.setContentDescription(text + (expanded ? "，收起菜单" : "，展开菜单"));
        GradientDrawable dot = block(count > 0 ? 0xff2b735d : 0xff8a9aaa,4,false);
        dot.setBounds(0,0,dp(7),dp(7));
        RotateDrawable arrow = new RotateDrawable();
        arrow.setDrawable(menuIcon(R.drawable.ic_chevron_down,14,INK));
        arrow.setFromDegrees(0);
        arrow.setToDegrees(180);
        arrow.setBounds(0,0,dp(14),dp(14));
        arrow.setLevel(expanded ? 10000 : 0);
        connectionButton.setCompoundDrawablePadding(dp(6));
        connectionButton.setCompoundDrawablesRelative(dot,null,arrow,null);
    }

    private void showConnectionMenu() {
        if (connectionMenu != null) {
            connectionMenu.dismiss();
            return;
        }
        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(VERTICAL);
        content.setPadding(dp(6),dp(9),dp(6),dp(5));
        TextView heading = label("已加入本机分享的设备",13,false);
        heading.setTextColor(ACCENT);
        heading.setTypeface(MEDIUM);
        heading.setPadding(dp(8),0,dp(8),dp(2));
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        content.addView(heading,new LayoutParams(-1,-2));
        deviceScroll = new ScrollView(getContext());
        content.addView(deviceScroll,new LayoutParams(-1,-2));
        deviceSignature = "";
        List<PhoneShareServer.Peer> peers = share.connectedPeers();
        updateDeviceList(peers);

        View divider = new View(getContext());
        divider.setBackgroundColor(RULE);
        LayoutParams dividerSpace = new LayoutParams(-1,dp(1));
        dividerSpace.setMargins(dp(4),dp(5),dp(4),dp(3));
        content.addView(divider,dividerSpace);
        content.addView(connectionMenuItem("下载记录",R.drawable.ic_share_folder,false,downloads),new LayoutParams(-1,-2));
        content.addView(connectionMenuItem("连接码",R.drawable.ic_share_qr,false,
                () -> withQr(this::showConnectionCode,this::restoreConnectionMenu)),new LayoutParams(-1,-2));
        content.addView(connectionMenuItem("附近设备直连",R.drawable.ic_share_devices,false,
                this::showNearbyConnection),new LayoutParams(-1,-2));
        FrameLayout endRow = new FrameLayout(getContext());
        endRow.addView(connectionMenuItem("结束分享",R.drawable.ic_share_end,true,end),
                new FrameLayout.LayoutParams(-1,-2));
        View endDivider = new View(getContext());
        endDivider.setBackgroundColor(RULE);
        FrameLayout.LayoutParams endDividerSpace = new FrameLayout.LayoutParams(-1,dp(1),Gravity.TOP);
        endDividerSpace.leftMargin = dp(4);
        endDividerSpace.rightMargin = dp(4);
        endRow.addView(endDivider,endDividerSpace);
        content.addView(endRow,new LayoutParams(-1,-2));

        ScrollView windowContent = new ScrollView(getContext());
        windowContent.addView(content,new ScrollView.LayoutParams(-1,-2));
        int width = Math.min(dp(252),getWidth() - dp(24));
        PopupWindow menu = new PopupWindow(windowContent,width,LayoutParams.WRAP_CONTENT,true);
        menu.setBackgroundDrawable(block(Color.WHITE,15,true));
        menu.setElevation(dp(7));
        menu.setOutsideTouchable(true);
        menu.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        menu.setOnDismissListener(() -> {
            connectionMenu = null;
            deviceScroll = null;
            updateConnectionButton(share.connectedPeers().size());
        });
        connectionMenu = menu;
        updateConnectionButton(peers.size());
        menu.showAsDropDown(connectionButton,0,dp(10),Gravity.END);
    }

    private Button connectionMenuItem(String title,int glyph,boolean ending,Runnable action) {
        int color = ending ? END_SHARE : INK;
        Button item = button(title,false,() -> {
            connectionMenu.dismiss();
            action.run();
        });
        item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        item.setPadding(dp(8),0,dp(8),0);
        item.setTextColor(color);
        item.setTypeface(ending ? Typeface.DEFAULT_BOLD : MEDIUM);
        item.setBackground(new RippleDrawable(ColorStateList.valueOf(0x15233d52),null,block(Color.WHITE,8,false)));
        item.setCompoundDrawablePadding(dp(11));
        item.setCompoundDrawablesRelative(menuIcon(glyph,20,color),null,
                ending ? null : menuIcon(R.drawable.ic_chevron_right,15,MUTED),null);
        return item;
    }

    private Drawable menuIcon(int glyph,int size,int color) {
        Drawable icon = getContext().getDrawable(glyph).mutate();
        icon.setTint(color);
        icon.setBounds(0,0,dp(size),dp(size));
        return icon;
    }

    private void showConnectionCode() {
        PhoneSheet sheet = new PhoneSheet(getContext(),"连接码");
        TextView heading = label("扫码加入分享",16,true);
        heading.setGravity(Gravity.CENTER);
        sheet.body.addView(heading,new LayoutParams(-1,-2));
        int length = Math.min(dp(184),getWidth() - dp(36));
        LayoutParams qrSpace = new LayoutParams(length,length);
        qrSpace.gravity = Gravity.CENTER_HORIZONTAL;
        qrSpace.topMargin = dp(8);
        sheet.body.addView(qrImage(length),qrSpace);
        addSpaced(sheet.body,ipControl(),6,dp(44));
        addSpaced(sheet.body,button("复制连接地址",false,this::copyAddress),8,-2);
        String name = PhoneShareServer.nickname(getContext());
        addSpaced(sheet.body,button("我的昵称 · " + (name.isEmpty() ? "自动分配" : name),false,this::editNickname),6,-2);
        showConnectionSheet(sheet);
    }

    private void showNearbyConnection() {
        PhoneSheet sheet = new PhoneSheet(getContext(),"附近设备直连");
        NearbyGuide guide = new NearbyGuide(true);
        shareGuide = guide;
        sheet.body.addView(guide,new LayoutParams(-1,-2));
        showConnectionSheet(sheet);
        guide.open();
    }

    private void showConnectionSheet(PhoneSheet sheet) {
        shareSheet = sheet;
        sheet.dialog.setOnDismissListener(d -> {
            if (shareSheet == sheet) {
                shareSheet = null;
                shareGuide = null;
                restoreConnectionMenu();
            }
        });
        sheet.show(null);
    }

    private void editNickname() {
        PhoneSheet sheet = new PhoneSheet(getContext(),"我的昵称");
        EditText input = new EditText(getContext());
        input.setSingleLine(true);
        input.setTextSize(15);
        input.setTextColor(INK);
        input.setBackground(block(SURFACE,11,true));
        input.setPadding(dp(12),dp(8),dp(12),dp(8));
        input.setMinHeight(dp(48));
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        input.setHint("自动分配昵称");
        input.setText(PhoneShareServer.nickname(getContext()));
        input.setSelectAllOnFocus(true);
        sheet.body.addView(input,new LayoutParams(-1,-2));
        Button save=button("保存",true,() -> {
            String name = input.getText().toString().trim();
            if (!PhoneShareServer.validNickname(name)) input.setError("设备昵称不能包含控制字符");
            else { PhoneShareServer.saveNickname(getContext(),name); sheet.dialog.dismiss(); if(messaging)updateMessages(); }
        });
        LayoutParams saveSpace=new LayoutParams(-1,dp(45));saveSpace.topMargin=dp(10);sheet.body.addView(save,saveSpace);
        sheet.show(input);
    }

    private void updateRows() {
        if (messaging) { updateMessages(); return; }
        List<PhoneShareServer.Entry> items = share.entries();
        StringBuilder signature = new StringBuilder(sending ? "send" : "receive");
        for (PhoneShareServer.Entry row : items) {
            if (row.outgoing == sending) signature.append(row.id).append(row.status).append(percent(row));
        }
        if (signature.toString().equals(rendered)) return;
        rendered = signature.toString();
        rows.removeAllViews();
        if (sending) {
            Button choose = button("选择文件", true, pick);
            rows.addView(choose, new LayoutParams(-1, dp(48)));
        }
        int shown = 0;
        for (PhoneShareServer.Entry row : items) {
            if (row.outgoing != sending) continue;
            shown++;
            LinearLayout item = new LinearLayout(getContext());
            item.setPadding(dp(11), dp(10), dp(8), dp(10));
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setBackground(block(Color.WHITE, 12, true));
            LinearLayout labels = new LinearLayout(getContext());
            labels.setOrientation(VERTICAL);
            labels.addView(label(row.name, 15, true));
            String caption = "done".equals(row.status) ? "已完成" : "ready".equals(row.status) ? "待接收"
                    : ("paused".equals(row.status) ? "待续传 · " : "") + percent(row) + "%";
            TextView detail = label(Formatter.formatFileSize(getContext(), row.size) + " · " + caption, 12, false);
            detail.setTextColor(MUTED);
            labels.addView(detail);
            item.addView(labels, new LayoutParams(0, -2, 1));
            if ("done".equals(row.status)) item.addView(button("打开", false, () -> open.open(row)));
            LayoutParams spacing = new LayoutParams(-1, -2);
            spacing.topMargin = dp(8);
            rows.addView(item, spacing);
        }
        if (shown == 0) {
            TextView empty = label(sending ? "暂无发送记录" : "暂无接收记录", 14, false);
            empty.setTextColor(MUTED);
            empty.setGravity(Gravity.CENTER);
            rows.addView(empty, new LayoutParams(-1, dp(74)));
        }
    }

    private TextView addTabBadge(Button tab) {
        TextView badge = label("",10,true);
        badge.setTextColor(Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setIncludeFontPadding(false);
        badge.setMinimumWidth(dp(16));
        badge.setMinimumHeight(dp(16));
        badge.setPadding(dp(4),0,dp(4),0);
        badge.setBackground(block(0xffce2639,20,false));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams badgeSpace = new FrameLayout.LayoutParams(-2,-2,Gravity.TOP | Gravity.END);
        badgeSpace.topMargin = dp(4);
        badgeSpace.setMarginEnd(dp(3));
        ((FrameLayout) tab.getParent()).addView(badge,badgeSpace);
        return badge;
    }

    private void styleTabBadges() {
        styleTabBadge(receiveTab,receiveBadge,share.unreadHostFiles(),"接收"," 个新接收文件");
        styleTabBadge(messageTab,messageBadge,share.unreadHostMessages(),"消息"," 条未读消息");
    }

    private void styleTabBadge(Button tab,TextView badge,int unread,String title,String descriptionSuffix) {
        badge.setVisibility(unread > 0 ? VISIBLE : GONE);
        String count = unread > 99 ? "99+" : Integer.toString(unread);
        if (!count.contentEquals(badge.getText())) badge.setText(count);
        String description = unread > 0 ? title + "，" + unread + descriptionSuffix : title;
        if (!description.equals(tab.getContentDescription())) tab.setContentDescription(description);
    }

    private void showMessageComposer() {
        View rule = new View(getContext());
        rule.setBackgroundColor(RULE);
        addView(rule,new LayoutParams(-1,dp(1)));
        LinearLayout composer = new LinearLayout(getContext());
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(Color.WHITE);
        composer.setPadding(dp(13),dp(10),dp(13),dp(12));
        EditText text = new EditText(getContext());
        text.setTextSize(15);
        text.setTextColor(INK);
        text.setHintTextColor(MUTED);
        text.setBackground(block(SURFACE, 13, true));
        text.setPadding(dp(11), dp(9), dp(11), dp(9));
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4000)});
        text.setMinLines(1);
        text.setMinHeight(dp(44));
        text.setMaxLines(4);
        text.setHint("输入或粘贴文本");
        text.setText(messageDraft);
        composer.addView(text, new LayoutParams(0, -2, 1));
        ImageButton send = new ImageButton(getContext());
        send.setImageResource(R.drawable.ic_send_message);
        send.setImageTintList(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,Color.WHITE}));
        StateListDrawable sendBackground = new StateListDrawable();
        sendBackground.addState(new int[]{-android.R.attr.state_enabled},block(0xffedf1f4,13,false));
        sendBackground.addState(new int[]{},block(ACCENT,13,false));
        send.setBackground(sendBackground);
        send.setContentDescription("发送消息");
        send.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        send.setPadding(dp(10),dp(10),dp(10),dp(10));
        send.setOnClickListener(v -> {
            try {
                share.sendText(text.getText().toString());
                text.setText("");
                updateMessages();
                if(messageScroll!=null)messageScroll.post(() -> {if(messageScroll!=null && messaging)messageScroll.scrollTo(0,rows.getHeight());});
            } catch (IOException error) { Toast.makeText(getContext(), error.getMessage(), Toast.LENGTH_SHORT).show(); }
        });
        send.setEnabled(!messageDraft.trim().isEmpty());
        LayoutParams sendSpace = new LayoutParams(dp(44), dp(44));
        sendSpace.leftMargin = dp(8);
        composer.addView(send, sendSpace);
        text.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                messageDraft = value.toString();
                send.setEnabled(!messageDraft.trim().isEmpty());
            }
            @Override public void afterTextChanged(Editable value) {}
        });
        addView(composer,new LayoutParams(-1,-2));
    }

    private void updateMessages() {
        List<PhoneShareServer.Message> messages = share.messages();
        String myNickname = PhoneShareServer.nickname(getContext());
        String signature = "messages:" + messages.size()+":"+myNickname;
        if (signature.equals(rendered)) return;
        rendered = signature;
        int scroll = messageScroll.getScrollY();
        boolean atBottom = rows.getHeight() - scroll - messageScroll.getHeight() < dp(32);
        rows.removeAllViews();
        if (messages.isEmpty()) {
            TextView empty = label("暂无消息", 14, false);
            empty.setTextColor(MUTED);
            empty.setGravity(Gravity.CENTER);
            rows.addView(empty, new LayoutParams(-1, dp(74)));
        }
        PhoneShareServer.Message previous = null;
        LinearLayout content = null;
        for (PhoneShareServer.Message message : messages) {
            boolean own = message.fromHost();
            if (previous == null || previous.sender != message.sender || !previous.name.equals(message.name) || !previous.ip.equals(message.ip)) {
                LinearLayout group = new LinearLayout(getContext());
                group.setGravity((own ? Gravity.END : Gravity.START) | Gravity.TOP);
                content = new LinearLayout(getContext());
                content.setOrientation(VERTICAL);
                content.setGravity(own ? Gravity.END : Gravity.START);
                String name = own ? "我" : message.name;
                SpannableStringBuilder sender = new SpannableStringBuilder(name + "  " + message.ip);
                sender.setSpan(new StyleSpan(Typeface.BOLD),0,name.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sender.setSpan(new ForegroundColorSpan(MUTED),name.length(),sender.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                TextView header = label("", 12, false);
                header.setText(sender);
                header.setMaxWidth(Math.max(dp(100), getResources().getDisplayMetrics().widthPixels - dp(104)));
                header.setGravity(own ? Gravity.END : Gravity.START);
                header.setPadding(dp(2),0,dp(2),dp(3));
                content.addView(header,new LayoutParams(-2,-2));
                String avatarName=own ? (myNickname.isEmpty()?"分享手机":myNickname):message.name;
                String mark = avatarName.equals("我的电脑") ? "PC" : avatarName.equals("分享手机") || avatarName.matches("设备 \\d+")
                        ? String.format(java.util.Locale.ROOT,"%02d",message.sender) : new String(Character.toChars(avatarName.codePointAt(0))).toUpperCase(java.util.Locale.ROOT);
                TextView avatar = label(mark, 13, true);
                int[] colors = {0xff6b7580,0xff54738d,0xff96765e,0xff527969,0xff81718e,0xff8b6568,0xff7c7955,0xff536879};
                int color = message.sender == 0 ? 0 : (message.sender - 1) % 7 + 1;
                avatar.setTextColor(Color.WHITE);
                avatar.setGravity(Gravity.CENTER);
                avatar.setBackground(block(colors[color],10,false));
                if(own){avatar.setContentDescription("修改我的昵称");avatar.setOnClickListener(v -> editNickname());avatar.setFocusable(true);}
                else avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LayoutParams avatarSpace = new LayoutParams(dp(33),dp(33));
                avatarSpace.topMargin = dp(20);
                if (own) { avatarSpace.leftMargin = dp(8); group.addView(content,new LayoutParams(-2,-2)); group.addView(avatar,avatarSpace); }
                else { avatarSpace.rightMargin = dp(8); group.addView(avatar,avatarSpace); group.addView(content,new LayoutParams(-2,-2)); }
                LayoutParams groupSpace = new LayoutParams(-1,-2);
                groupSpace.topMargin = dp(14);
                rows.addView(group,groupSpace);
            }
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity((own ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL);
            TextView bubble = label(message.text, 14, false);
            bubble.setTextIsSelectable(true);
            bubble.setPadding(dp(12), dp(9), dp(12), dp(9));
            bubble.setMaxWidth(Math.max(dp(96), getResources().getDisplayMetrics().widthPixels - dp(126)));
            bubble.setBackground(block(own ? 0xffe2ebf3 : 0xffedf1f4, 13, false));
            ImageView copy = new ImageView(getContext());
            copy.setImageResource(R.drawable.ic_copy_message);
            copy.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            copy.setContentDescription("复制消息");
            copy.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25233d52), null, block(Color.WHITE, 8, false)));
            copy.setOnClickListener(v -> {
                ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("局域网消息", message.text));
                Toast.makeText(getContext(), "已复制", Toast.LENGTH_SHORT).show();
            });
            copy.setFocusable(true);
            LayoutParams copySpace = new LayoutParams(dp(35), dp(36));
            if (own) { row.addView(copy, copySpace); row.addView(bubble, new LayoutParams(-2, -2)); }
            else { row.addView(bubble, new LayoutParams(-2, -2)); row.addView(copy, copySpace); }
            LayoutParams rowSpace = new LayoutParams(-2, -2);
            rowSpace.topMargin = dp(3);
            content.addView(row, rowSpace);
            previous = message;
        }
        messageScroll.post(() -> {if(messageScroll!=null && messaging)messageScroll.scrollTo(0,atBottom ? rows.getHeight() : scroll);});
    }

    private static int percent(PhoneShareServer.Entry entry) {
        return entry.size == 0 ? 0 : (int) Math.min(99, entry.offset * 100.0 / entry.size);
    }
}
