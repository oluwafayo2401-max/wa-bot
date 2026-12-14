package com.fayo.wabot;

import android.content.Context;

// Holds the last "scan of the WhatsApp screen" so it can be read in the debug log screen.
public class ScanDump {
    private static final String PREFS = "wabot_scan";

    public static void set(Context c, String text) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("dump", text).apply();
    }

    public static String get(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("dump", "");
    }
}
