package com.fayo.wabot;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.format.DateFormat;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Date;
import java.util.List;

public class MainActivity extends Activity {
    private LinearLayout card;
    private TextView cardTitle;
    private TextView cardSub;
    private Button cardBtn;
    private Switch botSwitch;
    private LinearLayout list;
    private boolean updating = false;
    private String lastRaw = null;
    private long connectingSince = 0;
    private int cardAction = 0; // 0 none, 1 open access settings, 2 fix connection

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() {
            refresh();
            h.postDelayed(this, 2000);
        }
    };

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));

        // status card
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        cardTitle = new TextView(this);
        cardTitle.setTextSize(22);
        cardTitle.setTypeface(Typeface.DEFAULT_BOLD);
        cardTitle.setTextColor(Color.WHITE);
        card.addView(cardTitle);
        cardSub = new TextView(this);
        cardSub.setTextSize(14);
        cardSub.setTextColor(Color.WHITE);
        cardSub.setPadding(0, dp(6), 0, 0);
        card.addView(cardSub);
        cardBtn = new Button(this);
        cardBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onCardButton();
            }
        });
        card.addView(cardBtn);
        root.addView(card);

        // on/off switch
        botSwitch = new Switch(this);
        botSwitch.setText("Bot on");
        botSwitch.setTextSize(16);
        botSwitch.setPadding(dp(4), dp(16), dp(4), dp(8));
        botSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                if (updating) return;
                Config.setEnabled(MainActivity.this, checked);
                refresh();
            }
        });
        root.addView(botSwitch);

        // recent replies
        TextView head = new TextView(this);
        head.setText("Recent replies");
        head.setTextSize(18);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(0, dp(16), 0, dp(8));
        root.addView(head);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem item = menu.add(0, 1, 0, "Settings");
        item.setIcon(android.R.drawable.ic_menu_preferences);
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private boolean hasAccess() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    private void onCardButton() {
        if (cardAction == 1) {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } else if (cardAction == 2) {
            NotificationListenerService.requestRebind(new ComponentName(this, NotificationService.class));
            Toast.makeText(this, "Reconnecting...", Toast.LENGTH_SHORT).show();
        }
    }

    private void paint(int color, String title, String sub, String btn, int action) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(16));
        card.setBackground(g);
        cardTitle.setText(title);
        cardSub.setText(sub);
        cardAction = action;
        if (btn == null) {
            cardBtn.setVisibility(View.GONE);
        } else {
            cardBtn.setVisibility(View.VISIBLE);
            cardBtn.setText(btn);
        }
    }

    private void refresh() {
        boolean access = hasAccess();
        boolean enabled = Config.getEnabled(this);

        if (!access) {
            connectingSince = 0;
            paint(Color.parseColor("#C62828"), "Not connected",
                    "Turn on notification access so the bot can see your WhatsApp messages.",
                    "Turn on access", 1);
        } else if (!NotificationService.connected) {
            long now = System.currentTimeMillis();
            if (connectingSince == 0) connectingSince = now;
            NotificationListenerService.requestRebind(new ComponentName(this, NotificationService.class));
            if (now - connectingSince > 8000) {
                paint(Color.parseColor("#EF6C00"), "Still connecting...",
                        "If this doesn't go away, open access settings and switch WA Bot off and on once.",
                        "Open access settings", 1);
            } else {
                paint(Color.parseColor("#EF6C00"), "Connecting...",
                        "Give it a few seconds.", "Fix connection", 2);
            }
        } else if (!enabled) {
            connectingSince = 0;
            paint(Color.parseColor("#616161"), "Bot is paused",
                    "Nobody will get automatic replies until you switch it on.", null, 0);
        } else {
            connectingSince = 0;
            paint(Color.parseColor("#2E7D32"), "Bot is running",
                    "Replying only to the contacts on your list.", null, 0);
        }

        updating = true;
        botSwitch.setChecked(enabled);
        updating = false;

        String raw = ActivityLog.raw(this);
        if (!raw.equals(lastRaw)) {
            lastRaw = raw;
            rebuildList(ActivityLog.parse(raw));
        }
    }

    private void rebuildList(List<String[]> items) {
        list.removeAllViews();
        if (items.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("No replies yet. When someone on your contact list messages you, what the bot says will show up here.");
            t.setTextColor(Color.GRAY);
            list.addView(t);
            return;
        }
        for (String[] it : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));

            String when;
            try {
                when = DateFormat.format("d MMM, HH:mm", new Date(Long.parseLong(it[0]))).toString();
            } catch (Exception e) {
                when = "";
            }
            TextView top = new TextView(this);
            top.setText(it[1] + "  \u00B7  " + when);
            top.setTypeface(Typeface.DEFAULT_BOLD);
            top.setTextSize(15);
            row.addView(top);

            TextView said = new TextView(this);
            said.setText("They said: " + it[2]);
            said.setTextColor(Color.GRAY);
            row.addView(said);

            TextView rep = new TextView(this);
            rep.setText("Replied: " + it[3]);
            row.addView(rep);

            list.addView(row);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        lastRaw = null;
        h.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
    }
}
