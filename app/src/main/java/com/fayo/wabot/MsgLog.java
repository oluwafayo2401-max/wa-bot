package com.fayo.wabot;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MsgLog {
    private static final String PREFS = "wabot";
    private static final String KEY = "log";
    private static final int MAX = 50;

    public static synchronized void add(Context c, String line) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String old = sp.getString(KEY, "");
        String all = time + "  " + line + (old.isEmpty() ? "" : "\n" + old);
        String[] parts = all.split("\n");
        if (parts.length > MAX) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < MAX; i++) {
                if (i > 0) sb.append("\n");
                sb.append(parts[i]);
            }
            all = sb.toString();
        }
        sp.edit().putString(KEY, all).apply();
    }

    public static String get(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
    }

    public static void clear(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }
}
