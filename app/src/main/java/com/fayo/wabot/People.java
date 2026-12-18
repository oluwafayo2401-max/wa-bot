package com.fayo.wabot;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

// Per-person rules, notes, and "take over" pauses.
public class People {
    public static final int NORMAL = 0;
    public static final int INSTANT = 1;
    public static final int NEVER = 2;
    private static final String PREFS = "wabot_people";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String k(String name) {
        return name.trim().toLowerCase();
    }

    public static int getMode(Context c, String name) {
        return sp(c).getInt("mode:" + k(name), NORMAL);
    }

    public static void setMode(Context c, String name, int mode) {
        sp(c).edit().putInt("mode:" + k(name), mode).apply();
    }

    public static String modeLabel(int mode) {
        if (mode == INSTANT) return "Always instant";
        if (mode == NEVER) return "Never auto-reply";
        return "Normal (follows your settings)";
    }

    public static String getNote(Context c, String name) {
        return sp(c).getString("note:" + k(name), "");
    }

    public static void setNote(Context c, String name, String note) {
        sp(c).edit().putString("note:" + k(name), note.trim()).apply();
    }

    public static boolean getHide(Context c, String name) {
        return sp(c).getBoolean("hide:" + k(name), false);
    }

    public static void setHide(Context c, String name, boolean hide) {
        sp(c).edit().putBoolean("hide:" + k(name), hide).apply();
    }

    public static boolean getCover(Context c, String name) {
        return sp(c).getBoolean("cover:" + k(name), false);
    }

    public static void setCover(Context c, String name, boolean on) {
        sp(c).edit().putBoolean("cover:" + k(name), on).apply();
    }

    // the messages shown on this person's cover (so they stay there next time you open the chat)
    public static List<CoverLogic.Msg> getCoverMsgs(Context c, String name) {
        List<CoverLogic.Msg> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("cmsgs:" + k(name), "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                CoverLogic.Msg m = new CoverLogic.Msg();
                m.text = o.optString("t");
                m.time = o.optString("tm");
                m.out = o.optBoolean("o");
                out.add(m);
            }
        } catch (Exception e) {
            // start empty
        }
        return out;
    }

    public static void setCoverMsgs(Context c, String name, List<CoverLogic.Msg> msgs) {
        try {
            JSONArray a = new JSONArray();
            for (CoverLogic.Msg m : msgs) {
                JSONObject o = new JSONObject();
                o.put("t", m.text.length() > 500 ? m.text.substring(0, 500) : m.text);
                o.put("tm", m.time);
                o.put("o", m.out);
                a.put(o);
            }
            sp(c).edit().putString("cmsgs:" + k(name), a.toString()).apply();
        } catch (Exception e) {
            // keep the old list
        }
    }

    public static void clearCoverMsgs(Context c, String name) {
        sp(c).edit().remove("cmsgs:" + k(name)).apply();
    }

    // ms < 0 means "until I resume"
    public static void pauseFor(Context c, String name, long ms) {
        long until = ms < 0 ? Long.MAX_VALUE : System.currentTimeMillis() + ms;
        sp(c).edit().putLong("p:" + k(name), until).apply();
    }

    public static void resume(Context c, String name) {
        sp(c).edit().remove("p:" + k(name)).apply();
    }

    public static long pausedUntil(Context c, String name) {
        long u = sp(c).getLong("p:" + k(name), 0L);
        return u > System.currentTimeMillis() ? u : 0L;
    }

    public static boolean isPaused(Context c, String name) {
        return pausedUntil(c, name) > 0;
    }

    public static int countPaused(Context c) {
        int n = 0;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> e : sp(c).getAll().entrySet()) {
            if (e.getKey().startsWith("p:") && e.getValue() instanceof Long && (Long) e.getValue() > now) n++;
        }
        return n;
    }

    public static String pausedSignature(Context c) {
        StringBuilder sb = new StringBuilder();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> e : sp(c).getAll().entrySet()) {
            if (e.getKey().startsWith("p:") && e.getValue() instanceof Long && (Long) e.getValue() > now) {
                sb.append(e.getKey()).append(';');
            }
        }
        return sb.toString();
    }

    public static String remainingText(long until) {
        if (until == Long.MAX_VALUE) return "until you resume";
        long mins = (until - System.currentTimeMillis() + 59999L) / 60000L;
        if (mins < 1) mins = 1;
        if (mins >= 60) return (mins / 60) + " h " + (mins % 60) + " min left";
        return mins + " min left";
    }
}
