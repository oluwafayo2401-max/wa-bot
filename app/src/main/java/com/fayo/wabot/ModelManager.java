package com.fayo.wabot;

import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import java.io.File;

public class ModelManager {
    public static final String URL =
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf";
    public static final String FILE = "qwen2.5-1.5b-instruct-q4_k_m.gguf";
    private static final long MIN_SIZE = 900000000L;
    private static final String PREFS = "wabot_model";

    public static File file(Context c) {
        return new File(c.getExternalFilesDir(null), FILE);
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String mb(long bytes) {
        return String.valueOf(bytes / 1000000L);
    }

    // returns the DownloadManager status of our download, or -1 if none/unknown
    private static int downloadStatus(Context c, long[] progress, int[] reason) {
        long id = sp(c).getLong("dl_id", -1);
        if (id == -1) return -1;
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        Cursor cur = dm.query(new DownloadManager.Query().setFilterById(id));
        if (cur == null) return -1;
        try {
            if (!cur.moveToFirst()) return -1;
            progress[0] = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            progress[1] = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            reason[0] = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
            return cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
        } finally {
            cur.close();
        }
    }

    public static boolean isBusy(Context c) {
        long[] p = new long[2];
        int[] r = new int[1];
        int st = downloadStatus(c, p, r);
        return st == DownloadManager.STATUS_RUNNING || st == DownloadManager.STATUS_PENDING
                || st == DownloadManager.STATUS_PAUSED;
    }

    public static boolean isReady(Context c) {
        long[] p = new long[2];
        int[] r = new int[1];
        int st = downloadStatus(c, p, r);
        if (st == DownloadManager.STATUS_RUNNING || st == DownloadManager.STATUS_PENDING
                || st == DownloadManager.STATUS_PAUSED) return false;
        File f = file(c);
        return f.exists() && f.length() >= MIN_SIZE;
    }

    public static String statusText(Context c) {
        long[] p = new long[2];
        int[] r = new int[1];
        int st = downloadStatus(c, p, r);
        if (st == DownloadManager.STATUS_RUNNING || st == DownloadManager.STATUS_PENDING) {
            String total = p[1] > 0 ? mb(p[1]) : "?";
            return "Downloading: " + mb(p[0]) + " / " + total + " MB";
        }
        if (st == DownloadManager.STATUS_PAUSED) {
            return "Paused (" + mb(p[0]) + " MB so far), waiting for Wi-Fi. Reason code " + r[0];
        }
        if (st == DownloadManager.STATUS_FAILED) {
            return "Download failed (code " + r[0] + "). Tap the button to retry.";
        }
        File f = file(c);
        if (f.exists() && f.length() >= MIN_SIZE) {
            return "Model ready (" + mb(f.length()) + " MB)";
        }
        return "Model not downloaded";
    }

    public static void start(Context c) {
        if (isReady(c)) return;
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);

        long[] p = new long[2];
        int[] r = new int[1];
        int st = downloadStatus(c, p, r);
        if (st == DownloadManager.STATUS_RUNNING || st == DownloadManager.STATUS_PENDING
                || st == DownloadManager.STATUS_PAUSED) return; // already going

        long old = sp(c).getLong("dl_id", -1);
        if (old != -1) dm.remove(old);
        File f = file(c);
        if (f.exists()) f.delete();

        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(URL));
        req.setTitle("WA Bot AI model");
        req.setDescription("Qwen2.5 1.5B (one-time download)");
        req.addRequestHeader("User-Agent", "WABot/0.1");
        req.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI);
        req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        req.setDestinationInExternalFilesDir(c, null, FILE);
        long id = dm.enqueue(req);
        sp(c).edit().putLong("dl_id", id).apply();
    }
}
