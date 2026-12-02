package com.fayo.wabot;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

// Remembers the recent conversation with each contact, so the AI can answer
// follow-ups naturally and only introduce itself the first time.
public class Convo {
    private static final String PREFS = "wabot_convo";
    private static final long INTRO_GAP_MS = 6L * 3600L * 1000L; // introduce again after 6 hours of silence
    private static final int MAX_LINES = 8;

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(String who) {
        return who.trim().toLowerCase();
    }

    private static String clean(String s) {
        return s.replace("\n", " ").replace("\"", "'").trim();
    }

    public static synchronized boolean needsIntro(Context c, String who) {
        long last = sp(c).getLong("intro:" + key(who), 0L);
        return System.currentTimeMillis() - last > INTRO_GAP_MS;
    }

    public static synchronized void markIntro(Context c, String who) {
        sp(c).edit().putLong("intro:" + key(who), System.currentTimeMillis()).apply();
    }

    private static void add(Context c, String who, String line) {
        String raw = sp(c).getString("h:" + key(who), "");
        String[] lines = raw.isEmpty() ? new String[0] : raw.split("\n");
        int start = Math.max(0, lines.length - (MAX_LINES - 1));
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < lines.length; i++) sb.append(lines[i]).append("\n");
        sb.append(line);
        sp(c).edit().putString("h:" + key(who), sb.toString()).apply();
    }

    public static synchronized void addThem(Context c, String who, String msg) {
        String line = "Them: " + clean(msg);
        String raw = sp(c).getString("h:" + key(who), "");
        String lastThem = "";
        if (!raw.isEmpty()) {
            for (String l : raw.split("\n")) {
                if (l.startsWith("Them: ")) lastThem = l;
            }
        }
        if (lastThem.equals(line)) return; // same notification posted again
        add(c, who, line);
    }

    public static synchronized void addYou(Context c, String who, String reply) {
        add(c, who, "You: " + clean(reply));
    }

    public static synchronized List<String> lines(Context c, String who) {
        List<String> out = new ArrayList<>();
        String raw = sp(c).getString("h:" + key(who), "");
        if (raw.isEmpty()) return out;
        for (String l : raw.split("\n")) {
            if (!l.trim().isEmpty()) out.add(l);
        }
        return out;
    }

    public static synchronized void forget(Context c, String who) {
        sp(c).edit().remove("h:" + key(who)).remove("intro:" + key(who)).apply();
    }

    // Returns {older conversation (already answered), their latest unanswered messages}
    public static synchronized String[] split(Context c, String who) {
        String raw = sp(c).getString("h:" + key(who), "");
        if (raw.isEmpty()) return new String[]{"", ""};
        String[] lines = raw.split("\n");
        int lastYou = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("You: ")) lastYou = i;
        }
        StringBuilder older = new StringBuilder();
        for (int i = 0; i <= lastYou; i++) older.append(lines[i]).append("\n");
        StringBuilder latest = new StringBuilder();
        for (int i = lastYou + 1; i < lines.length; i++) {
            if (lines[i].startsWith("Them: ")) {
                if (latest.length() > 0) latest.append(" / ");
                latest.append(lines[i].substring(6));
            }
        }
        return new String[]{render(older.toString()), latest.toString()};
    }

    // Puts quotes around their lines so the prompt matches the examples.
    public static String render(String raw) {
        StringBuilder sb = new StringBuilder();
        for (String l : raw.split("\n")) {
            if (l.trim().isEmpty()) continue;
            if (l.startsWith("Them: ")) {
                sb.append("Them: \"").append(l.substring(6)).append("\"\n");
            } else {
                sb.append(l).append("\n");
            }
        }
        return sb.toString().trim();
    }
}
