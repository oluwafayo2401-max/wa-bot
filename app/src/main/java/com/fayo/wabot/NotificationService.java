package com.fayo.wabot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class NotificationService extends NotificationListenerService {
    private static final String CHANNEL = "wabot_replies";
    private static final long COOLDOWN_MS = 30000;
    private final Map<String, Long> lastReply = new HashMap<>();
    private int notifId = 1000;

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!pkg.equals("com.whatsapp") && !pkg.equals("com.whatsapp.w4b")) return;

        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;

        Bundle e = n.extras;
        if (e.getBoolean("android.isGroupConversation")) return;

        CharSequence title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = e.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null || text == null) return;

        String who = title.toString();
        String msg = text.toString();
        if (msg.startsWith(Config.PREFIX)) return;

        MsgLog.add(this, who + ": " + msg);

        if (!Config.matches(this, who, msg)) return;

        long now = System.currentTimeMillis();
        Long last = lastReply.get(who);
        if (last != null && now - last < COOLDOWN_MS) return;

        String reply = Config.PREFIX + Config.getReply(this);
        if (sendReply(n, reply)) {
            lastReply.put(who, now);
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
