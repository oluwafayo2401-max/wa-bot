package com.fayo.wabot;

import android.content.Context;
import java.nio.charset.StandardCharsets;

public class AiReply {
    private static boolean loaded = false;
    private static String lastError = "";

    public static String lastError() {
        return lastError;
    }

    // Returns the AI reply, or null if the model isn't ready or anything fails.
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
            String system = "You are the personal assistant of Fayo, replying on WhatsApp while Fayo is away. "
                    + "You are talking to " + who + ". "
                    + "Reply in one or two short, casual, friendly sentences, in the same language as their message. "
                    + "Say you are Fayo's assistant and that Fayo will reply when he is back. "
                    + "Never make promises for Fayo, never share personal details, and never invent facts.";
            byte[] out = Llm.generate(system.getBytes(StandardCharsets.UTF_8),
                    msg.getBytes(StandardCharsets.UTF_8), 80);
            if (out == null) {
                lastError = "generation returned nothing";
                return null;
            }
            String s = new String(out, StandardCharsets.UTF_8).trim();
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
}
