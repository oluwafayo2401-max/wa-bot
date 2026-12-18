package com.fayo.wabot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

// The pure logic of the chat cover: reading a message row, and remembering which messages are new.
// (No Android classes here, so it can be tested on its own.)
public class CoverLogic {
    public static class Item {
        public String text;
        public int left;
        public int right;

        public Item(String text, int left, int right) {
            this.text = text;
            this.left = left;
            this.right = right;
        }
    }

    public static class Msg {
        public String text = "";
        public String time = "";
        public boolean out = false;
    }

    private static final Pattern TIME = Pattern.compile("^\\d{1,2}:\\d{2}(\\s?[AaPp][Mm])?$");
    private static final Pattern DATE1 = Pattern.compile("^\\d{1,2} [A-Za-z]+ \\d{4}$");
    private static final Pattern DATE2 = Pattern.compile("^[A-Za-z]+ \\d{1,2}, \\d{4}$");
    private static final Pattern DAY = Pattern.compile("^(today|yesterday|monday|tuesday|wednesday|thursday|friday|saturday|sunday)$",
            Pattern.CASE_INSENSITIVE);

    public static boolean isTime(String s) {
        return TIME.matcher(s.trim()).matches();
    }

    // date headers and WhatsApp's own labels are not messages
    public static boolean isNoise(String s) {
        String t = s.trim();
        String low = t.toLowerCase();
        if (t.isEmpty()) return true;
        if (DAY.matcher(t).matches() || DATE1.matcher(t).matches() || DATE2.matcher(t).matches()) return true;
        if (low.equals("read more") || low.equals("view channel") || low.equals("forwarded")
                || low.equals("you") || low.equals("edited") || low.equals("unread messages")
                || low.equals("view once") || low.equals("new messages")) return true;
        if (low.startsWith("messages and calls are end-to-end")) return true;
        return false;
    }

    // bubbles on the right are yours
    public static boolean isOutgoing(int left, int right, int screenW) {
        return left > screenW * 0.28 || (right > screenW * 0.93 && left > screenW * 0.12);
    }

    // one row of the message list -> one message (or null if the row has no text message)
    public static Msg parseRow(List<Item> items, int screenW) {
        String time = "";
        Item last = null;
        for (Item it : items) {
            String s = it.text == null ? "" : it.text.trim();
            if (s.isEmpty()) continue;
            if (isTime(s)) {
                time = s;
                continue;
            }
            if (isNoise(s)) continue;
            last = it; // in a bubble the message comes after any quoted reply, so the last one wins
        }
        if (last == null) return null;
        Msg m = new Msg();
        m.text = last.text.trim();
        m.time = time;
        m.out = isOutgoing(last.left, last.right, screenW);
        return m;
    }

    // Remembers what was already in the chat when the cover went up, and collects what comes after.
    public static class Tracker {
        private final Set<String> seen = new HashSet<>();
        public final List<Msg> fresh = new ArrayList<>();
        private final long baselineUntil;

        public Tracker(long nowMs, long baselineMs, List<Msg> alreadyShown) {
            baselineUntil = nowMs + baselineMs;
            fresh.addAll(alreadyShown);
        }

        // visible = the message rows on screen, top to bottom. Returns true if something new was found.
        public boolean feed(List<Msg> visible, long nowMs) {
            Map<String, Integer> counts = new HashMap<>();
            boolean changed = false;
            for (Msg m : visible) {
                String base = m.text + "|" + m.time;
                Integer c = counts.get(base);
                int k = c == null ? 1 : c + 1;
                counts.put(base, k);
                String id = base + "#" + k;
                if (seen.contains(id)) continue;
                seen.add(id);
                if (nowMs >= baselineUntil) {
                    fresh.add(m);
                    changed = true;
                }
            }
            while (fresh.size() > 40) fresh.remove(0);
            return changed;
        }
    }
}
