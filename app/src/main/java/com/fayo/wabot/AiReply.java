package com.fayo.wabot;

import android.content.Context;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public class AiReply {
    private static boolean loaded = false;
    private static String lastError = "";

    private static final String SYSTEM =
            "You are the automated WhatsApp assistant of Fayo, who is away right now. You are NOT Fayo.\n"
            + "Reply with ONE or TWO short, friendly sentences, in the same language as the person's latest message.\n"
            + "Rules:\n"
            + "- If the instruction line says [First message], introduce yourself as Fayo's assistant and say Fayo is away and will reply when he is back.\n"
            + "- If it says [Follow-up], do NOT introduce yourself again. Respond naturally to what they said, using the conversation so far, and say you will pass it on to Fayo when it needs Fayo.\n"
            + "- Never state personal facts about Fayo (birthday, age, location, schedule, plans, phone number, money, family). If asked, say you can't share that and you will ask Fayo.\n"
            + "- Never agree to anything, confirm plans or availability, or make promises for Fayo.\n"
            + "- Never invent facts, dates or times.\n\n"
            + "Examples:\n"
            + "[First message]\n"
            + "Them: \"Can you send me the notes?\"\n"
            + "Reply: Hi, this is Fayo's assistant. Fayo is away right now, but I will pass your request on to him.\n\n"
            + "[Follow-up]\n"
            + "Conversation so far:\n"
            + "Them: \"Can you send me the notes?\"\n"
            + "You: Hi, this is Fayo's assistant. Fayo is away right now, but I will pass your request on to him.\n"
            + "Them: \"It is for the physics test\"\n"
            + "Reply: Got it, I will tell Fayo it is for the physics test.\n\n"
            + "[Follow-up]\n"
            + "Conversation so far:\n"
            + "Them: \"Hey\"\n"
            + "You: Hi, this is Fayo's assistant. Fayo is away right now and will reply when he is back.\n"
            + "Them: \"When is your birthday?\"\n"
            + "Reply: I can't share personal details, but I will ask Fayo to get back to you.";

    // replies that invent facts or commit Fayo to something are rejected
    private static final Pattern UNSAFE = Pattern.compile(
            "\\d"
            + "|\\b(january|february|march|april|june|july|august|september|october|november|december"
            + "|monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|tonight|yesterday"
            + "|o'clock|yes|sure|definitely|promise|of course|i'm free|i am free)\\b"
            + "|\\bi can\\b(?!'t)"
            + "|\\bfayo (will|can|is going to) (come|meet|send|call|bring|be there|pay|give|do)\\b",
            Pattern.CASE_INSENSITIVE);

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
                    "[First message]\nThem: \"hi\"".getBytes(StandardCharsets.UTF_8), 1);
        } catch (Throwable t) {
            lastError = t.toString();
        }
    }

    // intro = first message from this person; older = earlier conversation; latest = their new message(s).
    // Returns the AI reply, or null if the model isn't ready, fails, or says something unsafe.
    public static synchronized String generate(Context c, boolean intro, String older, String latest) {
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
            if (intro) {
                u.append("[First message]\n");
            } else {
                u.append("[Follow-up]\n");
                if (!older.isEmpty()) u.append("Conversation so far:\n").append(older).append("\n");
            }
            u.append("Them: \"").append(latest.replace("\"", "'")).append("\"");

            byte[] out = Llm.generate(SYSTEM.getBytes(StandardCharsets.UTF_8),
                    u.toString().getBytes(StandardCharsets.UTF_8), 80);
            if (out == null) {
                lastError = "generation returned nothing";
                return null;
            }
            String s = new String(out, StandardCharsets.UTF_8).trim();
            if (s.toLowerCase().startsWith("reply:")) s = s.substring(6).trim();
            if (s.isEmpty()) {
                lastError = "empty output";
                return null;
            }
            String low = s.toLowerCase();
            if (intro && (!low.contains("fayo") || !low.contains("assistant"))) {
                lastError = "rejected (first message must say it's Fayo's assistant): " + s;
                return null;
            }
            if (!intro && low.contains("assistant")) {
                lastError = "rejected (introduced itself again): " + s;
                return null;
            }
            if (UNSAFE.matcher(s).find()) {
                lastError = "rejected (invents facts or commits Fayo): " + s;
                return null;
            }
            return s;
        } catch (Throwable t) {
            lastError = t.toString();
            return null;
        }
    }
}
