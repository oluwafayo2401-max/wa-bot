package com.fayo.wabot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class NotificationService extends NotificationListenerService {
    private static final String CHANNEL = "wabot_replies";
    private static final long KEYWORD_COOLDOWN_MS = 30000;
    private static final long TIMER_COOLDOWN_MS = 30L * 60000L;

    private final Map<String, Long> lastReply = new HashMap<>();
    private final Set<String> pending = new HashSet<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int notifId = 1000;

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!pkg.equals("com.whatsapp") && !pkg.equals("com.whatsapp.w4b")) return;

        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            MsgLog.add(this, "[skip: summary]");
            return;
        }

        Bundle e = n.extras;
        if (e.getBoolean("android.isGroupConversation")) {
            MsgLog.add(this, "[skip: group]");
            return;
        }

        CharSequence title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = e.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null || text == null) {
            MsgLog.add(this, "[skip: no text]");
            return;
        }

        final String who = title.toString();
        String msg = text.toString();
        if (who.trim().equalsIgnoreCase("You")) {
            MsgLog.add(this, "[skip: your own message]");
            return;
        }
        if (msg.startsWith(Config.PREFIX)) return;

        MsgLog.add(this, who + ": " + msg);

        boolean keyword = Config.matchesKeyword(this, msg);
        boolean contact = Config.matchesContact(this, who);
        if (!keyword && !contact) return;

        long now = System.currentTimeMillis();
        Long last = lastReply.get(who);

        if (keyword) {
            // keyword: reply right away
            if (last != null && now - last < KEYWORD_COOLDOWN_MS) return;
            replyTo(who, n);
            return;
        }

        // allowlisted contact: wait, and only reply if the chat is still unread
        if (last != null && now - last < TIMER_COOLDOWN_MS) return;
        final String key = sbn.getKey();
        if (pending.contains(key)) return;
        pending.add(key);

        int minutes = Config.getDelayMinutes(this);
        long delay = minutes * 60000L;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wabot:timer").acquire(delay + 60000L);
        MsgLog.add(this, "Timer started for " + who + " (" + minutes + " min)");

        handler.postDelayed(new Runnable() {
            public void run() {
                fire(key, who);
            }
        }, delay);
    }

    @Override
    public void onListenerConnected() {
        MsgLog.add(this, "[listener connected]");
    }

    @Override
    public void onListenerDisconnected() {
        MsgLog.add(this, "[listener disconnected, rebinding]");
        requestRebind(new ComponentName(this, NotificationService.class));
    }

    private void fire(String key, String who) {
        pending.remove(key);
        Long last = lastReply.get(who);
        if (last != null && System.currentTimeMillis() - last < TIMER_COOLDOWN_MS) {
            MsgLog.add(this, "Timer ended for " + who + ": already replied, no reply");
            return;
        }
        StatusBarNotification[] active = getActiveNotifications();
        if (active != null) {
            for (StatusBarNotification s : active) {
                if (s.getKey().equals(key)) {
                    CharSequence t = s.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
                    if (t != null && t.toString().trim().equalsIgnoreCase("You")) {
                        MsgLog.add(this, "Timer ended for " + who + ": you already replied, no reply");
                        return;
                    }
                    replyTo(who, s.getNotification());
                    return;
                }
            }
        }
        MsgLog.add(this, "Timer ended for " + who + ": chat already read, no reply");
    }

    private void replyTo(String who, Notification n) {
        String reply = Config.PREFIX + Config.getReply(this);
        if (sendReply(n, reply)) {
            lastReply.put(who, System.currentTimeMillis());
            MsgLog.add(this, "REPLIED to " + who + ": " + reply);
            notifyUser(who, reply);
        } else {
            MsgLog.add(this, "FAILED: no reply button on notification from " + who);
        }
    }

    private boolean sendReply(Notification n, String reply) {
        List<Notification.Action> actions = new ArrayList<>();
        if (n.actions != null) {
            for (Notification.Action a : n.actions) actions.add(a);
        }
        actions.addAll(new Notification.WearableExtender(n).getActions());

        for (Notification.Action a : actions) {
            RemoteInput[] ri = a.getRemoteInputs();
            if (ri == null || ri.length == 0 || a.actionIntent == null) continue;
            Intent i = new Intent();
            Bundle b = new Bundle();
            for (RemoteInput r : ri) b.putCharSequence(r.getResultKey(), reply);
            RemoteInput.addResultsToIntent(ri, i, b);
            try {
                a.actionIntent.send(this, 0, i);
                return true;
            } catch (PendingIntent.CanceledException ex) {
                // try next action
            }
        }
        return false;
    }

    private void notifyUser(String who, String reply) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Bot replies", NotificationManager.IMPORTANCE_DEFAULT));
        }
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Replied to " + who)
                .setContentText(reply)
                .setStyle(new Notification.BigTextStyle().bigText(reply));
        nm.notify(notifId++, b.build());
    }
}
