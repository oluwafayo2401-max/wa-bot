package com.fayo.wabot;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class Config {
    public static final String PREFIX = "(auto-reply) ";
    private static final String PREFS = "wabot_config";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getContacts(Context c) { return sp(c).getString("contacts", ""); }
    public static String getKeywords(Context c) { return sp(c).getString("keywords", "hello bot"); }
    public static String getReply(Context c) {
        return sp(c).getString("reply", "Hi! This is Fayo's assistant bot. Fayo will get back to you soon.");
    }
    public static boolean getAi(Context c) { return sp(c).getBoolean("ai", true); }
    public static void setAi(Context c, boolean v) { sp(c).edit().putBoolean("ai", v).apply(); }
    public static boolean getSetupSeen(Context c) { return sp(c).getBoolean("setup_seen", false); }
    public static void setSetupSeen(Context c) { sp(c).edit().putBoolean("setup_seen", true).apply(); }
    public static boolean getBatteryDone(Context c) { return sp(c).getBoolean("battery_done", false); }
    public static void setBatteryDone(Context c) { sp(c).edit().putBoolean("battery_done", true).apply(); }
    // 0 = follow the phone, 1 = dark, 2 = light
    public static int getCoverTheme(Context c) { return sp(c).getInt("cover_theme", 0); }
    public static void setCoverTheme(Context c, int v) { sp(c).edit().putInt("cover_theme", v).apply(); }
    public static boolean getEnabled(Context c) { return sp(c).getBoolean("enabled", true); }
    public static void setEnabled(Context c, boolean v) { sp(c).edit().putBoolean("enabled", v).apply(); }
    public static int getDelayMinutes(Context c) { return sp(c).getInt("delay", 7); }

    public static void save(Context c, String contacts, String keywords, String reply, String delay) {
        int d = 7;
        try { d = Integer.parseInt(delay.trim()); } catch (Exception e) { }
        if (d < 1) d = 1;
        sp(c).edit().putString("contacts", contacts).putString("keywords", keywords)
                .putString("reply", reply).putInt("delay", d).apply();
    }

    // saved as one name per line (a trailing newline marks the new format); older saves were comma separated
    public static List<String> getContactList(Context c) {
        String raw = sp(c).getString("contacts", "");
        String[] parts = raw.contains("\n") ? raw.split("\n") : raw.split(",");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            p = p.trim();
            if (!p.isEmpty() && !out.contains(p)) out.add(p);
        }
        return out;
    }

    public static void setContactList(Context c, List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String n : list) sb.append(n.trim()).append("\n");
        sp(c).edit().putString("contacts", sb.toString()).apply();
    }

    public static void setKeywords(Context c, String v) { sp(c).edit().putString("keywords", v).apply(); }
    public static void setReply(Context c, String v) { sp(c).edit().putString("reply", v).apply(); }
    public static void setDelayMinutes(Context c, String v) {
        int d = 7;
        try { d = Integer.parseInt(v.trim()); } catch (Exception e) { }
        if (d < 1) d = 1;
        sp(c).edit().putInt("delay", d).apply();
    }

    // returns the listed name that this WhatsApp title belongs to (whole-word match), or null
    public static String matchedContact(Context c, String title) {
        for (String name : getContactList(c)) {
            Pattern p = Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            if (p.matcher(title).find()) return name;
        }
        return null;
    }

    public static boolean matchesContact(Context c, String title) {
        return matchedContact(c, title) != null;
    }

    public static boolean matchesKeyword(Context c, String text) {
        for (String s : getKeywords(c).split(",")) {
            s = s.trim();
            if (s.isEmpty()) continue;
            Pattern p = Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + Pattern.quote(s) + "(?![\\p{L}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            if (p.matcher(text).find()) return true;
        }
        return false;
    }
}
