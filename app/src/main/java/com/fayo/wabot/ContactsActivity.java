package com.fayo.wabot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// Pick who the bot replies to from your phone's contacts. Ticking saves straight away.
// Long-press a ticked person for their own rules.
public class ContactsActivity extends Activity {
    private final List<String> all = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private final List<String> shown = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private ListView lv;
    private EditText search;
    private EditText addBox;
    private TextView msg;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        selected.addAll(Config.getContactList(this));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, Ui.dp(this, 8), pad, 0);

        TextView hint = new TextView(this);
        hint.setText("Tick the people the bot should know about. Long-press a ticked person for their rules: replies, notes, and hiding their notifications.");
        hint.setTextColor(Color.GRAY);
        root.addView(hint);

        search = new EditText(this);
        search.setHint("Search contacts");
        search.setSingleLine(true);
        root.addView(search);

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addBox = new EditText(this);
        addBox.setHint("Add name or number");
        addBox.setSingleLine(true);
        addRow.addView(addBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button add = new Button(this);
        add.setText("Add");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                addByHand();
            }
        });
        addRow.addView(add);
        root.addView(addRow);

        msg = new TextView(this);
        msg.setTextColor(Color.GRAY);
        msg.setVisibility(View.GONE);
        root.addView(msg);

        adapter = new ArrayAdapter<String>(this, 0, shown) {
            @Override
            public View getView(int pos, View convert, ViewGroup parent) {
                String name = getItem(pos);
                LinearLayout row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Ui.dp(getContext(), 8), 0, Ui.dp(getContext(), 8));

                View av = Avatar.create(getContext(), name, 40);
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(getContext(), 40), Ui.dp(getContext(), 40));
                alp.rightMargin = Ui.dp(getContext(), 14);
                row.addView(av, alp);

                LinearLayout texts = new LinearLayout(getContext());
                texts.setOrientation(LinearLayout.VERTICAL);
                TextView t = new TextView(getContext());
                t.setText(name);
                t.setTextSize(16);
                texts.addView(t);
                if (selected.contains(name)) {
                    String tag = null;
                    if (People.getHide(getContext(), name)) tag = "Notifications hidden";
                    else if (People.isPaused(getContext(), name)) tag = "Paused";
                    else if (People.getMode(getContext(), name) == People.INSTANT) tag = "Always instant";
                    else if (People.getMode(getContext(), name) == People.NEVER) tag = "Never auto-reply";
                    if (tag != null) {
                        TextView sub = new TextView(getContext());
                        sub.setText(tag);
                        sub.setTextSize(12);
                        sub.setTextColor(Color.parseColor("#EF6C00"));
                        texts.addView(sub);
                    }
                }
                row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                CheckBox cb = new CheckBox(getContext());
                cb.setChecked(selected.contains(name));
                cb.setClickable(false);
                cb.setFocusable(false);
                row.addView(cb);
                return row;
            }
        };
        lv = new ListView(this);
        lv.setAdapter(adapter);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                String name = shown.get(pos);
                if (selected.contains(name)) selected.remove(name);
                else selected.add(name);
                save();
                adapter.notifyDataSetChanged();
            }
        });
        lv.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                String name = shown.get(pos);
                if (!selected.contains(name)) {
                    Toast.makeText(ContactsActivity.this, "Tick " + name + " first", Toast.LENGTH_SHORT).show();
                    return true;
                }
                Intent i = new Intent(ContactsActivity.this, PersonActivity.class);
                i.putExtra("name", name);
                startActivity(i);
                return true;
            }
        });
        root.addView(lv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(Editable s) {
                applyFilter();
            }
        });

        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            loadContacts();
        } else {
            showSelectedOnly();
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 7);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        adapter.notifyDataSetChanged(); // rules may have changed on the person screen
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == 7 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            loadContacts();
        } else {
            msg.setText("Contacts access is off, so only names you add by hand are shown. You can allow it in the phone's app settings.");
            msg.setVisibility(View.VISIBLE);
        }
    }

    private void save() {
        Config.setContactList(this, new ArrayList<>(selected));
    }

    private void sortNames(List<String> l) {
        Collections.sort(l, new Comparator<String>() {
            public int compare(String a, String b) {
                return a.compareToIgnoreCase(b);
            }
        });
    }

    private void showSelectedOnly() {
        all.clear();
        List<String> sel = new ArrayList<>(selected);
        sortNames(sel);
        all.addAll(sel);
        applyFilter();
    }

    private void loadContacts() {
        new Thread(new Runnable() {
            public void run() {
                final Set<String> names = new LinkedHashSet<>();
                Cursor c = null;
                try {
                    c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                            new String[]{ContactsContract.Contacts.DISPLAY_NAME_PRIMARY},
                            ContactsContract.Contacts.HAS_PHONE_NUMBER + "=1", null,
                            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC");
                    if (c != null) {
                        while (c.moveToNext()) {
                            String n = c.getString(0);
                            if (n != null && !n.trim().isEmpty()) names.add(n.trim());
                        }
                    }
                } catch (Exception e) {
                    // use whatever was read
                } finally {
                    if (c != null) c.close();
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        all.clear();
                        List<String> sel = new ArrayList<>(selected);
                        sortNames(sel);
                        all.addAll(sel);
                        for (String n : names) {
                            if (!selected.contains(n)) all.add(n);
                        }
                        msg.setVisibility(View.GONE);
                        applyFilter();
                    }
                });
            }
        }).start();
    }

    private void applyFilter() {
        String q = search.getText().toString().trim().toLowerCase();
        shown.clear();
        for (String n : all) {
            if (q.isEmpty() || n.toLowerCase().contains(q)) shown.add(n);
        }
        adapter.notifyDataSetChanged();
    }

    private void addByHand() {
        String name = addBox.getText().toString().trim();
        if (name.isEmpty()) return;
        selected.add(name);
        if (!all.contains(name)) all.add(0, name);
        save();
        addBox.setText("");
        search.setText("");
        applyFilter();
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
