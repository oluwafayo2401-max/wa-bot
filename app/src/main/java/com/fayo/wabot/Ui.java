package com.fayo.wabot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

// Small helpers to build WhatsApp-style settings rows.
public class Ui {
    public interface TextCallback {
        void onText(String value);
    }

    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    // icon on the left, title with a grey line under it; the subtitle TextView is stored in the row's tag
    public static LinearLayout row(Context c, int iconRes, String title, String subtitle, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 20), dp(c, 14), dp(c, 20), dp(c, 14));

        TypedValue tv = new TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setBackgroundResource(tv.resourceId);
        }
        if (click != null) {
            row.setClickable(true);
            row.setOnClickListener(click);
        }

        ImageView icon = new ImageView(c);
        try {
            icon.setImageResource(iconRes);
        } catch (Exception e) {
            // a missing icon must never crash the screen
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24));
        ilp.rightMargin = dp(c, 28);
        row.addView(icon, ilp);

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(17);
        texts.addView(t);
        TextView sub = new TextView(c);
        sub.setText(subtitle);
        sub.setTextSize(14);
        sub.setTextColor(Color.GRAY);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row.setTag(sub);
        return row;
    }

    public static TextView section(Context c, String title) {
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(12);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.GRAY);
        t.setPadding(dp(c, 32), dp(c, 20), dp(c, 16), dp(c, 6));
        return t;
    }

    public static void roundBackground(View v, int radiusDp, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(v.getContext(), radiusDp));
        v.setBackground(g);
    }

    // a rounded, softly tinted container that works on light and dark themes
    public static LinearLayout card(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        roundBackground(card, 16, Color.argb(28, 128, 128, 128));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 16);
        lp.rightMargin = dp(c, 16);
        card.setLayoutParams(lp);
        return card;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Color.argb(40, 128, 128, 128));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(c, 72);
        v.setLayoutParams(lp);
        return v;
    }

    public static Switch addSwitch(Context c, LinearLayout row, boolean checked, CompoundButton.OnCheckedChangeListener l) {
        Switch sw = new Switch(c);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(l);
        row.addView(sw);
        return sw;
    }

    public static void setSub(View row, String text) {
        ((TextView) row.getTag()).setText(text);
    }

    // a small pop-up with one text box
    public static void promptText(Activity a, String title, String hint, String current, int inputType,
                                  final TextCallback cb) {
        final EditText et = new EditText(a);
        et.setInputType(inputType);
        et.setText(current);
        et.setSelection(et.getText().length());
        FrameLayout box = new FrameLayout(a);
        int pad = dp(a, 20);
        box.setPadding(pad, dp(a, 8), pad, 0);
        box.addView(et);
        new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(hint)
                .setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        cb.onText(et.getText().toString());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
