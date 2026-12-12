package com.fayo.wabot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import java.util.List;
import android.graphics.Color;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class TestActivity extends Activity {
    private EditText testMsg;
    private TextView testOut;
    private final StringBuilder testHist = new StringBuilder();
    private String asPerson = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);

        TextView note = new TextView(this);
        note.setText("Type a message as if a friend sent it, and see how the bot would answer.");
        note.setTextColor(Color.GRAY);
        root.addView(note);

        testMsg = new EditText(this);
        testMsg.setText("Hey, are you free later today?");
        root.addView(testMsg);

        final Button who = new Button(this);
        who.setText("Test as: anyone (tap to choose a person)");
        who.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final List<String> people = Config.getContactList(TestActivity.this);
                final String[] items = new String[people.size() + 1];
                items[0] = "Anyone (no notes)";
                for (int i = 0; i < people.size(); i++) items[i + 1] = people.get(i);
                new AlertDialog.Builder(TestActivity.this)
                        .setTitle("Test as which person?")
                        .setItems(items, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                asPerson = which == 0 ? null : people.get(which - 1);
                                who.setText(asPerson == null ? "Test as: anyone (tap to choose a person)"
                                        : "Test as: " + asPerson + " (uses their notes)");
                            }
                        })
                        .show();
            }
        });
        root.addView(who);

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
                        AiReply.Result r = AiReply.reply(TestActivity.this, true, !follow, older, m, asPerson == null ? "" : People.getNote(TestActivity.this, asPerson));
                        double dt = (System.currentTimeMillis() - t0) / 1000.0;
                        testHist.append("Them: ").append(m.replace("\n", " ").replace("\"", "'")).append("\n");
                        testHist.append("You: ").append(r.text.replace("\n", " ")).append("\n");
                        final String res = (r.skip ? "(The bot stays quiet for this message.)" : r.text) + "\n\n(" + r.info + ", " + dt + " s total)";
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
        testOut.setPadding(0, Ui.dp(this, 12), 0, 0);
        root.addView(testOut);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
