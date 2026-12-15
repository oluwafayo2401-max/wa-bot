package com.fayo.wabot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.MenuItem;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

public class SettingsActivity extends Activity {
    private LinearLayout contactsRow;
    private LinearLayout faces;
    private LinearLayout delayRow;
    private LinearLayout keywordsRow;
    private LinearLayout firstRow;
    private LinearLayout modelRow;
    private LinearLayout coverRow;
    private LinearLayout themeRow;
    private LinearLayout overlayRow;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() {
            Ui.setSub(modelRow, ModelManager.statusText(SettingsActivity.this));
            h.postDelayed(this, 1000);
        }
    };

    private String shorten(String s, int n) {
        s = s.replace("\n", " ").trim();
        return s.length() <= n ? s : s.substring(0, n - 1) + "\u2026";
    }

    private void add(LinearLayout card, View row) {
        if (card.getChildCount() > 0) card.addView(Ui.divider(this));
        card.addView(row);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 32));

        // ---- who ----
        root.addView(Ui.section(this, "Who gets replies"));
        LinearLayout who = Ui.card(this);
        contactsRow = Ui.row(this, R.drawable.ic_person, "Contacts", "", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, ContactsActivity.class));
            }
        });
        faces = new LinearLayout(this);
        faces.setOrientation(LinearLayout.HORIZONTAL);
        faces.setPadding(0, Ui.dp(this, 8), 0, 0);
        ((LinearLayout) contactsRow.getChildAt(1)).addView(faces);
        add(who, contactsRow);
        root.addView(who);

        // ---- when ----
        root.addView(Ui.section(this, "When it replies"));
        LinearLayout when = Ui.card(this);
        delayRow = Ui.row(this, R.drawable.ic_clock, "Reply delay", "", new View.OnClickListener() {
            public void onClick(View v) {
                chooseDelay();
            }
        });
        add(when, delayRow);
        keywordsRow = Ui.row(this, R.drawable.ic_bolt, "Instant-reply words", "", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, KeywordsActivity.class));
            }
        });
        add(when, keywordsRow);
        root.addView(when);

        // ---- what it says ----
        root.addView(Ui.section(this, "What it says"));
        LinearLayout says = Ui.card(this);
        LinearLayout aiRow = Ui.row(this, R.drawable.ic_sparkle, "AI-written replies",
                "Uses the model on your phone", null);
        Ui.addSwitch(this, aiRow, Config.getAi(this), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Config.setAi(SettingsActivity.this, checked);
            }
        });
        add(says, aiRow);
        firstRow = Ui.row(this, R.drawable.ic_chat, "First-message text", "", new View.OnClickListener() {
            public void onClick(View v) {
                Ui.promptText(SettingsActivity.this, "First-message text",
                        "Sent to a new person when AI is turned off.",
                        Config.getReply(SettingsActivity.this), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                        new Ui.TextCallback() {
                            public void onText(String value) {
                                Config.setReply(SettingsActivity.this, value);
                                refresh();
                            }
                        });
            }
        });
        add(says, firstRow);
        root.addView(says);

        // ---- the AI ----
        root.addView(Ui.section(this, "The AI"));
        LinearLayout ai = Ui.card(this);
        modelRow = Ui.row(this, R.drawable.ic_download, "AI model", "", new View.OnClickListener() {
            public void onClick(View v) {
                if (ModelManager.isReady(SettingsActivity.this)) {
                    Toast.makeText(SettingsActivity.this, "The AI model is ready", Toast.LENGTH_SHORT).show();
                } else if (ModelManager.isBusy(SettingsActivity.this)) {
                    Toast.makeText(SettingsActivity.this, "Download in progress", Toast.LENGTH_SHORT).show();
                } else {
                    new AlertDialog.Builder(SettingsActivity.this)
                            .setTitle("Download the AI model?")
                            .setMessage("About 1 GB, one time only. It only downloads on Wi-Fi.")
                            .setPositiveButton("Download", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    ModelManager.start(SettingsActivity.this);
                                }
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                }
            }
        });
        add(ai, modelRow);
        add(ai, Ui.row(this, R.drawable.ic_flask, "Test the AI", "Try a message and see the reply",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, TestActivity.class));
                    }
                }));
        root.addView(ai);

        // ---- chat cover ----
        root.addView(Ui.section(this, "Chat cover"));
        LinearLayout cov = Ui.card(this);
        coverRow = Ui.row(this, R.drawable.ic_eye_off, "Chat cover service", "", new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Turn on the chat cover")
                        .setMessage("Android will open its Accessibility settings. Find WA Bot chat cover and switch it on. Android shows a strong warning: it is how the app notices which WhatsApp chat is open. Nothing is stored or sent. If the switch is greyed out, open App info, tap the three dots and choose Allow restricted settings.")
                        .setPositiveButton("Open settings", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
        add(cov, coverRow);
        overlayRow = Ui.row(this, R.drawable.ic_eye_off, "Display over other apps", "", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        });
        add(cov, overlayRow);
        themeRow = Ui.row(this, R.drawable.ic_sparkle, "Cover look", "", new View.OnClickListener() {
            public void onClick(View v) {
                final String[] labels = {"Match my phone (light or dark)", "Always dark", "Always light"};
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Cover look")
                        .setItems(labels, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                Config.setCoverTheme(SettingsActivity.this, which);
                                refresh();
                            }
                        })
                        .show();
            }
        });
        add(cov, themeRow);
        add(cov, Ui.row(this, R.drawable.ic_log, "Scan the WhatsApp screen",
                "For fixing the cover if it misses. Saves what the app sees", new View.OnClickListener() {
                    public void onClick(View v) {
                        ChatCoverService.scanNext = true;
                        Toast.makeText(SettingsActivity.this,
                                "Now open a chat in WhatsApp, then read it in Settings > Debug log", Toast.LENGTH_LONG).show();
                    }
                }));
        root.addView(cov);

        // ---- reliability ----
        root.addView(Ui.section(this, "Reliability"));
        LinearLayout rel = Ui.card(this);
        add(rel, Ui.row(this, R.drawable.ic_sparkle, "Setup guide",
                "Check that everything is set up", new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, SetupActivity.class));
                    }
                }));
        add(rel, Ui.row(this, R.drawable.ic_bolt, "Reconnect the bot",
                "Use this if the home screen says it is not connected", new View.OnClickListener() {
                    public void onClick(View v) {
                        Reconnect.now(SettingsActivity.this);
                        Toast.makeText(SettingsActivity.this, "Reconnecting...", Toast.LENGTH_SHORT).show();
                    }
                }));
        add(rel, Ui.row(this, R.drawable.ic_battery, "Keep the bot running",
                "Battery and autostart settings", new View.OnClickListener() {
                    public void onClick(View v) {
                        new AlertDialog.Builder(SettingsActivity.this)
                                .setTitle("Keep the bot running")
                                .setMessage("Set WA Bot to \"No restrictions\" for battery, and turn on Autostart if your phone has it.")
                                .setPositiveButton("Battery settings", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        try {
                                            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                                        } catch (Exception e) {
                                            Toast.makeText(SettingsActivity.this, "Open Settings > Battery", Toast.LENGTH_LONG).show();
                                        }
                                    }
                                })
                                .setNeutralButton("App info", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                                        i.setData(Uri.parse("package:" + getPackageName()));
                                        startActivity(i);
                                    }
                                })
                                .setNegativeButton("Close", null)
                                .show();
                    }
                }));
        root.addView(rel);

        // ---- advanced ----
        root.addView(Ui.section(this, "Advanced"));
        LinearLayout adv = Ui.card(this);
        add(adv, Ui.row(this, R.drawable.ic_log, "Debug log", "What the bot has been doing",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, LogActivity.class));
                    }
                }));
        root.addView(adv);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private void chooseDelay() {
        final int[] opts = {1, 3, 5, 7, 10, 15, 30};
        String[] labels = {"1 minute", "3 minutes", "5 minutes", "7 minutes", "10 minutes", "15 minutes", "30 minutes", "Custom..."};
        new AlertDialog.Builder(this)
                .setTitle("Reply delay")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which < opts.length) {
                            Config.setDelayMinutes(SettingsActivity.this, String.valueOf(opts[which]));
                            refresh();
                        } else {
                            Ui.promptText(SettingsActivity.this, "Reply delay",
                                    "Minutes to wait before replying if you haven't opened the chat.",
                                    String.valueOf(Config.getDelayMinutes(SettingsActivity.this)), InputType.TYPE_CLASS_NUMBER,
                                    new Ui.TextCallback() {
                                        public void onText(String value) {
                                            Config.setDelayMinutes(SettingsActivity.this, value);
                                            refresh();
                                        }
                                    });
                        }
                    }
                })
                .show();
    }

    private void refresh() {
        List<String> people = Config.getContactList(this);
        int n = people.size();
        Ui.setSub(contactsRow, n == 0 ? "Nobody picked yet" : n + (n == 1 ? " person" : " people")
                + " \u00B7 long-press one for their own rules");
        faces.removeAllViews();
        int shown = Math.min(n, 6);
        for (int i = 0; i < shown; i++) {
            View av = Avatar.create(this, people.get(i), 32);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32));
            if (i > 0) lp.leftMargin = Ui.dp(this, -8);
            faces.addView(av, lp);
        }
        if (n > shown) {
            TextView more = new TextView(this);
            more.setText("  +" + (n - shown));
            more.setTextColor(Color.GRAY);
            faces.addView(more);
        }
        faces.setVisibility(n == 0 ? View.GONE : View.VISIBLE);

        Ui.setSub(coverRow, ChatCoverService.isEnabled(this) ? "On" : "Off. Tap to turn it on");
        Ui.setSub(overlayRow, Settings.canDrawOverlays(this)
                ? "On. The cover stays under the notification shade"
                : "Off. Turn it on so the cover never shows over the notification shade");
        int look = Config.getCoverTheme(this);
        Ui.setSub(themeRow, look == 1 ? "Always dark" : look == 2 ? "Always light" : "Match my phone");

        int d = Config.getDelayMinutes(this);
        Ui.setSub(delayRow, "Wait " + d + (d == 1 ? " minute" : " minutes") + " if the chat is unread");
        int words = 0;
        for (String w : Config.getKeywords(this).split(",")) {
            if (!w.trim().isEmpty()) words++;
        }
        Ui.setSub(keywordsRow, words + (words == 1 ? " word" : " words") + " \u00B7 "
                + shorten(Config.getKeywords(this), 36));
        Ui.setSub(firstRow, shorten(Config.getReply(this), 48));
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
        refresh();
        h.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
    }
}
