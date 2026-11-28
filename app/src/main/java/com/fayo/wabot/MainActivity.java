package com.fayo.wabot;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView status;
    private TextView log;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 64, 32, 32);

        status = new TextView(this);
        status.setTextSize(18);
        root.addView(status);

        Button grant = new Button(this);
        grant.setText("Grant notification access");
        grant.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            }
        });
        root.addView(grant);

        Button clear = new Button(this);
        clear.setText("Clear log");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                MsgLog.clear(MainActivity.this);
                refresh();
            }
        });
        root.addView(clear);

        log = new TextView(this);
        log.setTextSize(14);
        log.setPadding(0, 24, 0, 0);
        ScrollView sv = new ScrollView(this);
        sv.addView(log);
        root.addView(sv);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean on = enabled != null && enabled.contains(getPackageName());
        status.setText(on ? "Notification access: ON" : "Notification access: OFF");
        String l = MsgLog.get(this);
        log.setText(l.isEmpty() ? "No WhatsApp DMs seen yet." : l);
    }
}
