package com.fayo.wabot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

// One person: take over, their own rules, notes for the AI, and the chat the bot remembers.
public class PersonActivity extends Activity {
    private String name;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        name = getIntent().getStringExtra("name");
        if (name == null) name = "";

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 32));
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    private void build() {
        content.removeAllViews();

        // header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        head.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 12));
        head.addView(Avatar.create(this, name, 80), new LinearLayout.LayoutParams(Ui.dp(this, 80), Ui.dp(this, 80)));
        TextView n = new TextView(this);
        n.setText(name);
        n.setTextSize(22);
        n.setTypeface(Typeface.DEFAULT_BOLD);
        n.setPadding(0, Ui.dp(this, 10), 0, 0);
        head.addView(n);
        content.addView(head);

        // take over
        long until = People.pausedUntil(this, name);
        TextView state = new TextView(this);
        state.setGravity(Gravity.CENTER);
        state.setTextColor(Color.GRAY);
        Button take = new Button(this);
        if (until > 0) {
            state.setText("Bot paused for " + name + " (" + People.remainingText(until) + ")");
            take.setText("Resume bot for " + name);
            take.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    People.resume(PersonActivity.this, name);
                    build();
                }
            });
        } else {
            state.setText("The bot replies to " + name + " when you're away.");
            take.setText("Take over");
            take.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    chooseTakeOver();
                }
            });
        }
        content.addView(state);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Ui.dp(this, 16);
        tlp.rightMargin = Ui.dp(this, 16);
        content.addView(take, tlp);

        // their rules
        content.addView(Ui.section(this, "Rules for " + name));
        LinearLayout card = Ui.card(this);

        LinearLayout hideRow = Ui.row(this, R.drawable.ic_eye_off, "Hide notifications",
                "Their messages never show in your notifications, and the bot won't auto-reply to them", null);
        Ui.addSwitch(this, hideRow, People.getHide(this, name), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                People.setHide(PersonActivity.this, name, checked);
            }
        });
        card.addView(hideRow);
        card.addView(Ui.divider(this));

        LinearLayout coverRow = Ui.row(this, R.drawable.ic_eye_off, "Cover this chat",
                "Inside WhatsApp, their chat shows as a blank new chat. Turn this off here to see it again", null);
        Ui.addSwitch(this, coverRow, People.getCover(this, name), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                People.setCover(PersonActivity.this, name, checked);
                if (!checked) People.clearCoverMsgs(PersonActivity.this, name);
                if (checked && !ChatCoverService.isEnabled(PersonActivity.this)) {
                    Toast.makeText(PersonActivity.this,
                            "Now turn on the chat cover in Settings > Chat cover", Toast.LENGTH_LONG).show();
                }
            }
        });
        card.addView(coverRow);
        card.addView(Ui.divider(this));

        card.addView(Ui.row(this, R.drawable.ic_bolt, "How the bot replies",
                People.modeLabel(People.getMode(this, name)), new View.OnClickListener() {
                    public void onClick(View v) {
                        chooseMode();
                    }
                }));
        card.addView(Ui.divider(this));

        String note = People.getNote(this, name);
        card.addView(Ui.row(this, R.drawable.ic_sparkle, "Notes for the AI",
                note.isEmpty() ? "Tap to add, e.g. close friend, relaxed tone" : note, new View.OnClickListener() {
                    public void onClick(View v) {
                        Ui.promptText(PersonActivity.this, "Notes for the AI",
                                "Only used to adjust the tone. The bot never repeats it.",
                                People.getNote(PersonActivity.this, name),
                                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                                new Ui.TextCallback() {
                                    public void onText(String value) {
                                        People.setNote(PersonActivity.this, name, value);
                                        build();
                                    }
                                });
                    }
                }));
        card.addView(Ui.divider(this));

        card.addView(Ui.row(this, R.drawable.ic_log, "Forget this chat",
                "The next message gets a fresh introduction", new View.OnClickListener() {
                    public void onClick(View v) {
                        new AlertDialog.Builder(PersonActivity.this)
                                .setTitle("Forget this chat?")
                                .setMessage("The bot forgets what " + name + " said so far.")
                                .setPositiveButton("Forget", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        Convo.forget(PersonActivity.this, name);
                                        build();
                                    }
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                }));
        content.addView(card);

        // the chat the bot remembers
        content.addView(Ui.section(this, "What the bot remembers"));
        LinearLayout chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        List<String> lines = Convo.lines(this, name);
        if (lines.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("Nothing yet.");
            t.setTextColor(Color.GRAY);
            chat.addView(t);
        }
        for (String l : lines) {
            boolean them = l.startsWith("Them: ");
            String text = l.substring(them ? 6 : (l.startsWith("You: ") ? 5 : 0));
            TextView b = new TextView(this);
            b.setText(text);
            b.setTextSize(15);
            b.setMaxWidth(Ui.dp(this, 280));
            b.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(this, 16));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 6);
            if (them) {
                g.setColor(Color.argb(48, 128, 128, 128));
                lp.gravity = Gravity.START;
            } else {
                g.setColor(Color.parseColor("#00695C"));
                b.setTextColor(Color.WHITE);
                lp.gravity = Gravity.END;
            }
            b.setBackground(g);
            chat.addView(b, lp);
        }
        content.addView(chat);
    }

    private void chooseTakeOver() {
        final String[] labels = {"1 hour", "3 hours", "Until I resume"};
        final long[] ms = {3600000L, 10800000L, -1L};
        new AlertDialog.Builder(this)
                .setTitle("Pause the bot for " + name)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        People.pauseFor(PersonActivity.this, name, ms[which]);
                        build();
                    }
                })
                .show();
    }

    private void chooseMode() {
        final int[] modes = {People.NORMAL, People.INSTANT, People.NEVER};
        String[] labels = {People.modeLabel(People.NORMAL), People.modeLabel(People.INSTANT), People.modeLabel(People.NEVER)};
        new AlertDialog.Builder(this)
                .setTitle("How the bot replies to " + name)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        People.setMode(PersonActivity.this, name, modes[which]);
                        build();
                    }
                })
                .show();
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
