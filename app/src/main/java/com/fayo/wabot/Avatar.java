package com.fayo.wabot;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.ContactsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

// A round picture for a person: their contact photo if there is one, otherwise a coloured circle with their initial.
public class Avatar {
    private static final int[] COLORS = {0xFF5C6BC0, 0xFF26A69A, 0xFFEF6C00, 0xFF8E24AA,
            0xFF3949AB, 0xFF00897B, 0xFFD81B60, 0xFF6D4C41};
    private static final Map<String, String> photoCache = new HashMap<>();

    private static String photoUri(Context c, String name) {
        String key = name.trim().toLowerCase();
        String hit = photoCache.get(key);
        if (hit != null) return hit.isEmpty() ? null : hit;
        String found = "";
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            Cursor cur = null;
            try {
                cur = c.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                        new String[]{ContactsContract.Contacts.PHOTO_THUMBNAIL_URI},
                        ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + "=?", new String[]{name.trim()}, null);
                if (cur != null && cur.moveToFirst() && cur.getString(0) != null) found = cur.getString(0);
            } catch (Exception e) {
                found = "";
            } finally {
                if (cur != null) cur.close();
            }
        }
        photoCache.put(key, found);
        return found.isEmpty() ? null : found;
    }

    private static String initial(String name) {
        String n = name.trim();
        for (int i = 0; i < n.length(); i++) {
            if (Character.isLetterOrDigit(n.charAt(i))) return String.valueOf(n.charAt(i)).toUpperCase();
        }
        return "?";
    }

    private static GradientDrawable circle(String name) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(COLORS[Math.abs(name.trim().toLowerCase().hashCode()) % COLORS.length]);
        return bg;
    }

    public static View create(Context c, String name, int sizeDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(circle(name));
        TextView t = new TextView(c);
        t.setText(initial(name));
        t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(sizeDp * 0.4f);
        t.setGravity(Gravity.CENTER);
        f.addView(t, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        String uri = photoUri(c, name);
        if (uri != null) {
            try {
                ImageView iv = new ImageView(c);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageURI(Uri.parse(uri));
                if (iv.getDrawable() != null) {
                    iv.setBackground(circle(name));
                    iv.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
                    iv.setClipToOutline(true);
                    f.addView(iv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT));
                }
            } catch (Exception e) {
                // keep the initial
            }
        }
        return f;
    }
}
