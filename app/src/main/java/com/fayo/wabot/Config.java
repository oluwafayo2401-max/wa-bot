package com.fayo.wabot;

import android.content.Context;
import android.content.SharedPreferences;

public class Config {
    public static final String PREFIX = "(auto-reply) ";
    private static final String PREFS = "wabot_config";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getContacts(Context c) { return sp(c).getString("contacts", "Caleb"); }
    public static String getKeywords(Context c) { return sp(c).getString("keywords", "hello bot"); }
    public static String getReply(Context c) {
        return sp(c).getString("reply", "Hi! This is Fayo's assistant bot. Fayo will get back to you soon.");
    }
    public static int getDelayMinutes(Context c) { return sp(c).getInt("delay", 7); }

    public static void save(Context c, String contacts, String keywords, String reply, String delay) {
        int d = 7;
        try { d = Integer.parseInt(delay.trim()); } catch (Exception e) { }
        if (d < 1) d = 1;
        sp(c).edit().putString("contacts", contacts).putString("keywords", keywords)
                .putString("reply", reply).putInt("delay", d).apply();
    }

    public static boolean matchesContact(Context c, String title) {
        String t = title.toLowerCase();
        for (String s : getContacts(c).split(",")) {
            s = s.trim().toLowerCase();
            if (!s.isEmpty() && t.contains(s)) return true;
        }
        return false;
    }

    public static boolean matchesKeyword(Context c, String text) {
        String x = text.toLowerCase();
        for (String s : getKeywords(c).split(",")) {
            s = s.trim().toLowerCase();
            if (!s.isEmpty() && x.contains(s)) return true;
        }
        return false;
    }
}
