package com.fayo.wabot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

// After the app is updated or the phone restarts, reconnect the notification listener by itself.
public class RebindReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        MsgLog.add(context, "[" + intent.getAction() + ": reconnecting]");
        Reconnect.now(context);
    }
}
