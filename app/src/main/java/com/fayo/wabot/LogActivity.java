package com.fayo.wabot;

import android.app.Activity;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class LogActivity extends Activity {
    private TextView log;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);

        Button clear = new Button(this);
        clear.setText("Clear debug log");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                MsgLog.clear(LogActivity.this);
                show();
            }
        });
        root.addView(clear);

        log = new TextView(this);
        log.setTextSize(12);
        log.setPadding(0, Ui.dp(this, 12), 0, 0);
        root.addView(log);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private void show() {
        String l = MsgLog.get(this);
        String scan = ScanDump.get(this);
        log.setText((l.isEmpty() ? "Nothing logged yet." : l)
                + (scan.isEmpty() ? "" : "\n\n--- Last WhatsApp screen scan ---\n" + scan));
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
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
