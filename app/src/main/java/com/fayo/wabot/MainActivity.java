package com.fayo.wabot;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView status;
    private TextView log;
    private EditText contacts;
    private EditText keywords;
    private EditText reply;
    private EditText delay;
    private TextView modelStatus;
    private TextView testOut;
    private EditText testMsg;
    private final StringBuilder testHist = new StringBuilder();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() {
            modelStatus.setText(ModelManager.statusText(MainActivity.this));
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }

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

        root.addView(label("Allowlisted contacts: only these get replies (comma separated)"));
        contacts = new EditText(this);
        contacts.setText(Config.getContacts(this));
        root.addView(contacts);

        root.addView(label("Away delay (minutes)"));
        delay = new EditText(this);
        delay.setInputType(InputType.TYPE_CLASS_NUMBER);
        delay.setText(String.valueOf(Config.getDelayMinutes(this)));
        root.addView(delay);

        root.addView(label("Keywords: instant reply instead of waiting (comma separated)"));
        keywords = new EditText(this);
        keywords.setText(Config.getKeywords(this));
        root.addView(keywords);

        root.addView(label("Fixed reply text (used if AI is off or fails)"));
        reply = new EditText(this);
        reply.setText(Config.getReply(this));
        root.addView(reply);

        Button save = new Button(this);
        save.setText("Save settings");
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Config.save(MainActivity.this, contacts.getText().toString(),
                        keywords.getText().toString(), reply.getText().toString(),
                        delay.getText().toString());
                Toast.makeText(MainActivity.this, "Saved", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(save);

        Button clear = new Button(this);
        clear.setText("Clear log");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                MsgLog.clear(MainActivity.this);
                refresh();
            }
        });
        root.addView(clear);

        root.addView(label("AI model (one-time download, Wi-Fi only, about 1 GB)"));
        modelStatus = new TextView(this);
        modelStatus.setTextSize(16);
        root.addView(modelStatus);

        Button dl = new Button(this);
        dl.setText("Download AI model");
        dl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ModelManager.start(MainActivity.this);
                modelStatus.setText(ModelManager.statusText(MainActivity.this));
            }
        });
        root.addView(dl);

        CheckBox aiBox = new CheckBox(this);
        aiBox.setText("Use AI to write replies");
        aiBox.setChecked(Config.getAi(this));
        aiBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Config.setAi(MainActivity.this, checked);
            }
        });
        root.addView(aiBox);

        root.addView(label("Test the AI (type a message as if a friend sent it)"));
        testMsg = new EditText(this);
        testMsg.setText("Hey, are you free later today?");
        root.addView(testMsg);

        final CheckBox followBox = new CheckBox(this);
        followBox.setText("Test as a follow-up (remembers this test conversation)");
        root.addView(followBox);

        Button test = new Button(this);
        test.setText("Test AI reply");
        test.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String m = testMsg.getText().toString();
                final boolean follow = followBox.isChecked();
                if (!follow) testHist.setLength(0);
                final String older = follow ? Convo.render(testHist.toString()) : "";
                testOut.setText("Thinking... (the first run loads the model and can take 20+ seconds)");
                new Thread(new Runnable() {
                    public void run() {
                        long t0 = System.currentTimeMillis();
                        String r = AiReply.generate(MainActivity.this, !follow, older, m);
                        if (r != null) {
                            testHist.append("Them: ").append(m.replace("\n", " ").replace("\"", "'")).append("\n");
                            testHist.append("You: ").append(r.replace("\n", " ")).append("\n");
                        }
                        double dt = (System.currentTimeMillis() - t0) / 1000.0;
                        final String res = (r != null ? r : "FAILED: " + AiReply.lastError()) + "\n(" + dt + " s)";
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
        testOut.setPadding(0, 16, 0, 0);
        root.addView(testOut);

        log = new TextView(this);
        log.setTextSize(14);
        log.setPadding(0, 24, 0, 0);
        root.addView(log);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setPadding(0, 24, 0, 0);
        return t;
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

    private void refresh() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean on = enabled != null && enabled.contains(getPackageName());
        status.setText(on ? "Notification access: ON" : "Notification access: OFF");
        if (on) {
            NotificationListenerService.requestRebind(new ComponentName(this, NotificationService.class));
        }
        String l = MsgLog.get(this);
        log.setText(l.isEmpty() ? "No WhatsApp DMs seen yet." : l);
    }
}
