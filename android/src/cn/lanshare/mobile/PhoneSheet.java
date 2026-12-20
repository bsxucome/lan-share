package cn.lanshare.mobile;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A compact modal sheet shared by the Android connection flows. */
final class PhoneSheet {
    final Dialog dialog;
    final LinearLayout body;
    private final Context context;

    PhoneSheet(Context context, String title) {
        this(context,title,null);
    }

    PhoneSheet(Context context, String title, View headingAction) {
        this.context = context;
        dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(8), dp(18), dp(20));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        float radius = dp(22);
        background.setCornerRadii(new float[]{radius,radius,radius,radius,0,0,0,0});
        panel.setBackground(background);

        View handle = new View(context);
        GradientDrawable grip = new GradientDrawable();
        grip.setColor(0xffdfe5eb);
        grip.setCornerRadius(dp(3));
        handle.setBackground(grip);
        LinearLayout.LayoutParams gripSpace = new LinearLayout.LayoutParams(dp(34),dp(4));
        gripSpace.gravity = Gravity.CENTER_HORIZONTAL;
        gripSpace.bottomMargin = dp(11);
        panel.addView(handle,gripSpace);

        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(context);
        label.setText(title);
        label.setTextSize(17);
        label.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        label.setTextColor(PhoneHostView.INK);
        heading.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        if (headingAction == null) {
            ImageButton close = new ImageButton(context);
            close.setImageResource(R.drawable.ic_close_share);
            close.setContentDescription("关闭");
            GradientDrawable closeBackground = new GradientDrawable();
            closeBackground.setColor(0xffedf1f4);
            closeBackground.setCornerRadius(dp(10));
            close.setBackground(closeBackground);
            close.setOnClickListener(v -> dialog.dismiss());
            heading.addView(close,new LinearLayout.LayoutParams(dp(35),dp(35)));
        } else heading.addView(headingAction,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout.LayoutParams headingSpace = new LinearLayout.LayoutParams(-1,-2);
        headingSpace.bottomMargin = dp(15);
        panel.addView(heading,headingSpace);

        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        panel.addView(body,new LinearLayout.LayoutParams(-1,-2));
        dialog.setContentView(panel);
    }

    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    void show(View editor) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                (editor == null ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE));
        dialog.show();
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT);
        if (editor != null) {
            editor.requestFocus();
            editor.post(() -> ((InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(editor,InputMethodManager.SHOW_IMPLICIT));
        }
    }
}
