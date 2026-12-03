package com.fayo.wabot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

// A checklist that walks a new user through everything the bot needs.
public class SetupActivity extends Activity {
    private LinearLayout steps;
    private TextView progress;
    private String lastSig = "";

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() {
            build();
            h.postDelayed(this, 1500);
        }
    };

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Config.setSetupSeen(this);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(32));

        TextView title = new TextView(this);
        title.setText("Let's get you set up");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("A few quick steps so the bot can reply for you. You can come back to this any time from Settings.");
        sub.setTextColor(Color.GRAY);
        sub.setPadding(0, dp(6), 0, dp(8));
        root.addView(sub);

        progress = new TextView(this);
        progress.setTextSize(14);
        progress.setTypeface(Typeface.DEFAULT_BOLD);
        progress.setPadding(0, 0, 0, dp(8));
        root.addView(progress);

        steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.VERTICAL);
        root.addView(steps);

        Button finish = new Button(this);
        finish.setText("Done");
        finish.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(16);
        root.addView(finish, flp);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private boolean accessOn() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    private boolean notifGranted() {
        return Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean contactsGranted() {
        return checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    private void build() {
        boolean access = accessOn();
        boolean notif = notifGranted();
        boolean contacts = contactsGranted();
        int people = Config.getContactList(this).size();
        boolean modelReady = ModelManager.isReady(this);
        boolean modelBusy = ModelManager.isBusy(this);
        String modelText = ModelManager.statusText(this);
        boolean battery = Config.getBatteryDone(this);

        String sig = access + "|" + notif + "|" + contacts + "|" + people + "|" + modelText + "|" + battery;
        if (sig.equals(lastSig)) return;
        lastSig = sig;

        steps.removeAllViews();
        int done = 0;
        int total = 0;
        int n = 1;

        total++;
        if (access) done++;
        addStep(n++, "Allow notification access", access,
                access ? "On. The bot can see your WhatsApp messages."
                        : "Lets the bot see your WhatsApp messages and reply. Android shows a short warning for about 10 seconds. That's normal, and nothing leaves your phone. If the switch is greyed out, open App info, tap the three dots and choose Allow restricted settings.",
                "Open settings", new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    }
                }, null, null);

        if (Build.VERSION.SDK_INT >= 33) {
            total++;
            if (notif) done++;
            addStep(n++, "Allow notifications", notif,
                    notif ? "On. The bot can tell you what it replied."
                            : "So the bot can show you what it replied and to whom.",
                    "Allow", new View.OnClickListener() {
                        public void onClick(View v) {
                            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
                        }
                    }, null, null);
        }

        total++;
        if (contacts) done++;
        addStep(n++, "Allow contacts", contacts,
                contacts ? "On. You can pick people from your phone book."
                        : "Lets you pick people from your phone book instead of typing names. Your contacts stay on your phone.",
                "Allow", new View.OnClickListener() {
                    public void onClick(View v) {
                        requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 12);
                    }
                }, null, null);

        total++;
        if (people > 0) done++;
        addStep(n++, "Pick who gets replies", people > 0,
                people > 0 ? people + (people == 1 ? " person picked." : " people picked.")
                        : "Only the people you pick ever get an automatic reply.",
                people > 0 ? "Change" : "Pick people", new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(SetupActivity.this, ContactsActivity.class));
                    }
                }, null, null);

        total++;
        if (modelReady) done++;
        String modelDetail = modelReady ? "Ready. Replies are written by the AI on your phone."
                : modelBusy ? modelText
                : "Optional, about 1 GB, one time, on Wi-Fi only. Without it the bot uses ready-made replies.";
        addStep(n++, "Download the AI model", modelReady, modelDetail,
                (modelReady || modelBusy) ? null : "Download", new View.OnClickListener() {
                    public void onClick(View v) {
                        new AlertDialog.Builder(SetupActivity.this)
                                .setTitle("Download the AI model?")
                                .setMessage("About 1 GB, one time only. It only downloads on Wi-Fi.")
                                .setPositiveButton("Download", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        ModelManager.start(SetupActivity.this);
                                        lastSig = "";
                                    }
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                }, null, null);

        total++;
        if (battery) done++;
        addStep(n, "Keep the bot running", battery,
                "Phones sometimes stop background apps. Set WA Bot to No restrictions for battery, and turn on Autostart if you have it.",
                "Battery settings", new View.OnClickListener() {
                    public void onClick(View v) {
                        Config.setBatteryDone(SetupActivity.this);
                        try {
                            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (Exception e) {
                            // the phone has no such screen
                        }
                    }
                }, "App info", new View.OnClickListener() {
                    public void onClick(View v) {
                        Config.setBatteryDone(SetupActivity.this);
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        i.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    }
                });

        progress.setText(done + " of " + total + " steps done");
    }

    private void addStep(int number, String title, boolean done, String detail,
                         String btn, View.OnClickListener action, String btn2, View.OnClickListener action2) {
        LinearLayout card = Ui.card(this);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) card.getLayoutParams();
        clp.leftMargin = 0;
        clp.rightMargin = 0;
        clp.bottomMargin = dp(10);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);

        TextView badge = new TextView(this);
        badge.setText(done ? "\u2713" : String.valueOf(number));
        badge.setTextColor(Color.WHITE);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        Ui.roundBackground(badge, 16, done ? Color.parseColor("#2E7D32") : Color.argb(110, 128, 128, 128));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(32), dp(32));
        blp.rightMargin = dp(14);
        head.addView(badge, blp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(t);
        TextView d = new TextView(this);
        d.setText(detail);
        d.setTextSize(14);
        d.setTextColor(Color.GRAY);
        d.setPadding(0, dp(4), 0, 0);
        texts.addView(d);
        head.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(head);

        if (btn != null || btn2 != null) {
            LinearLayout buttons = new LinearLayout(this);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            buttons.setPadding(dp(46), dp(8), 0, 0);
            if (btn != null) {
                Button b = new Button(this);
                b.setText(btn);
                b.setOnClickListener(action);
                buttons.addView(b);
            }
            if (btn2 != null) {
                Button b2 = new Button(this);
                b2.setText(btn2);
                b2.setOnClickListener(action2);
                buttons.addView(b2);
            }
            card.addView(buttons);
        }
        steps.addView(card);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        lastSig = "";
        build();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lastSig = "";
        h.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
    }
}
