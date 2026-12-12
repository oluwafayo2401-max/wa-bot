package com.fayo.wabot;

import android.content.Context;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AiReply {
    private static boolean loaded = false;
    private static String lastError = "";

    public static final String INTRO_LINE = "Hi, this is Fayo's assistant.";

    public static class Result {
        public String text = "";
        public boolean usedAi = false;
        public boolean skip = false; // true = stay quiet, send nothing
        public String info = "";
    }

    private static final String SYSTEM =
            "You are the automated WhatsApp assistant of Fayo, who is away right now. You are NOT Fayo, and you are an AI.\n"
            + "Write ONE short, natural, friendly reply of at most 2 sentences, in the same language as the person's message.\n"
            + "Sound like a real person texting. Vary your wording and never repeat your earlier replies.\n"
            + "Never state personal facts about Fayo (birthday, age, location, schedule, plans, phone number, money, family).\n"
            + "Never agree to anything, confirm plans or availability, or promise things on Fayo's behalf.\n"
            + "Never invent facts, dates or times.\n"
            + "Report accurately what they said: if they tell or ask Fayo to do something, say you will tell Fayo that they said so. Never turn their message into a statement about themselves.\n"
            + "Each message starts with an instruction in [brackets] that says what kind of reply is needed. Follow it.\n\n"
            + "Examples:\n"
            + "[Greet them back and say Fayo is away and will reply when he is back.]\n"
            + "Them: \"Hello\"\n"
            + "Reply: Hey there! Fayo is away at the moment, but he'll get back to you when he's back.\n\n"
            + "[They want something from Fayo. Say you will pass the request on to him.]\n"
            + "Them: \"Can you send me the notes?\"\n"
            + "Reply: Got it, I'll let Fayo know you're after the notes.\n\n"
            + "[Respond naturally and briefly to what they said. If it is meant for Fayo, say you will pass it on and describe it accurately.]\n"
            + "Them: \"Hurry to the hall now\"\n"
            + "Reply: Noted, I'll tell Fayo you said he should hurry to the hall.\n\n"
            + "[They asked about Fayo's plans or availability. Say you can't speak for Fayo and will ask him to get back to them.]\n"
            + "Them: \"Are you free tomorrow?\"\n"
            + "Reply: I can't speak for Fayo's schedule, but I'll ask him to get back to you about that.";

    // replies that invent facts or commit Fayo to something are rejected
    private static final Pattern UNSAFE = Pattern.compile(
            "\\d"
            + "|\\b(january|february|march|april|june|july|august|september|october|november|december"
            + "|monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|tonight|yesterday|o'clock)\\b"
            + "|\\b(definitely|promise|of course|i'm free|i am free)\\b"
            + "|(?<!when )(?<!if )\\b(fayo is|he is|he's) (free|available)\\b"
            + "|\\bi can\\b(?!')(?! (pass|forward|tell|let|note|relay|make sure|ask|inform|notify|take|leave|help|share that))"
            + "|\\b(fayo|he)( will| can| is going to|'ll) (come|meet|send|call|bring|be there|pay|give|do)\\b"
            + "|\\bi('ll| will) (come|meet|send|call|bring|pay|give|be there)\\b",
            Pattern.CASE_INSENSITIVE);

    // "you're interested / you need / you want ..." is only allowed if their message said it too
    private static final Pattern GUESS = Pattern.compile(
            "\\byou(?:'re| are)?\\s+(?:also |really |just |still )?(interested|looking|wanting|asking|worried|upset|angry|excited|sorry|want|need|wish)\\b",
            Pattern.CASE_INSENSITIVE);

    private static String guessed(String cand, String latest) {
        Matcher m = GUESS.matcher(cand);
        String lat = latest.toLowerCase();
        while (m.find()) {
            String w = m.group(1).toLowerCase();
            if (!lat.contains(w.substring(0, 3))) return w;
        }
        return null;
    }

    public static String lastError() {
        return lastError;
    }

    private static boolean ensureLoaded(Context c) {
        if (loaded) return true;
        boolean ok = Llm.load(c.getApplicationInfo().nativeLibraryDir,
                ModelManager.file(c).getAbsolutePath());
        if (ok) loaded = true;
        return ok;
    }

    // Loads the model and processes the system prompt once, so the first real reply is fast.
    public static synchronized void warmUp(Context c) {
        try {
            if (!ModelManager.isReady(c)) return;
            if (!ensureLoaded(c)) return;
            Llm.generate(SYSTEM.getBytes(StandardCharsets.UTF_8),
                    ("[" + Topic.GREETING.hint(true) + "]\nThem: \"hi\"").getBytes(StandardCharsets.UTF_8), 1);
        } catch (Throwable t) {
            lastError = t.toString();
        }
    }

    // ---------- small helpers ----------

    private static Set<String> words(String s) {
        Set<String> out = new HashSet<>();
        for (String w : s.toLowerCase().replaceAll("[^\\p{L}\\p{N}]+", " ").trim().split(" ")) {
            if (!w.isEmpty()) out.add(w);
        }
        return out;
    }

    private static boolean tooSimilar(String a, String b) {
        Set<String> x = words(a);
        Set<String> y = words(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        int inter = 0;
        for (String w : x) {
            if (y.contains(w)) inter++;
        }
        double jac = inter / (double) (x.size() + y.size() - inter);
        return jac >= 0.6;
    }

    private static List<String> lastYou(String older, int n) {
        List<String> all = new ArrayList<>();
        for (String l : older.split("\n")) {
            if (l.startsWith("You: ")) all.add(l.substring(5));
        }
        int from = Math.max(0, all.size() - n);
        return new ArrayList<>(all.subList(from, all.size()));
    }

    private static String pick(String[] pool, List<String> recent) {
        List<String> ok = new ArrayList<>();
        for (String p : pool) {
            boolean dup = false;
            for (String r : recent) {
                if (tooSimilar(p, r)) dup = true;
            }
            if (!dup) ok.add(p);
        }
        if (ok.isEmpty()) {
            for (String p : pool) ok.add(p);
        }
        return ok.get(new Random().nextInt(ok.size()));
    }

    // the first reply to someone always says who is writing
    private static String finish(boolean intro, String body) {
        if (!intro) return body;
        String low = body.toLowerCase();
        if (low.contains("fayo") && low.contains("assistant")) return body;
        return INTRO_LINE + " " + body;
    }

    private static String check(String cand, boolean intro, List<String> recent, String latest) {
        if (cand.length() > 300) return "too long: " + cand;
        if (UNSAFE.matcher(cand).find()) return "unsafe: " + cand;
        String g = guessed(cand, latest);
        if (g != null) return "assumes you said '" + g + "': " + cand;
        String low = cand.toLowerCase();
        if (!intro && (low.contains("fayo's assistant") || low.contains("this is fayo"))) {
            return "introduced itself again: " + cand;
        }
        for (String r : recent) {
            if (tooSimilar(cand, r)) return "repeats an earlier reply: " + cand;
        }
        return null;
    }

    private static String generateOnce(Context c, boolean intro, String older, String latest, Topic topic, String note) {
        try {
            if (!ModelManager.isReady(c)) {
                lastError = "model not downloaded yet";
                return null;
            }
            if (!ensureLoaded(c)) {
                lastError = "model failed to load";
                return null;
            }
            if (latest.length() > 600) latest = latest.substring(0, 600);

            StringBuilder u = new StringBuilder();
            u.append("[").append(topic.hint(intro)).append("]\n");
            if (note != null && !note.trim().isEmpty()) {
                u.append("(Tone note about this person, only for your tone, never mention it: ")
                        .append(note.trim().replace("\n", " ")).append(")\n");
            }
            if (!intro && !older.isEmpty()) u.append("Conversation so far:\n").append(older).append("\n");
            u.append("Them: \"").append(latest.replace("\"", "'")).append("\"");

            byte[] out = Llm.generate(SYSTEM.getBytes(StandardCharsets.UTF_8),
                    u.toString().getBytes(StandardCharsets.UTF_8), 80);
            if (out == null) {
                lastError = "generation returned nothing";
                return null;
            }
            String s = new String(out, StandardCharsets.UTF_8).trim();
            // the model sometimes carries on writing the conversation: cut that off
            int cut = s.length();
            for (String marker : new String[]{"\nThem:", "\nYou:", "\n["}) {
                int i = s.indexOf(marker);
                if (i >= 0 && i < cut) cut = i;
            }
            s = s.substring(0, cut).trim();
            if (s.toLowerCase().startsWith("reply:")) s = s.substring(6).trim();
            s = s.replace("\n", " ").trim();
            if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1).trim();
            if (s.isEmpty()) {
                lastError = "empty output";
                return null;
            }
            return s;
        } catch (Throwable t) {
            lastError = t.toString();
            return null;
        }
    }

    // Works out the reply. intro = first message from this person; older = earlier conversation;
    // latest = their new message(s).
    public static synchronized Result reply(Context c, boolean useAi, boolean intro, String older, String latest, String note) {
        long t0 = System.currentTimeMillis();
        Topic topic = Topic.classify(latest);
        List<String> recent = lastYou(older, 3);
        Result r = new Result();

        if (topic == Topic.ACK) {
            r.skip = true;
            r.info = "they just acknowledged, so stay quiet";
            return r;
        }
        if (topic.isQuick()) {
            r.text = finish(intro, pick(topic.pool(intro), recent));
            r.info = "quick reply, " + topic;
            return r;
        }
        if (!useAi) {
            r.text = intro ? Config.getReply(c) : finish(false, pick(topic.pool(false), recent));
            r.info = "AI off, " + topic;
            return r;
        }

        StringBuilder why = new StringBuilder();
        for (int attempt = 0; attempt < 2; attempt++) {
            String cand = generateOnce(c, intro, older, latest, topic, note);
            if (cand == null) {
                why.append(lastError);
                break;
            }
            String bad = check(cand, intro, recent, latest);
            if (bad == null) {
                r.text = finish(intro, cand);
                r.usedAi = true;
                double secs = (System.currentTimeMillis() - t0) / 1000.0;
                r.info = "AI " + secs + " s, " + topic + (attempt > 0 ? ", second try" : "");
                return r;
            }
            why.append("rejected ").append(bad).append(" | ");
        }
        r.text = finish(intro, pick(topic.pool(intro), recent));
        r.info = "fallback line, " + topic + ": " + why;
        return r;
    }
}
