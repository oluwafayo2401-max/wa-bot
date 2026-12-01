package com.fayo.wabot;

import android.content.Context;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public class AiReply {
    private static boolean loaded = false;
    private static String lastError = "";

    private static final String SYSTEM =
            "You are Fayo's automated WhatsApp assistant. Fayo is away right now. You are NOT Fayo.\n"
            + "Write ONE short, friendly reply (maximum 2 sentences), in the same language as the message.\n"
            + "Always say that you are Fayo's assistant, and that Fayo will reply when he is back.\n"
            + "You must NOT agree to anything, answer questions on Fayo's behalf, confirm plans or availability, "
            + "share personal information, or make promises.\n\n"
            + "Examples:\n"
            + "Message: \"Are you free tomorrow?\"\n"
            + "Reply: Hi, this is Fayo's assistant. Fayo is away right now and will reply to you about that when he's back.\n"
            + "Message: \"Hey, how far?\"\n"
            + "Reply: Hey! This is Fayo's assistant. Fayo can't chat right now, but he will get back to you soon.\n"
            + "Message: \"Send me the notes\"\n"
            + "Reply: Hi, this is Fayo's assistant. Fayo has been notified of your request and will respond when he's back.";

    // replies that commit Fayo to something are rejected (the fixed text is used instead)
    private static final Pattern COMMITS = Pattern.compile(
            "\\b(i'm free|i am free|i'll|i will|i can|sure|yes|definitely|promise|of course)\\b",
            Pattern.CASE_INSENSITIVE);

    public static String lastError() {
        return lastError;
    }

    // Loads the model and processes the system prompt once, so the first real reply is fast.
    public static synchronized void warmUp(Context c) {
        try {
            if (!ModelManager.isReady(c)) return;
            if (!loaded) {
                boolean ok = Llm.load(c.getApplicationInfo().nativeLibraryDir,
                        ModelManager.file(c).getAbsolutePath());
                if (!ok) return;
                loaded = true;
            }
            Llm.generate(SYSTEM.getBytes(StandardCharsets.UTF_8),
                    "Message: \"hi\"".getBytes(StandardCharsets.UTF_8), 1);
        } catch (Throwable t) {
            lastError = t.toString();
        }
    }

    // Returns the AI reply, or null if the model isn't ready, fails, or says something unsafe.
    public static synchronized String generate(Context c, String who, String msg) {
        try {
            if (!ModelManager.isReady(c)) {
                lastError = "model not downloaded yet";
                return null;
            }
            if (!loaded) {
                boolean ok = Llm.load(c.getApplicationInfo().nativeLibraryDir,
                        ModelManager.file(c).getAbsolutePath());
                if (!ok) {
                    lastError = "model failed to load";
                    return null;
                }
                loaded = true;
            }
            if (msg.length() > 600) msg = msg.substring(0, 600);
            String user = "Message: \"" + msg.replace("\"", "'") + "\"";
            byte[] out = Llm.generate(SYSTEM.getBytes(StandardCharsets.UTF_8),
                    user.getBytes(StandardCharsets.UTF_8), 80);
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
            if (!low.contains("fayo") || !low.contains("assistant")) {
                lastError = "rejected (doesn't say it's Fayo's assistant): " + s;
                return null;
            }
            if (COMMITS.matcher(s).find()) {
                lastError = "rejected (commits Fayo to something): " + s;
                return null;
            }
            return s;
        } catch (Throwable t) {
            lastError = t.toString();
            return null;
        }
    }
}
