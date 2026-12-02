package com.fayo.wabot;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

// The instant-reply words as small chips you can add and remove.
public class KeywordsActivity extends Activity {
    private final List<String> words = new ArrayList<>();
    private FlowLayout flow;
    private EditText addBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);

        for (String w : Config.getKeywords(this).split(",")) {
            w = w.trim();
            if (!w.isEmpty() && !contains(w)) words.add(w);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);

        TextView note = new TextView(this);
        note.setText("When someone on your list sends a message with one of these words, the bot replies right away instead of waiting. Tap a word to remove it.");
        note.setTextColor(Color.GRAY);
        root.addView(note);

        flow = new FlowLayout(this);
        flow.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8));
        root.addView(flow);

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addBox = new EditText(this);
        addBox.setHint("Add a word or phrase");
        addBox.setSingleLine(true);
        addRow.addView(addBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button add = new Button(this);
        add.setText("Add");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String w = addBox.getText().toString().replace(",", " ").trim();
                if (w.isEmpty() || contains(w)) return;
                words.add(w);
                addBox.setText("");
                save();
                rebuild();
            }
        });
        addRow.addView(add);
        root.addView(addRow);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        rebuild();
    }

    private boolean contains(String w) {
        for (String x : words) {
            if (x.equalsIgnoreCase(w)) return true;
        }
        return false;
    }

    private void save() {
        Config.setKeywords(this, TextUtils.join(", ", words));
    }

    private void rebuild() {
        flow.removeAllViews();
        if (words.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("No words yet. Everyone on your list then gets the delayed reply.");
            t.setTextColor(Color.GRAY);
            flow.addView(t);
            return;
        }
        for (final String w : words) {
            TextView chip = new TextView(this);
            chip.setText(w + "  \u2715");
            chip.setTextSize(15);
            chip.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            Ui.roundBackground(chip, 20, Color.argb(48, 128, 128, 128));
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    words.remove(w);
                    save();
                    rebuild();
                }
            });
            flow.addView(chip);
        }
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
