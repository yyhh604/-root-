package com.qodercn.multispace;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

final class Ui {
    private Ui() { }

    static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    static int color(Context context, int id) {
        return context.getColor(id);
    }

    static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), dp(context, 16));
        GradientDrawable background = new GradientDrawable();
        background.setColor(color(context, R.color.surface));
        background.setCornerRadius(dp(context, 18));
        background.setStroke(dp(context, 1), color(context, R.color.border));
        card.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(context, 12);
        card.setLayoutParams(params);
        return card;
    }

    static Button button(Context context, String text, boolean primary, boolean danger) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTypeface(button.getTypeface(), android.graphics.Typeface.BOLD);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setMinHeight(dp(context, 48));
        button.setMinimumHeight(dp(context, 48));
        button.setMinWidth(dp(context, 88));
        button.setPadding(dp(context, 18), 0, dp(context, 18), 0);
        button.setTextColor(danger ? color(context, R.color.danger)
                : primary ? color(context, R.color.on_accent) : color(context, R.color.text));

        StateListDrawable states = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(danger ? color(context, R.color.danger_soft)
                : primary ? color(context, R.color.accent_soft) : color(context, R.color.accent_soft));
        pressed.setCornerRadius(dp(context, 13));
        states.addState(new int[] { android.R.attr.state_pressed }, pressed);
        states.addState(new int[] { android.R.attr.state_focused }, pressed);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(primary ? color(context, R.color.accent) : color(context, R.color.surface));
        normal.setCornerRadius(dp(context, 13));
        if (!primary) normal.setStroke(dp(context, 1), color(context, R.color.border));
        states.addState(new int[0], normal);
        button.setBackground(states);
        button.setFocusable(true);
        return button;
    }

    static void safeInsets(View root, int horizontal, int vertical) {
        root.setPadding(root.getPaddingLeft() + dp(root.getContext(), horizontal),
                root.getPaddingTop() + dp(root.getContext(), vertical),
                root.getPaddingRight() + dp(root.getContext(), horizontal),
                root.getPaddingBottom() + dp(root.getContext(), vertical));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int left = dp(view.getContext(), horizontal);
            int top = dp(view.getContext(), vertical);
            int right = dp(view.getContext(), horizontal);
            int bottom = dp(view.getContext(), vertical);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                left += bars.left;
                top += bars.top;
                right += bars.right;
                bottom += bars.bottom;
            } else {
                left += insets.getSystemWindowInsetLeft();
                top += insets.getSystemWindowInsetTop();
                right += insets.getSystemWindowInsetRight();
                bottom += insets.getSystemWindowInsetBottom();
            }
            view.setPadding(left, top, right, bottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    static ColorStateList disabledColors(Context context) {
        return new ColorStateList(new int[][] { new int[] { -android.R.attr.state_enabled } },
                new int[] { color(context, R.color.muted) });
    }
}
