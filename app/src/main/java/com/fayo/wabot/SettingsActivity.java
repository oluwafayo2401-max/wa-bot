package com.fayo.wabot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private EditText contacts;
    private EditText delay;
    private EditText keywords;
    private EditText fixedReply;
    private TextView modelStatus;
    private Button dl;
    private EditText testMsg;
    private TextView testOut;
    private TextView debugLog;
    private final StringBuilder testHist = new StringBuilder();

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() {
            modelStatus.setText(ModelManager.statusText(SettingsActivity.this));
            dl.setVisibility(ModelManager.isReady(SettingsActivity.this) || ModelManager.isBusy(SettingsActivity.this)
                    ? View.GONE : View.VISIBLE);
            h.postDelayed(this, 1000);
        }
    };

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView header(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(24), 0, dp(4));
        return t;
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(Color.GRAY);
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(32));

        // ---- who gets replies ----
        root.addView(header("Contacts"));
        root.addView(note("Only these people get replies. Use their names as they appear in WhatsApp, separated by commas."));
        contacts = new EditText(this);
        contacts.setText(Config.getContacts(this));
        root.addView(contacts);

        root.addView(header("Timing"));
        root.addView(note("Minutes to wait before replying if you haven't opened the chat."));
        delay = new EditText(this);
        delay.setInputType(InputType.TYPE_CLASS_NUMBER);
        delay.setText(String.valueOf(Config.getDelayMinutes(this)));
        root.addView(delay);

        root.addView(header("Instant-reply words"));
        root.addView(note("If a message from a listed contact contains one of these, the bot replies right away instead of waiting."));
        keywords = new EditText(this);
        keywords.setText(Config.getKeywords(this));
        root.addView(keywords);

        // ---- how it replies ----
        root.addView(header("Replies"));
        CheckBox aiBox = new CheckBox(this);
        aiBox.setText("Use AI to write replies");
        aiBox.setChecked(Config.getAi(this));
        aiBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Config.setAi(SettingsActivity.this, checked);
            }
        });
        root.addView(aiBox);
        root.addView(note("First-message text, used when AI is off:"));
        fixedReply = new EditText(this);
        fixedReply.setText(Config.getReply(this));
        root.addView(fixedReply);

        // ---- AI model ----
        root.addView(header("AI model"));
        modelStatus = new TextView(this);
        modelStatus.setTextSize(16);
        root.addView(modelStatus);
        dl = new Button(this);
        dl.setText("Download AI model (Wi-Fi only, about 1 GB)");
        dl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ModelManager.start(SettingsActivity.this);
            }
        });
        root.addView(dl);

        // ---- test ----
        root.addView(header("Test the AI"));
        root.addView(note("Type a message as if a friend sent it."));
        testMsg = new EditText(this);
        testMsg.setText("Hey, are you free later today?");
        root.addView(testMsg);
        final CheckBox followBox = new CheckBox(this);
        followBox.setText("Treat as a follow-up (remembers this test chat)");
        root.addView(followBox);
        Button test = new Button(this);
        test.setText("Test AI reply");
        test.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String m = testMsg.getText().toString();
                final boolean follow = followBox.isChecked();
                if (!follow) testHist.setLength(0);
                final String older = follow ? Convo.render(testHist.toString()) : "";
                testOut.setText("Thinking... (the first run loads the model and can take a while)");
                new Thread(new Runnable() {
                    public void run() {
                        long t0 = System.currentTimeMillis();
                        AiReply.Result r = AiReply.reply(SettingsActivity.this, true, !follow, older, m);
                        double dt = (System.currentTimeMillis() - t0) / 1000.0;
                        testHist.append("Them: ").append(m.replace("\n", " ").replace("\"", "'")).append("\n");
                        testHist.append("You: ").append(r.text.replace("\n", " ")).append("\n");
                        final String res = r.text + "\n\n(" + r.info + ", " + dt + " s total)";
                        runOnUiThread(new Runnable() {
                            public void run() {
                                testOut.setText(res);
                            }
                        });
                    }
                }).start();
            }
        });
        root.addView(test);
        testOut = new TextView(this);
        testOut.setTextSize(16);
        testOut.setPadding(0, dp(12), 0, 0);
        root.addView(testOut);

        // ---- keep running ----
        root.addView(header("Keep the bot running"));
        root.addView(note("Phones sometimes stop background apps. Set WA Bot to \"No restrictions\" and turn on Autostart."));
        Button batt = new Button(this);
        batt.setText("Battery settings");
        batt.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(SettingsActivity.this, "Open Settings > Battery manually", Toast.LENGTH_LONG).show();
                }
            }
        });
        root.addView(batt);
        Button info = new Button(this);
        info.setText("App info (autostart, battery)");
        info.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        });
        root.addView(info);

        // ---- save + debug ----
        Button save = new Button(this);
        save.setText("Save settings");
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveAll();
                Toast.makeText(SettingsActivity.this, "Saved", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(24);
        root.addView(save, lp);

        root.addView(header("Debug log"));
        final Button toggle = new Button(this);
        toggle.setText("Show debug log");
        debugLog = new TextView(this);
        debugLog.setTextSize(12);
        debugLog.setVisibility(View.GONE);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (debugLog.getVisibility() == View.VISIBLE) {
                    debugLog.setVisibility(View.GONE);
                    toggle.setText("Show debug log");
                } else {
                    String l = MsgLog.get(SettingsActivity.this);
                    debugLog.setText(l.isEmpty() ? "Nothing logged yet." : l);
                    debugLog.setVisibility(View.VISIBLE);
                    toggle.setText("Hide debug log");
                }
            }
        });
        root.addView(toggle);
        Button clear = new Button(this);
        clear.setText("Clear debug log");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                MsgLog.clear(SettingsActivity.this);
                debugLog.setText("Nothing logged yet.");
            }
        });
        root.addView(clear);
        root.addView(debugLog);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private void saveAll() {
        Config.save(this, contacts.getText().toString(), keywords.getText().toString(),
                fixedReply.getText().toString(), delay.getText().toString());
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
        h.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
        saveAll(); // leaving the screen saves your changes
    }
}
