package cn.lanshare.mobile;

import android.app.AlertDialog;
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
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
    private boolean messaging;
    private boolean unreadMessages;
    private int observedMessages;
    private String messageDraft = "";
    private Button messageTab;
    private ScrollView messageScroll;
    private Button stopButton;
    private int largestHeight;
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

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        if (width != oldWidth) largestHeight = height;
        largestHeight = Math.max(largestHeight,height);
        post(this::updateKeyboardLayout);
    }

    private void updateKeyboardLayout() {
        if (code || stopButton == null || peer == null) return;
        boolean typing = messaging && largestHeight - getHeight() > dp(90);
        stopButton.setVisibility(typing ? GONE : VISIBLE);
        peer.setVisibility(typing ? GONE : VISIBLE);
        if (typing && messageScroll != null) messageScroll.post(() -> messageScroll.scrollTo(0,rows.getHeight()));
    }

    private void update() {
        boolean online = share.linked();
        List<PhoneShareServer.Message> messages = share.messages();
        for (int i = observedMessages; i < messages.size(); i++) {
            if (!messages.get(i).fromHost() && (code || !messaging)) unreadMessages = true;
        }
        observedMessages = messages.size();
        if (!code && messaging) unreadMessages = false;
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
        FrameLayout bar = header(messaging ? "消息" : "文件传输");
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
        Button receive = button("接收", !sending && !messaging, () -> { messaging = false; sending = false; showTransfers(); });
        Button send = button("发送", sending && !messaging, () -> { messaging = false; sending = true; showTransfers(); });
        LayoutParams receiveSpace = new LayoutParams(0, dp(44), 1);
        receiveSpace.rightMargin = dp(6);
        tabs.addView(receive, receiveSpace);
        tabs.addView(send, new LayoutParams(0, dp(44), 1));
        messageTab = button("消息", messaging, () -> { messaging = true; unreadMessages = false; showTransfers(); });
        LayoutParams messageSpace = new LayoutParams(0, dp(44), 1);
        messageSpace.leftMargin = dp(6);
        tabs.addView(messageTab, messageSpace);
        styleMessageTab();
        if (!sending && !messaging) {
            LayoutParams actionSpace = new LayoutParams(0, dp(44), 1.35f);
            actionSpace.leftMargin = dp(6);
            tabs.addView(button("下载记录", false, downloads), actionSpace);
        } else if (messaging) {
            LayoutParams actionSpace = new LayoutParams(0, dp(44), 1);
            actionSpace.leftMargin = dp(6);
            tabs.addView(button("昵称", false, this::editNickname), actionSpace);
        }
        for (int i = 0; i < tabs.getChildCount(); i++) {
            Button tab = (Button) tabs.getChildAt(i);
            tab.setMinWidth(0);
            tab.setMinimumWidth(0);
            tab.setPadding(dp(4),dp(4),dp(4),dp(4));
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
        if (messaging) {
            messageScroll = scroll;
            showMessageComposer();
        }
        stopButton = button("结束分享", false, end);
        LayoutParams stopSpace = new LayoutParams(-2, -2);
        stopSpace.gravity = Gravity.CENTER;
        stopSpace.bottomMargin = dp(14);
        addView(stopButton, stopSpace);
        rendered = "";
        updateRows();
        updateKeyboardLayout();
    }

    private void editNickname() {
        EditText input = new EditText(getContext());
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        input.setHint("自动分配昵称");
        input.setText(PhoneShareServer.nickname(getContext()));
        input.setSelectAllOnFocus(true);
        AlertDialog dialog = new AlertDialog.Builder(getContext()).setTitle("设备昵称").setView(input)
                .setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (!PhoneShareServer.validNickname(name)) input.setError("设备昵称不能包含控制字符");
            else { PhoneShareServer.saveNickname(getContext(),name); dialog.dismiss(); }
        }));
        dialog.show();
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
        GradientDrawable dot = block(ACCENT, 4, false);
        dot.setBounds(0, 0, dp(6), dp(6));
        messageTab.setCompoundDrawablePadding(dp(4));
        messageTab.setCompoundDrawables(null, null, unreadMessages ? dot : null, null);
        messageTab.setContentDescription(unreadMessages ? "消息，有未读消息" : "消息");
    }

    private void showMessageComposer() {
        LinearLayout composer = new LinearLayout(getContext());
        composer.setGravity(Gravity.BOTTOM);
        EditText text = new EditText(getContext());
        text.setTextSize(16);
        text.setTextColor(INK);
        text.setHintTextColor(MUTED);
        text.setBackground(block(Color.WHITE, 10, true));
        text.setPadding(dp(11), dp(9), dp(11), dp(9));
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4000)});
        text.setMinLines(2);
        text.setMaxLines(4);
        text.setHint("输入或粘贴文本");
        text.setText(messageDraft);
        composer.addView(text, new LayoutParams(0, -2, 1));
        Button send = button("发送", true, () -> {
            try {
                share.sendText(text.getText().toString());
                text.setText("");
                updateMessages();
                messageScroll.post(() -> messageScroll.scrollTo(0, rows.getHeight()));
            } catch (IOException error) { Toast.makeText(getContext(), error.getMessage(), Toast.LENGTH_SHORT).show(); }
        });
        send.setEnabled(!messageDraft.trim().isEmpty());
        LayoutParams sendSpace = new LayoutParams(-2, dp(46));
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
        LayoutParams space = new LayoutParams(-1, -2);
        space.setMargins(dp(16), dp(4), dp(16), dp(10));
        addView(composer, space);
    }

    private void updateMessages() {
        List<PhoneShareServer.Message> messages = share.messages();
        String signature = "messages:" + messages.size();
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
                String mark = message.name.equals("我的电脑") ? "PC" : message.name.equals("分享手机") || message.name.matches("设备 \\d+")
                        ? String.format(java.util.Locale.ROOT,"%02d",message.sender) : new String(Character.toChars(message.name.codePointAt(0))).toUpperCase(java.util.Locale.ROOT);
                TextView avatar = label(mark, 13, true);
                int[] colors = {0xff6b7580,0xff54738d,0xff96765e,0xff527969,0xff81718e,0xff8b6568,0xff7c7955,0xff536879};
                int color = message.sender == 0 ? 0 : (message.sender - 1) % 7 + 1;
                avatar.setTextColor(Color.WHITE);
                avatar.setGravity(Gravity.CENTER);
                avatar.setBackground(block(colors[color],10,false));
                avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LayoutParams avatarSpace = new LayoutParams(dp(33),dp(33));
                avatarSpace.topMargin = dp(20);
                if (own) { avatarSpace.leftMargin = dp(8); group.addView(content,new LayoutParams(-2,-2)); group.addView(avatar,avatarSpace); }
                else { avatarSpace.rightMargin = dp(8); group.addView(avatar,avatarSpace); group.addView(content,new LayoutParams(-2,-2)); }
                LayoutParams groupSpace = new LayoutParams(-1,-2);
                groupSpace.topMargin = dp(18);
                rows.addView(group,groupSpace);
            }
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity((own ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL);
            TextView bubble = label(message.text, 14, false);
            bubble.setTextIsSelectable(true);
            bubble.setPadding(dp(12), dp(9), dp(12), dp(9));
            bubble.setMaxWidth(Math.max(dp(96), getResources().getDisplayMetrics().widthPixels - dp(126)));
            bubble.setBackground(block(own ? 0xffe4edf5 : 0xffe9edf1, 11, false));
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
            LayoutParams copySpace = new LayoutParams(dp(38), dp(38));
            if (own) { row.addView(copy, copySpace); row.addView(bubble, new LayoutParams(-2, -2)); }
            else { row.addView(bubble, new LayoutParams(-2, -2)); row.addView(copy, copySpace); }
            LayoutParams rowSpace = new LayoutParams(-2, -2);
            rowSpace.topMargin = dp(4);
            content.addView(row, rowSpace);
            previous = message;
        }
        messageScroll.post(() -> messageScroll.scrollTo(0, atBottom ? rows.getHeight() : scroll));
    }

    private static int percent(PhoneShareServer.Entry entry) {
        return entry.size == 0 ? 0 : (int) Math.min(99, entry.offset * 100.0 / entry.size);
    }
}
