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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NotificationService extends NotificationListenerService {
    private static final String CHANNEL = "wabot_replies";
    private static final long KEYWORD_COOLDOWN_MS = 30000;
    private static final long TIMER_COOLDOWN_MS = 60000L;
    private static final int MAX_REPLIES_PER_HOUR = 5;
    private static final String FOLLOWUP_FALLBACK = "Noted, I will pass your message on to Fayo.";

    private final Map<String, Long> lastReply = new HashMap<>();
    private final Set<String> pending = new HashSet<>();
    private final Set<String> inFlight = new HashSet<>();
    private final Map<String, List<Long>> recent = new HashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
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
        final String msg = text.toString();
        if (who.trim().equalsIgnoreCase("You")) {
            MsgLog.add(this, "[skip: your own message]");
            return;
        }
        if (msg.startsWith(Config.PREFIX)) return;

        MsgLog.add(this, who + ": " + msg);

        // only allowlisted contacts ever get a reply
        if (!Config.matchesContact(this, who)) return;
        Convo.addThem(this, who, msg);

        long now = System.currentTimeMillis();
        Long last = lastReply.get(who);

        if (Config.matchesKeyword(this, msg)) {
            // keyword: reply right away
            if (last != null && now - last < KEYWORD_COOLDOWN_MS) return;
            replyTo(who, msg, n);
            return;
        }

        // no keyword: wait, and only reply if the chat is still unread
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
        if (Config.getAi(this)) {
            worker.execute(new Runnable() {
                public void run() {
                    AiReply.warmUp(NotificationService.this);
                }
            });
        }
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
                    Bundle ex = s.getNotification().extras;
                    CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
                    if (t != null && t.toString().trim().equalsIgnoreCase("You")) {
                        MsgLog.add(this, "Timer ended for " + who + ": you already replied, no reply");
                        return;
                    }
                    CharSequence x = ex.getCharSequence(Notification.EXTRA_TEXT);
                    replyTo(who, x == null ? "" : x.toString(), s.getNotification());
                    return;
                }
            }
        }
        MsgLog.add(this, "Timer ended for " + who + ": chat already read, no reply");
    }

    // Writes the reply (AI if available, otherwise fixed text) on a background
    // thread, then sends it on the main thread.
    private void replyTo(final String who, final String msg, final Notification n) {
        if (inFlight.contains(who)) return;

        long nowMs = System.currentTimeMillis();
        List<Long> rl = recent.get(who);
        if (rl == null) {
            rl = new ArrayList<>();
            recent.put(who, rl);
        }
        while (!rl.isEmpty() && nowMs - rl.get(0) > 3600000L) rl.remove(0);
        if (rl.size() >= MAX_REPLIES_PER_HOUR) {
            MsgLog.add(this, "[limit: " + who + " already got " + rl.size() + " replies this hour]");
            return;
        }
        inFlight.add(who);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wabot:ai").acquire(120000L);

        worker.execute(new Runnable() {
            public void run() {
                final boolean intro = Convo.needsIntro(NotificationService.this, who);
                String[] parts = Convo.split(NotificationService.this, who);
                final String latest = parts[1].isEmpty() ? msg : parts[1];

                String ai = null;
                long t0 = System.currentTimeMillis();
                final boolean wanted = Config.getAi(NotificationService.this);
                if (wanted) {
                    ai = AiReply.generate(NotificationService.this, intro, parts[0], latest);
                }
                final long took = System.currentTimeMillis() - t0;
                final boolean usedAi = ai != null;
                final String body = usedAi ? ai
                        : (intro ? Config.getReply(NotificationService.this) : FOLLOWUP_FALLBACK);
                final String err = AiReply.lastError();

                handler.post(new Runnable() {
                    public void run() {
                        inFlight.remove(who);
                        String reply = Config.PREFIX + body;
                        if (sendReply(n, reply)) {
                            long now = System.currentTimeMillis();
                            lastReply.put(who, now);
                            List<Long> l = recent.get(who);
                            if (l != null) l.add(now);
                            Convo.addYou(NotificationService.this, who, body);
                            if (intro) Convo.markIntro(NotificationService.this, who);
                            String how = usedAi ? "AI " + (took / 1000.0) + "s"
                                    : (wanted ? "fixed text, AI failed: " + err : "fixed text");
                            MsgLog.add(NotificationService.this, "REPLIED to " + who + " (" + how + "): " + reply);
                            notifyUser(who, latest, reply);
                        } else {
                            MsgLog.add(NotificationService.this, "FAILED: no reply button on notification from " + who);
                        }
                    }
                });
            }
        });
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

    private void notifyUser(String who, String said, String reply) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Bot replies", NotificationManager.IMPORTANCE_DEFAULT));
        }
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Replied to " + who)
                .setContentText("They said: " + said)
                .setStyle(new Notification.BigTextStyle().bigText("They said: " + said + "\nI replied: " + reply));
        nm.notify(notifId++, b.build());
    }
}
