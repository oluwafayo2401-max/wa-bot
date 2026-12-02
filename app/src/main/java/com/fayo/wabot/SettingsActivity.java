package com.fayo.wabot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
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
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private LinearLayout contactsRow;
    private LinearLayout delayRow;
    private LinearLayout keywordsRow;
    private LinearLayout firstRow;
    private LinearLayout modelRow;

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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 24));

        contactsRow = Ui.row(this, R.drawable.ic_person, "Contacts", "", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, ContactsActivity.class));
            }
        });
        root.addView(contactsRow);

        delayRow = Ui.row(this, R.drawable.ic_clock, "Reply delay", "", new View.OnClickListener() {
            public void onClick(View v) {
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
        });
        root.addView(delayRow);

        keywordsRow = Ui.row(this, R.drawable.ic_bolt, "Instant-reply words", "", new View.OnClickListener() {
            public void onClick(View v) {
                Ui.promptText(SettingsActivity.this, "Instant-reply words",
                        "If a message from someone on your list contains one of these, the bot replies right away. Separate words with commas.",
                        Config.getKeywords(SettingsActivity.this), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                        new Ui.TextCallback() {
                            public void onText(String value) {
                                Config.setKeywords(SettingsActivity.this, value);
                                refresh();
                            }
                        });
            }
        });
        root.addView(keywordsRow);

        LinearLayout aiRow = Ui.row(this, R.drawable.ic_sparkle, "AI-written replies",
                "Uses the model on your phone", null);
        Ui.addSwitch(this, aiRow, Config.getAi(this), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Config.setAi(SettingsActivity.this, checked);
            }
        });
        root.addView(aiRow);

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
        root.addView(firstRow);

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
        root.addView(modelRow);

        root.addView(Ui.row(this, R.drawable.ic_flask, "Test the AI", "Try a message and see the reply",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, TestActivity.class));
                    }
                }));

        root.addView(Ui.row(this, R.drawable.ic_battery, "Keep the bot running",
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

        root.addView(Ui.row(this, R.drawable.ic_log, "Debug log", "What the bot has been doing",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, LogActivity.class));
                    }
                }));

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private void refresh() {
        int n = Config.getContactList(this).size();
        Ui.setSub(contactsRow, n == 0 ? "Nobody picked yet" : n + (n == 1 ? " person picked" : " people picked"));
        int d = Config.getDelayMinutes(this);
        Ui.setSub(delayRow, "Wait " + d + (d == 1 ? " minute" : " minutes") + " if the chat is unread");
        Ui.setSub(keywordsRow, shorten(Config.getKeywords(this), 48));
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
