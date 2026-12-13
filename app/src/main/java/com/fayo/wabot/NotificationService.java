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
    // true while Android has this service connected (resets automatically if the app process dies)
    public static volatile boolean connected = false;

    private static final String CHANNEL = "wabot_replies";
    private static final long KEYWORD_COOLDOWN_MS = 30000;
    private static final long TIMER_COOLDOWN_MS = 60000L;
    private static final int MAX_REPLIES_PER_HOUR = 5;
    private static final long MANUAL_PAUSE_MS = 30L * 60000L;

    private final Map<String, Long> lastReply = new HashMap<>();
    private final Set<String> pending = new HashSet<>();
    private final Set<String> inFlight = new HashSet<>();
    private final Map<String, List<Long>> recent = new HashMap<>();
    private final Map<String, String> keyToWho = new HashMap<>();
    private final Set<String> cancelled = new HashSet<>(); // keys we just removed (hidden chats)
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private int notifId = 1000;

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!pkg.equals("com.whatsapp") && !pkg.equals("com.whatsapp.w4b")) return;

        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            // WhatsApp's "N new messages" bundle: remove it when only hidden chats are left in it
            purgeEmptySummaries();
            return;
        }

        Bundle e = n.extras;
        boolean isGroup = e.getBoolean("android.isGroupConversation");
        CharSequence early = e.getCharSequence(Notification.EXTRA_TITLE);
        if (!isGroup && early != null) {
            // hidden people are handled first, before anything else can skip the notification
            String t0 = early.toString();
            String hiddenWho = null;
            if (t0.trim().equalsIgnoreCase("You")) {
                String known = keyToWho.get(sbn.getKey());
                if (known != null && People.getHide(this, known)) hiddenWho = known;
            } else {
                String m = Config.matchedContact(this, t0);
                if (m != null && People.getHide(this, m)) {
                    hiddenWho = m;
                    keyToWho.put(sbn.getKey(), m);
                }
            }
            if (hiddenWho != null) {
                hideNow(sbn, hiddenWho);
                return;
            }
        }
        if (isGroup) {
            MsgLog.add(this, "[skip: group]");
            return;
        }

        CharSequence title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = e.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null || text == null) {
            MsgLog.add(this, "[skip: no text]");
            return;
        }

        final String rawWho = title.toString();
        final String msg = text.toString();
        if (rawWho.trim().equalsIgnoreCase("You")) {
            String known = keyToWho.get(sbn.getKey());
            if (known != null && People.getHide(this, known)) {
                cancelNotification(sbn.getKey()); // keep hidden people's chats out of the notification shade
                return;
            }
            if (!Config.getEnabled(this)) return;
            // you typed a reply yourself: remember it and leave this person alone for a while
            if (!msg.startsWith(Config.PREFIX)) {
                String person = keyToWho.get(sbn.getKey());
                if (person != null) {
                    Convo.addYou(this, person, msg);
                    People.pauseFor(this, person, MANUAL_PAUSE_MS);
                    MsgLog.add(this, "[you replied to " + person + ": bot paused for 30 min]");
                    return;
                }
            }
            MsgLog.add(this, "[skip: your own message]");
            return;
        }
        if (msg.startsWith(Config.PREFIX)) return;

        MsgLog.add(this, rawWho + ": " + msg);

        // only people on your list ever get a reply
        final String who = Config.matchedContact(this, rawWho);
        if (who == null) return;
        keyToWho.put(sbn.getKey(), who);

        // hidden people: remove the notification, never reply
        if (People.getHide(this, who)) {
            cancelNotification(sbn.getKey());
            MsgLog.add(this, "[hidden: notification from " + who + " removed]");
            return;
        }
        if (!Config.getEnabled(this)) return;
        Convo.addThem(this, who, msg);

        int mode = People.getMode(this, who);
        if (mode == People.NEVER) {
            MsgLog.add(this, "[rule: never auto-reply to " + who + "]");
            return;
        }
        if (People.isPaused(this, who)) {
            MsgLog.add(this, "[paused: " + who + "]");
            return;
        }

        long now = System.currentTimeMillis();
        Long last = lastReply.get(who);

        if (mode == People.INSTANT || Config.matchesKeyword(this, msg)) {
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
        connected = true;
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
        connected = false;
        MsgLog.add(this, "[listener disconnected, rebinding]");
        requestRebind(new ComponentName(this, NotificationService.class));
    }

    // remove a hidden person's notification and the "N new messages" bundle that would still show them
    private void hideNow(StatusBarNotification sbn, String who) {
        final String key = sbn.getKey();
        cancelled.add(key);
        cancelNotification(key);
        MsgLog.add(this, "[hidden: notification from " + who + " removed]");
        purgeEmptySummaries();
        handler.postDelayed(new Runnable() {
            public void run() {
                purgeEmptySummaries();
            }
        }, 400);
        handler.postDelayed(new Runnable() {
            public void run() {
                purgeEmptySummaries();
                cancelled.remove(key);
            }
        }, 2000);
    }

    // If no real message notification is left, WhatsApp's bundle is just a leftover: remove it too.
    private void purgeEmptySummaries() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;
            List<StatusBarNotification> bundles = new ArrayList<>();
            boolean messageLeft = false;
            for (StatusBarNotification s : active) {
                String p = s.getPackageName();
                if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) continue;
                Notification nn = s.getNotification();
                if ((nn.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
                    bundles.add(s);
                } else if (!cancelled.contains(s.getKey())
                        && (nn.flags & Notification.FLAG_ONGOING_EVENT) == 0
                        && Notification.CATEGORY_MESSAGE.equals(nn.category)) {
                    messageLeft = true;
                }
            }
            if (!messageLeft) {
                for (StatusBarNotification b : bundles) {
                    cancelNotification(b.getKey());
                    MsgLog.add(this, "[hidden: removed the 'new messages' bundle]");
                }
            }
        } catch (Exception ex) {
            // not connected yet; nothing to remove
        }
    }

    private void fire(String key, String who) {
        pending.remove(key);
        if (People.isPaused(this, who) || People.getMode(this, who) == People.NEVER) {
            MsgLog.add(this, "Timer ended for " + who + ": paused or muted, no reply");
            return;
        }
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
        if (People.isPaused(this, who)) return;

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

                final AiReply.Result res = AiReply.reply(NotificationService.this,
                        Config.getAi(NotificationService.this), intro, parts[0], latest,
                        People.getNote(NotificationService.this, who));
                if (res.skip) {
                    handler.post(new Runnable() {
                        public void run() {
                            inFlight.remove(who);
                            MsgLog.add(NotificationService.this, "[quiet: " + who + " said '" + latest + "'; " + res.info + "]");
                        }
                    });
                    return;
                }
                final String body = res.text;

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
                            MsgLog.add(NotificationService.this, "REPLIED to " + who + " (" + res.info + "): " + reply);
                            ActivityLog.add(NotificationService.this, who, latest, body);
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
