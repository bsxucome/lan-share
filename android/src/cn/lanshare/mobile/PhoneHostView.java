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
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.StyleSpan;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONObject;

final class PhoneHostView extends LinearLayout {
    static final int SURFACE = 0xfff5f7f9;
    static final int INK = 0xff172b3b;
    static final int ACCENT = 0xff233d52;
    private static final int MUTED = 0xff51616e;
    private static final int RULE = 0xffd9e0e5;
    private final PhoneShareServer share;
    private final Runnable leave;
    private final Runnable end;
    private final Runnable pick;
    private final Runnable downloads;
    private final Supplier<JSONObject> discovery;
    private final Consumer<Boolean> setNearbyDiscovery;
    interface EntryAction { void open(PhoneShareServer.Entry entry); }
    private final EntryAction open;
    private final Handler updates = new Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = this::update;
    private boolean code = true;
    private boolean waiting;
    private boolean joined;
    private boolean sending;
    private boolean messaging;
    private String messageDraft = "";
    private Button messageTab;
    private TextView messageBadge;
    private ScrollView messageScroll;
    private int largestHeight;
    private Button transfers;
    private Button codeStatus;
    private LinearLayout waitingGuide;
    private TextView guideText;
    private TextView guidePairing;
    private Button enableNearby;
    private Button stopNearby;
    private int displayedPeerCount = -1;
    private PhoneSheet qrDeviceSheet;
    private ScrollView qrDeviceScroll;
    private String qrDeviceSignature = "";
    private Button connectionButton;
    private LinearLayout rows;
    private String rendered = "";

    PhoneHostView(Context context, PhoneShareServer share, Runnable leave, Runnable end, Runnable pick,
            Runnable downloads, Supplier<JSONObject> discovery, Consumer<Boolean> setNearbyDiscovery, EntryAction open) {
        super(context);
        this.share = share;
        this.leave = leave;
        this.end = end;
        this.pick = pick;
        this.downloads = downloads;
        this.discovery = discovery;
        this.setNearbyDiscovery = setNearbyDiscovery;
        this.open = open;
        setOrientation(VERTICAL);
        setBackgroundColor(SURFACE);
        if (share.linked() || !share.entries().isEmpty()) {
            joined = true;
            showTransfers();
        } else showWaiting();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        update();
    }

    @Override protected void onDetachedFromWindow() {
        updates.removeCallbacks(tick);
        if (qrDeviceSheet != null) qrDeviceSheet.dialog.dismiss();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        if (width != oldWidth) largestHeight = height;
        largestHeight = Math.max(largestHeight,height);
        post(this::updateKeyboardLayout);
    }

    private void updateKeyboardLayout() {
        if (code || !messaging || messageScroll == null) return;
        boolean typing = messaging && largestHeight - getHeight() > dp(90);
        if (typing) messageScroll.post(() -> { if(messageScroll != null && messaging) messageScroll.scrollTo(0,rows.getHeight()); });
    }

