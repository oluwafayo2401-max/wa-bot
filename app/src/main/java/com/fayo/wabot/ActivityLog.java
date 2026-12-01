package com.fayo.wabot;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

// A clean list of what the bot replied (shown on the main screen).
public class ActivityLog {
    private static final String PREFS = "wabot_activity";
    private static final String KEY = "items";
    private static final int MAX = 30;

    private static String clean(String s) {
        return s.replace("\t", " ").replace("\n", " ").trim();
    }

    public static synchronized void add(Context c, String who, String said, String reply) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String line = System.currentTimeMillis() + "\t" + clean(who) + "\t" + clean(said) + "\t" + clean(reply);
        String old = sp.getString(KEY, "");
        String all = old.isEmpty() ? line : line + "\n" + old;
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

    public static String raw(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
    }

    // newest first; each entry = {time, who, said, reply}
    public static List<String[]> parse(String raw) {
        List<String[]> out = new ArrayList<>();
        if (raw.isEmpty()) return out;
        for (String l : raw.split("\n")) {
            String[] f = l.split("\t", -1);
            if (f.length >= 4) out.add(new String[]{f[0], f[1], f[2], f[3]});
        }
        return out;
    }

    public static void clear(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }
}
