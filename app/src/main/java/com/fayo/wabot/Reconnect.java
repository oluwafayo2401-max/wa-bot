package com.fayo.wabot;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.service.notification.NotificationListenerService;

// Asks Android to bind the notification listener again, without sending you to Settings.
// Switching the component off and on makes the system re-check it and reconnect it.
public class Reconnect {
    public static void now(Context c) {
        try {
            ComponentName cn = new ComponentName(c, NotificationService.class);
            PackageManager pm = c.getPackageManager();
            pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP);
            NotificationListenerService.requestRebind(cn);
        } catch (Throwable t) {
            MsgLog.add(c, "[reconnect failed: " + t + "]");
        }
    }
}
