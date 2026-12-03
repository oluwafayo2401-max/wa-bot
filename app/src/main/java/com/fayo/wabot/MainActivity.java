package com.fayo.wabot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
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
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private LinearLayout card;
    private TextView cardTitle;
    private TextView cardSub;
    private Button cardBtn;
    private Switch botSwitch;
    private TextView statReplies;
    private TextView statPeople;
    private TextView statPaused;
    private LinearLayout list;
    private boolean updating = false;
    private String lastSig = null;
    private long connectingSince = 0;
    private long lastReconnect = 0;
    private int cardAction = 0; // 0 none, 1 open access settings, 2 reconnect

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() {
            refresh();
            h.postDelayed(this, 2000);
        }
    };

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!Config.getSetupSeen(this)) {
            startActivity(new Intent(this, SetupActivity.class)); // first launch: walk through the setup
        } else if (Build.VERSION.SDK_INT >= 33) {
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

        // today at a glance
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        statReplies = statTile(stats, "Replies today");
        statPeople = statTile(stats, "People today");
        statPaused = statTile(stats, "Paused");
        root.addView(stats);

        TextView head = new TextView(this);
        head.setText("Conversations");
        head.setTextSize(18);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(0, dp(20), 0, dp(8));
        root.addView(head);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private TextView statTile(LinearLayout parent, String label) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(8), dp(14), dp(8), dp(14));
        Ui.roundBackground(tile, 16, Color.argb(28, 128, 128, 128));
        TextView num = new TextView(this);
        num.setText("0");
        num.setTextSize(24);
        num.setTypeface(Typeface.DEFAULT_BOLD);
        num.setGravity(Gravity.CENTER);
        tile.addView(num);
        TextView lab = new TextView(this);
        lab.setText(label);
        lab.setTextSize(12);
        lab.setTextColor(Color.GRAY);
        lab.setGravity(Gravity.CENTER);
        tile.addView(lab);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        parent.addView(tile, lp);
        return num;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem item = menu.add(0, 1, 0, "Settings");
        item.setIcon(R.drawable.ic_settings);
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
            Reconnect.now(this);
            lastReconnect = System.currentTimeMillis();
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
        long now = System.currentTimeMillis();

        if (!access) {
            connectingSince = 0;
            paint(Color.parseColor("#C62828"), "Not connected",
                    "Turn on notification access so the bot can see your WhatsApp messages.",
                    "Turn on access", 1);
        } else if (!NotificationService.connected) {
            if (connectingSince == 0) connectingSince = now;
            if (now - lastReconnect > 6000) {
                Reconnect.now(this);
                lastReconnect = now;
            }
            if (now - connectingSince > 15000) {
                paint(Color.parseColor("#EF6C00"), "Still connecting...",
                        "Reconnecting didn't work. Open access settings and switch WA Bot off and on once.",
                        "Open access settings", 1);
            } else {
                paint(Color.parseColor("#EF6C00"), "Connecting...",
                        "Reconnecting by itself, give it a few seconds.", "Reconnect now", 2);
            }
        } else if (!enabled) {
            connectingSince = 0;
            paint(Color.parseColor("#616161"), "Bot is paused",
                    "Nobody will get automatic replies until you switch it on.", null, 0);
        } else {
            connectingSince = 0;
            paint(Color.parseColor("#2E7D32"), "Bot is running",
                    "Replying only to the people on your list.", null, 0);
        }

        updating = true;
        botSwitch.setChecked(enabled);
        updating = false;

        String raw = ActivityLog.raw(this);
        String sig = raw + "|" + People.pausedSignature(this);
        if (!sig.equals(lastSig)) {
            lastSig = sig;
            rebuild(ActivityLog.parse(raw));
        }
    }

    private void rebuild(List<String[]> items) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long startOfToday = cal.getTimeInMillis();

        int repliesToday = 0;
        Set<String> peopleToday = new HashSet<>();
        Map<String, String[]> latestByPerson = new LinkedHashMap<>(); // newest first
        for (String[] it : items) {
            long t = 0;
            try {
                t = Long.parseLong(it[0]);
            } catch (Exception e) {
                // ignore
            }
            if (t >= startOfToday) {
                repliesToday++;
                peopleToday.add(it[1]);
            }
            if (!latestByPerson.containsKey(it[1])) latestByPerson.put(it[1], it);
        }
        statReplies.setText(String.valueOf(repliesToday));
        statPeople.setText(String.valueOf(peopleToday.size()));
        statPaused.setText(String.valueOf(People.countPaused(this)));

        list.removeAllViews();
        if (latestByPerson.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("No conversations yet. When someone on your list messages you, they show up here. Tap a person to pause the bot for them or change their rules.");
            t.setTextColor(Color.GRAY);
            list.addView(t);
            return;
        }
        for (Map.Entry<String, String[]> e : latestByPerson.entrySet()) {
            list.addView(personCard(e.getKey(), e.getValue()));
        }
    }

    private View personCard(final String name, String[] it) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        Ui.roundBackground(row, 16, Color.argb(28, 128, 128, 128));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        row.setLayoutParams(rlp);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, PersonActivity.class);
                i.putExtra("name", name);
                startActivity(i);
            }
        });

        View av = Avatar.create(this, name, 44);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(44), dp(44));
        alp.rightMargin = dp(14);
        row.addView(av, alp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView n = new TextView(this);
        n.setText(name);
        n.setTextSize(16);
        n.setTypeface(Typeface.DEFAULT_BOLD);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(n, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (People.isPaused(this, name)) {
            TextView pill = new TextView(this);
            pill.setText("Paused");
            pill.setTextSize(11);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            pill.setTextColor(Color.WHITE);
            pill.setPadding(dp(8), dp(2), dp(8), dp(2));
            Ui.roundBackground(pill, 10, Color.parseColor("#EF6C00"));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            plp.rightMargin = dp(8);
            top.addView(pill, plp);
        }
        TextView time = new TextView(this);
        time.setTextSize(12);
        time.setTextColor(Color.GRAY);
        try {
            long t = Long.parseLong(it[0]);
            Calendar c0 = Calendar.getInstance();
            c0.set(Calendar.HOUR_OF_DAY, 0);
            c0.set(Calendar.MINUTE, 0);
            c0.set(Calendar.SECOND, 0);
            boolean today = t >= c0.getTimeInMillis();
            time.setText(DateFormat.format(today ? "HH:mm" : "d MMM", new Date(t)).toString());
        } catch (Exception e) {
            time.setText("");
        }
        top.addView(time);
        texts.addView(top);

        TextView said = new TextView(this);
        said.setText("They said: " + it[2]);
        said.setTextColor(Color.GRAY);
        said.setSingleLine(true);
        said.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(said);

        TextView rep = new TextView(this);
        rep.setText("Replied: " + it[3]);
        rep.setSingleLine(true);
        rep.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(rep);

        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    @Override
    protected void onResume() {
        super.onResume();
        lastSig = null;
        h.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
    }
}