    private void update() {
        boolean online = share.linked();
        if (!code && messaging && getWindowVisibility() == VISIBLE) share.markHostMessagesRead();
        if (online && !joined) {
            joined = true;
            if (waiting || code) showTransfers();
        }
        if (waiting) {
            if (waitingGuide.isShown()) updateWaitingGuide();
        } else if (code) {
            List<PhoneShareServer.Peer> peers = share.connectedPeers();
            updateCodeStatus(peers.size());
            if (qrDeviceSheet != null) updateQrDeviceSheet(peers);
        } else {
            updateConnectionButton();
            updateRows();
            styleMessageTab();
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

    private FrameLayout header(String title) { return header(title,leave); }

    private FrameLayout header(String title,Runnable backAction) {
        FrameLayout header = new FrameLayout(getContext());
        TextView text = label(title, 17, true);
        text.setGravity(Gravity.CENTER);
        header.addView(text, new FrameLayout.LayoutParams(-1, -1));
        ImageView back = new ImageView(getContext());
        back.setImageResource(R.drawable.ic_back_share);
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setContentDescription("返回首页");
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25233d52), null, block(Color.WHITE, 22, false)));
        back.setOnClickListener(v -> backAction.run());
        back.setFocusable(true);
        FrameLayout.LayoutParams backSpace = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START | Gravity.CENTER_VERTICAL);
        backSpace.leftMargin = dp(12);
        header.addView(back, backSpace);
        return header;
    }

    private void showWaiting() {
        waiting = true;
        code = true;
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

        waitingGuide = new LinearLayout(getContext());
        waitingGuide.setOrientation(VERTICAL);
        waitingGuide.setPadding(dp(12),dp(9),dp(12),dp(9));
        waitingGuide.setBackground(block(0xffeaf1f7,12,false));
        waitingGuide.setVisibility(GONE);
        guideText = label("",14,false);
        waitingGuide.addView(guideText,new LayoutParams(-1,-2));
        guidePairing = label("新设备可发现 5 分钟。首次连接时，双方确认配对码。",12,false);
        guidePairing.setTextColor(MUTED);
        addSpaced(waitingGuide,guidePairing,3,-2);
        LinearLayout discoveryActions = new LinearLayout(getContext());
        discoveryActions.setGravity(Gravity.END);
        enableNearby = button("开启直连",false,() -> {
            setNearbyDiscovery.accept(true);
            updateWaitingGuide();
            revealWaitingGuide(waitingGuide);
        });
        stopNearby = button("关闭直连",false,() -> {
            setNearbyDiscovery.accept(false);
            updateWaitingGuide();
        });
        discoveryActions.addView(enableNearby,new LayoutParams(-2,-2));
        LayoutParams stopSpace = new LayoutParams(-2,-2);
        stopSpace.setMarginStart(dp(6));
        discoveryActions.addView(stopNearby,stopSpace);
        addSpaced(waitingGuide,discoveryActions,5,-2);
        addSpaced(options,waitingGuide,8,-2);
        nearby.setOnClickListener(v -> {
            boolean expanded = waitingGuide.getVisibility() != VISIBLE;
            nearby.setSelected(expanded);
            chevron.setRotation(expanded ? 90 : 0);
            waitingGuide.setVisibility(expanded ? VISIBLE : GONE);
            if (expanded) {
                JSONObject state = discovery.get();
                if (state != null && state.optBoolean("ready") && "off".equals(state.optString("mode"))) {
                    setNearbyDiscovery.accept(true);
                }
                updateWaitingGuide();
                revealWaitingGuide(waitingGuide);
            }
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

    private void revealWaitingGuide(View guide) {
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

    private void updateWaitingGuide() {
        JSONObject state = discovery.get();
        boolean ready = state != null && state.optBoolean("ready");
        boolean discoverable = ready && "public".equals(state.optString("mode"));
        boolean trustedOnly = ready && "trusted".equals(state.optString("mode"));
        String name = PhoneShareServer.nickname(getContext());
        if (name.isEmpty()) name = android.os.Build.MODEL;
        String text = discoverable ? "在另一台设备打开「加入分享」，选择「" + name + "」。"
                : trustedOnly ? "新设备发现已到期，信任设备仍可加入。"
                : ready ? "附近设备直连已关闭。" : "附近设备直连暂不可用，可以扫码或复制地址加入。";
        if (!text.contentEquals(guideText.getText())) guideText.setText(text);
        guidePairing.setVisibility(discoverable ? VISIBLE : GONE);
        String enableText = trustedOnly ? "允许新设备加入" : "开启直连";
        if (!enableText.contentEquals(enableNearby.getText())) enableNearby.setText(enableText);
        enableNearby.setVisibility(ready && !discoverable ? VISIBLE : GONE);
        stopNearby.setVisibility(discoverable || trustedOnly ? VISIBLE : GONE);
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

    private void showCode() {
        waiting = false;
        code = true;
        messageScroll = null;
        displayedPeerCount = -1;
        removeAllViews();
        addView(header("分享中",() -> { if(joined)showTransfers();else showWaiting(); }), new LayoutParams(-1, dp(54)));
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(dp(22), dp(8), dp(22), dp(15));

        codeStatus = button("等待扫码", false, this::showQrDevices);
        codeStatus.setTextSize(14);
        codeStatus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        codeStatus.setMinHeight(0);
        codeStatus.setMinimumHeight(0);
        codeStatus.setMinWidth(0);
        codeStatus.setMinimumWidth(0);
        codeStatus.setPadding(dp(13), 0, dp(13), 0);
        LayoutParams statusSpace = new LayoutParams(-2, dp(39));
        statusSpace.bottomMargin = dp(15);
        body.addView(codeStatus, statusSpace);

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL);
        card.setBackground(block(Color.WHITE, 20, true));
        card.setClipToOutline(true);
        int cardWidth = Math.min(dp(290), getResources().getDisplayMetrics().widthPixels - dp(44));

        LinearLayout qrArea = new LinearLayout(getContext());
        qrArea.setGravity(Gravity.CENTER);
        qrArea.setPadding(dp(15), dp(16), dp(15), dp(13));
        int length = Math.min(dp(245), cardWidth - dp(30));
        qrArea.addView(qrImage(length), new LayoutParams(length, length));
        card.addView(qrArea, new LayoutParams(-1, -2));
        View divider = new View(getContext());
        divider.setBackgroundColor(RULE);
        card.addView(divider, new LayoutParams(-1, dp(1)));
        Button copy = button("复制连接地址", false, this::copyAddress);
        copy.setTextColor(ACCENT);
        copy.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        copy.setBackground(new RippleDrawable(ColorStateList.valueOf(0x18233d52), null, block(Color.WHITE, 0, false)));
        Drawable copyIcon = getContext().getDrawable(R.drawable.ic_copy_message).mutate();
        copyIcon.setTint(ACCENT);
        copyIcon.setBounds(0, 0, dp(18), dp(18));
        SpannableString copyLabel = new SpannableString("  复制连接地址");
        copyLabel.setSpan(new ImageSpan(copyIcon, ImageSpan.ALIGN_BOTTOM), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        copy.setText(copyLabel);
        copy.setContentDescription("复制连接地址");
        card.addView(copy, new LayoutParams(-1, dp(54)));
        body.addView(card, new LayoutParams(cardWidth, -2));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, 0, 1));

        LinearLayout footer = new LinearLayout(getContext());
        footer.setOrientation(VERTICAL);
        footer.setGravity(Gravity.BOTTOM);
        footer.setPadding(dp(22), 0, dp(22), dp(14));
        transfers = button("返回文件传输", true, this::showTransfers);
        transfers.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        transfers.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35ffffff), block(ACCENT, 13, false), null));
        LayoutParams transferSpace = new LayoutParams(-1, dp(47));
        transferSpace.bottomMargin = dp(9);
        footer.addView(transfers, transferSpace);
        Button stop = button("结束分享", false, end);
        stop.setTextColor(MUTED);
        stop.setBackground(new RippleDrawable(ColorStateList.valueOf(0x18233d52), block(Color.WHITE, 13, true), null));
        footer.addView(stop, new LayoutParams(-1, dp(44)));
        addView(footer, new LayoutParams(-1, dp(114)));
        updateCodeStatus(share.connectedPeers().size());
    }

    void openCode() {
        withQr(this::showCode);
    }

    private void withQr(Runnable show) {
        if (!share.secureOnly()) { show.run(); return; }
        new android.app.AlertDialog.Builder(getContext()).setTitle("连接码分享")
                .setMessage("开启后，持有连接码的浏览器设备可加入当前分享。浏览器使用 HTTP 传输。")
                .setNegativeButton("取消",null).setPositiveButton("显示连接码",(dialog,which) -> {
                    try { share.enableQr(); show.run(); }
                    catch (IOException error) { Toast.makeText(getContext(),"暂时无法开启连接码分享",Toast.LENGTH_SHORT).show(); }
                }).show();
    }

    private void updateCodeStatus(int count) {
        if (codeStatus == null || transfers == null) return;
        if (count > 0) joined = true;
        transfers.setVisibility(joined || !share.entries().isEmpty() || !share.messages().isEmpty() ? VISIBLE : GONE);
        if (displayedPeerCount == count) return;
        displayedPeerCount = count;
        boolean connected = count > 0;
        int color = connected ? 0xff2b735d : MUTED;
        codeStatus.setText(connected ? count + " 台设备已连接" : "等待扫码");
        codeStatus.setTextColor(color);
        codeStatus.setEnabled(connected);
        codeStatus.setFocusable(connected);
        codeStatus.setBackground(connected ? new RippleDrawable(ColorStateList.valueOf(0x182b735d), block(0xffeaf3f0, 11, false), null) : null);
        GradientDrawable dot = block(connected ? 0xff2b735d : 0xff8a9aaa, 4, false);
        dot.setBounds(0, 0, dp(7), dp(7));
        Drawable chevron = connected ? getContext().getDrawable(R.drawable.ic_chevron_down).mutate() : null;
        if (chevron != null) chevron.setBounds(0, 0, dp(14), dp(14));
        codeStatus.setCompoundDrawablePadding(dp(7));
        codeStatus.setCompoundDrawables(dot, null, chevron, null);
    }

    private void showQrDevices() {
        qrDeviceSheet = new PhoneSheet(getContext(), "已连接设备");
        qrDeviceScroll = new ScrollView(getContext());
        qrDeviceSheet.body.addView(qrDeviceScroll, new LayoutParams(-1, -2));
        qrDeviceSignature = "";
        qrDeviceSheet.dialog.setOnDismissListener(d -> { qrDeviceSheet = null; qrDeviceScroll = null; });
        updateQrDeviceSheet(share.connectedPeers());
        qrDeviceSheet.show(null);
    }

    private void updateQrDeviceSheet(List<PhoneShareServer.Peer> peers) {
        if (qrDeviceScroll == null) return;
        StringBuilder signature = new StringBuilder("peers:");
        for (PhoneShareServer.Peer peer : peers) signature.append(peer.name).append('|').append(peer.ip).append('|').append(peer.kind).append('\n');
        if (signature.toString().equals(qrDeviceSignature)) return;
        qrDeviceSignature = signature.toString();
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(VERTICAL);
        if (peers.isEmpty()) {
            TextView empty = label("暂无连接设备", 14, false);
            empty.setTextColor(MUTED);
            empty.setPadding(0, dp(12), 0, dp(12));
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
            row.setPadding(0, dp(10), 0, dp(10));
            ImageView icon = new ImageView(getContext());
            icon.setImageResource("computer".equals(peer.kind) ? R.drawable.ic_peer_monitor :
                    "browser".equals(peer.kind) ? R.drawable.ic_share_devices : R.drawable.ic_peer_phone);
            icon.setPadding(dp(8), dp(8), dp(8), dp(8));
            icon.setBackground(block(0xffedf1f4, 10, false));
            row.addView(icon, new LayoutParams(dp(36), dp(36)));
            LinearLayout detail = new LinearLayout(getContext());
            detail.setOrientation(VERTICAL);
            detail.setPadding(dp(10), 0, dp(10), 0);
            detail.addView(label(peer.name, 14, true));
            TextView ip = label(peer.ip, 12, false);
            ip.setTextColor(MUTED);
            detail.addView(ip);
            row.addView(detail, new LayoutParams(0, -2, 1));
            View dot = new View(getContext());
            dot.setBackground(block(0xff2b735d, 4, false));
            row.addView(dot, new LayoutParams(dp(7), dp(7)));
            list.addView(row, new LayoutParams(-1, -2));
        }
        qrDeviceScroll.removeAllViews();
        qrDeviceScroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        qrDeviceScroll.setLayoutParams(new LayoutParams(-1, Math.min(dp(250), dp(60) * Math.max(1, peers.size()))));
    }

    private void showTransfers() {
        waiting = false;
        code = false;
        removeAllViews();
        messageScroll = null;
        LinearLayout tabs = new LinearLayout(getContext());
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(dp(12),0,dp(12),0);
        tabs.setBackgroundColor(Color.WHITE);
        addTab(tabs,"接收",!sending && !messaging,() -> { messaging = false; sending = false; showTransfers(); });
        addTab(tabs,"发送",sending && !messaging,() -> { messaging = false; sending = true; showTransfers(); });
        messageTab = addTab(tabs,"消息",messaging,() -> { messaging = true; share.markHostMessagesRead(); showTransfers(); });
        FrameLayout messageTabFrame = (FrameLayout) messageTab.getParent();
        messageBadge = label("",10,true);
        messageBadge.setTextColor(Color.WHITE);
        messageBadge.setGravity(Gravity.CENTER);
        messageBadge.setSingleLine(true);
        messageBadge.setIncludeFontPadding(false);
        messageBadge.setMinimumWidth(dp(16));
        messageBadge.setMinimumHeight(dp(16));
        messageBadge.setPadding(dp(4),0,dp(4),0);
        messageBadge.setBackground(block(0xffce2639,20,false));
        messageBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams badgeSpace = new FrameLayout.LayoutParams(-2,-2,Gravity.TOP | Gravity.END);
        badgeSpace.topMargin = dp(4);
        badgeSpace.setMarginEnd(dp(3));
        messageTabFrame.addView(messageBadge,badgeSpace);
        styleMessageTab();
        if (!sending && !messaging) {
            ImageView folder = new ImageView(getContext());
            folder.setImageResource(R.drawable.ic_download_history);
            folder.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            folder.setContentDescription("下载记录");
            folder.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25233d52),null,block(Color.WHITE,8,false)));
            folder.setOnClickListener(v -> downloads.run());
            folder.setFocusable(true);
            tabs.addView(folder,new LayoutParams(dp(36),dp(44)));
        }
        connectionButton=button("",false,this::showConnectionDetails);
        connectionButton.setTextSize(12);
        connectionButton.setMinWidth(0);
        connectionButton.setMinimumWidth(0);
        connectionButton.setPadding(dp(6),0,dp(6),0);
        connectionButton.setContentDescription("查看连接与昵称");
        LayoutParams statusSpace=new LayoutParams(dp(76),dp(38));
        statusSpace.leftMargin=dp(4);
        tabs.addView(connectionButton,statusSpace);
        updateConnectionButton();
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

    private void updateConnectionButton() {
        if(connectionButton==null)return;
        boolean online=share.linked();
        String text=online ? share.isWifi() ? "Wi-Fi" : "已连接" : "待连接";
        if(text.contentEquals(connectionButton.getText()))return;
        int tint=online ? 0xff2b735d : MUTED;
        connectionButton.setText(text);
        connectionButton.setTextColor(tint);
        connectionButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x15233d52),block(online ? 0xffeaf3f0 : 0xffedf1f4,10,false),null));
        Drawable wifi=getContext().getDrawable(R.drawable.ic_wifi_connection).mutate();
        wifi.setTint(tint);wifi.setBounds(0,0,dp(14),dp(14));
        connectionButton.setCompoundDrawablePadding(dp(4));
        connectionButton.setCompoundDrawables(share.isWifi() ? wifi : null,null,null,null);
    }

    private void showConnectionDetails() {
        PhoneSheet sheet = new PhoneSheet(getContext(),"连接详情");
        List<PhoneShareServer.Peer> peers=share.connectedPeers();
        TextView status=label(share.isWifi() ? "Wi-Fi · "+share.localIp() : "局域网 · "+share.localIp(),12,false);
        status.setTextColor(0xff2b735d);
        sheet.body.addView(status,new LayoutParams(-1,-2));
        if(peers.isEmpty()){
            TextView waiting=label("等待设备连接",14,false);waiting.setTextColor(MUTED);waiting.setPadding(0,dp(11),0,dp(11));sheet.body.addView(waiting,new LayoutParams(-1,-2));
        }else{
            ScrollView list=new ScrollView(getContext());
            LinearLayout names=new LinearLayout(getContext());names.setOrientation(VERTICAL);
            for(PhoneShareServer.Peer peer:peers){
                LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(9),0,dp(9));
                ImageView icon=new ImageView(getContext());icon.setImageResource(R.drawable.ic_share_devices);icon.setPadding(dp(8),dp(8),dp(8),dp(8));icon.setBackground(block(0xffedf1f4,11,false));row.addView(icon,new LayoutParams(dp(38),dp(38)));
                LinearLayout detail=new LinearLayout(getContext());detail.setOrientation(VERTICAL);detail.setPadding(dp(10),0,0,0);detail.addView(label(peer.name,15,true));TextView ip=label(peer.ip,12,false);ip.setTextColor(MUTED);detail.addView(ip);row.addView(detail,new LayoutParams(0,-2,1));names.addView(row,new LayoutParams(-1,-2));
            }
            list.addView(names,new ScrollView.LayoutParams(-1,-2));sheet.body.addView(list,new LayoutParams(-1,Math.min(dp(60)*peers.size(),dp(180))));
        }
        String currentName=PhoneShareServer.nickname(getContext());
        Button nickname=button("我的昵称  ·  "+(currentName.isEmpty()?"自动分配":currentName),false,() -> {sheet.dialog.dismiss();editNickname();});
        nickname.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);sheet.body.addView(nickname,new LayoutParams(-1,dp(44)));
        LinearLayout actions=new LinearLayout(getContext());
        JSONObject state=discovery.get();
        if(state!=null && state.optBoolean("ready")){
            boolean directEnabled = !"off".equals(state.optString("mode"));
            Button invite=button(directEnabled ? "关闭附近设备直连" : "开启附近设备直连",false,() -> {
                sheet.dialog.dismiss();
                setNearbyDiscovery.accept(!directEnabled);
                if (!directEnabled) Toast.makeText(getContext(),"新设备可从「加入分享」找到本机，持续 5 分钟",Toast.LENGTH_SHORT).show();
            });
            sheet.body.addView(invite,new LayoutParams(-1,dp(44)));
        }
        Button qr=button("连接码",false,() -> {sheet.dialog.dismiss();openCode();});
        Button finish=button("结束分享",true,() -> {sheet.dialog.dismiss();end.run();});
        LayoutParams qrSpace=new LayoutParams(0,dp(44),1);qrSpace.rightMargin=dp(8);actions.addView(qr,qrSpace);actions.addView(finish,new LayoutParams(0,dp(44),1));
        LayoutParams actionsSpace=new LayoutParams(-1,-2);actionsSpace.topMargin=dp(10);sheet.body.addView(actions,actionsSpace);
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

    private void styleMessageTab() {
        if (messageTab == null) return;
        int unread = share.unreadHostMessages();
        messageBadge.setVisibility(unread > 0 ? VISIBLE : GONE);
        String count = unread > 99 ? "99+" : Integer.toString(unread);
        if (!count.contentEquals(messageBadge.getText())) messageBadge.setText(count);
        String description = unread > 0 ? "消息，" + unread + " 条未读消息" : "消息";
        if (!description.equals(messageTab.getContentDescription())) messageTab.setContentDescription(description);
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
