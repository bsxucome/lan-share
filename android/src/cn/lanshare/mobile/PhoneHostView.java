package cn.lanshare.mobile;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.util.List;

final class PhoneHostView extends LinearLayout {
    static final int SURFACE = 0xfff7f8fa;
    static final int INK = 0xff172b3b;
    static final int ACCENT = 0xff233d52;
    private static final int MUTED = 0xff51616e;
    private static final int RULE = 0xffd9e0e5;
    private final PhoneShareServer share;
    private final Runnable leave;
    private final Runnable end;
    private final Runnable pick;
    private final Runnable downloads;
    interface EntryAction { void open(PhoneShareServer.Entry entry); }
    private final EntryAction open;
    private final Handler updates = new Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = this::update;
    private boolean code = true;
    private boolean joined;
    private boolean sending;
    private Button transfers;
    private TextView peer;
    private LinearLayout rows;
    private String rendered = "";

    PhoneHostView(Context context, PhoneShareServer share, Runnable leave, Runnable end, Runnable pick,
            Runnable downloads, EntryAction open) {
        super(context);
        this.share = share;
        this.leave = leave;
        this.end = end;
        this.pick = pick;
        this.downloads = downloads;
        this.open = open;
        setOrientation(VERTICAL);
        setBackgroundColor(SURFACE);
        showCode();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        update();
    }

    @Override protected void onDetachedFromWindow() {
        updates.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void update() {
        boolean online = share.linked();
        if (online && !joined) {
            joined = true;
            showTransfers();
        }
        if (code) {
            if (transfers != null) transfers.setVisibility(joined || !share.entries().isEmpty() ? VISIBLE : GONE);
        } else {
            String status = online ? share.peer() + "  ·  已连接" : "等待连接";
            if (!status.contentEquals(peer.getText())) peer.setText(status);
            updateRows();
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
        back.setContentDescription("返回首页");
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25233d52), null, block(Color.WHITE, 22, false)));
        back.setOnClickListener(v -> leave.run());
        back.setFocusable(true);
        FrameLayout.LayoutParams backSpace = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START | Gravity.CENTER_VERTICAL);
        backSpace.leftMargin = dp(12);
        header.addView(back, backSpace);
        return header;
    }

    private void showCode() {
        code = true;
        removeAllViews();
        addView(header("分享中"), new LayoutParams(-1, dp(54)));
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(dp(22), dp(10), dp(22), dp(10));
        ImageView qr = new ImageView(getContext());
        qr.setBackground(block(Color.WHITE, 17, true));
        qr.setPadding(dp(7), dp(7), dp(7), dp(7));
        qr.setContentDescription("分享连接码");
        int length = Math.min(dp(200), getResources().getDisplayMetrics().widthPixels - dp(44));
        try {
            BitMatrix matrix = new QRCodeWriter().encode(share.url(), BarcodeFormat.QR_CODE, length, length);
            int width = matrix.getWidth(), height = matrix.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) pixels[y * width + x] = matrix.get(x, y) ? INK : Color.WHITE;
            }
            qr.setImageBitmap(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888));
        } catch (WriterException ignored) {}
        body.addView(qr, new LayoutParams(length, length));
        TextView hint = label("用另一台设备扫码", 14, false);
        hint.setTextColor(MUTED);
        LayoutParams hintSpace = new LayoutParams(-2, -2);
        hintSpace.topMargin = dp(13);
        body.addView(hint, hintSpace);
        TextView address = label(share.url(), 13, false);
        address.setTextIsSelectable(true);
        address.setVisibility(GONE);
        address.setGravity(Gravity.CENTER);
        Button copy = button("复制地址", false, () -> {
            ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("连接地址", share.url()));
        });
        copy.setVisibility(GONE);
        Button link = button("连接地址", false, () -> {
            boolean show = address.getVisibility() != VISIBLE;
            address.setVisibility(show ? VISIBLE : GONE);
            copy.setVisibility(show ? VISIBLE : GONE);
        });
        LayoutParams linkSpace = new LayoutParams(-2, -2);
        linkSpace.topMargin = dp(8);
        body.addView(link, linkSpace);
        body.addView(address, new LayoutParams(-1, -2));
        body.addView(copy, new LayoutParams(-2, -2));
        transfers = button("文件传输", true, this::showTransfers);
        transfers.setVisibility(joined || !share.entries().isEmpty() ? VISIBLE : GONE);
        body.addView(transfers, new LayoutParams(-2, -2));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, 0, 1));
        Button stop = button("结束分享", false, end);
        LayoutParams stopSpace = new LayoutParams(-2, -2);
        stopSpace.gravity = Gravity.CENTER;
        stopSpace.bottomMargin = dp(17);
        addView(stop, stopSpace);
    }

    private void showTransfers() {
        code = false;
        removeAllViews();
        FrameLayout bar = header("文件传输");
        Button qr = button("连接码", false, this::showCode);
        FrameLayout.LayoutParams qrSpace = new FrameLayout.LayoutParams(-2, dp(44), Gravity.END | Gravity.CENTER_VERTICAL);
        qrSpace.rightMargin = dp(12);
        bar.addView(qr, qrSpace);
        addView(bar, new LayoutParams(-1, dp(55)));
        peer = label(share.linked() ? share.peer() + "  ·  已连接" : "等待连接", 14, true);
        peer.setGravity(Gravity.CENTER_VERTICAL);
        peer.setPadding(dp(13), 0, dp(13), 0);
        peer.setBackground(block(0xffe3ebf1, 11, false));
        LayoutParams peerSpace = new LayoutParams(-1, dp(46));
        peerSpace.setMargins(dp(16), dp(9), dp(16), dp(13));
        addView(peer, peerSpace);

        LinearLayout tabs = new LinearLayout(getContext());
        Button receive = button("接收", !sending, () -> { sending = false; showTransfers(); });
        Button send = button("发送", sending, () -> { sending = true; showTransfers(); });
        LayoutParams receiveSpace = new LayoutParams(-2, -2);
        receiveSpace.rightMargin = dp(6);
        tabs.addView(receive, receiveSpace);
        tabs.addView(send);
        if (!sending) {
            View spacer = new View(getContext());
            tabs.addView(spacer, new LayoutParams(0, 0, 1));
            tabs.addView(button("下载记录", false, downloads));
        }
        LayoutParams tabSpace = new LayoutParams(-1, -2);
        tabSpace.setMargins(dp(16), 0, dp(16), dp(10));
        addView(tabs, tabSpace);

        ScrollView scroll = new ScrollView(getContext());
        rows = new LinearLayout(getContext());
        rows.setOrientation(VERTICAL);
        rows.setPadding(dp(16), 0, dp(16), dp(10));
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, 0, 1));
        Button stop = button("结束分享", false, end);
        LayoutParams stopSpace = new LayoutParams(-2, -2);
        stopSpace.gravity = Gravity.CENTER;
        stopSpace.bottomMargin = dp(14);
        addView(stop, stopSpace);
        rendered = "";
        updateRows();
    }

    private void updateRows() {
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

    private static int percent(PhoneShareServer.Entry entry) {
        return entry.size == 0 ? 0 : (int) Math.min(99, entry.offset * 100.0 / entry.size);
    }
}
