package com.fayo.wabot;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// Draws a blank "brand new chat" over the message area of the WhatsApp chats you chose, and shows
// on it only the messages that are sent or received while it is up.
// It can only be switched off from that person's page in WA Bot.
//
// Reading the screen happens on a background thread so the phone and WhatsApp are never held up;
// only drawing happens on the main thread.
public class ChatCoverService extends AccessibilityService {
    public static volatile boolean connected = false;
    public static volatile int scansLeft = 0;

    private static final StringBuilder recentEvents = new StringBuilder();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler bg;
    private WindowManager wm;

    // ---- main thread only ----
    private FrameLayout cover;
    private LinearLayout msgBox;
    private ScrollView scroller;
    private WindowManager.LayoutParams lp;
    private String shownSig = "";
    private volatile boolean coverUp = false;

    // ---- background thread only ----
    private CoverLogic.Tracker tracker;
    private String sessionWho = null;
    private Rect lastArea = null;
    private String listId = null;
    private long lastFull = 0;
    private long lastRead = 0;
    private long lastEvalAt = 0;
    private long lastListScan = 0;
    private long lastScan = 0;
    private String lastScanPkg = "";
    private String lastLogged = "";
    private final Set<String> imePkgs = new HashSet<>();

    // ---- shared ----
    private volatile long preemptiveUntil = 0;
    private volatile String lastWaClass = "";
    private volatile String knownChatClass = "";
    private volatile boolean anyCoverCache = false;
    private volatile long anyCoverAt = 0;

    private final Runnable tick = new Runnable() {
        public void run() {
            evaluate(true);
            bg.postDelayed(this, 1000);
        }
    };

    private final Runnable evalFull = new Runnable() {
        public void run() {
            evaluate(true);
        }
    };

    private final Runnable evalLight = new Runnable() {
        public void run() {
            evaluate(false);
        }
    };

    private final Runnable hideRunnable = new Runnable() {
        public void run() {
            hideCover();
        }
    };

    public static boolean isEnabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s == null) return false;
        ComponentName cn = new ComponentName(c, ChatCoverService.class);
        return s.contains(cn.flattenToString()) || s.contains(cn.flattenToShortString());
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        thread = new HandlerThread("wabot-cover");
        thread.start();
        bg = new Handler(thread.getLooper());
        knownChatClass = getSharedPreferences("wabot_cover", MODE_PRIVATE).getString("chat_class", "");
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            for (InputMethodInfo i : imm.getEnabledInputMethodList()) imePkgs.add(i.getPackageName());
        } catch (Exception e) {
            // keyboards will simply be treated like other apps
        }
        bg.post(tick);
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        connected = false;
        if (bg != null) bg.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();
        ui.post(hideRunnable);
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {
    }

    private boolean isWhatsApp(String pkg) {
        return pkg.equals("com.whatsapp") || pkg.equals("com.whatsapp.w4b");
    }

    private boolean anyCover() {
        long now = SystemClock.uptimeMillis();
        if (now - anyCoverAt > 1500) {
            anyCoverAt = now;
            boolean any = false;
            for (String n : Config.getContactList(this)) {
                if (People.getCover(this, n)) {
                    any = true;
                    break;
                }
            }
            anyCoverCache = any;
        }
        return anyCoverCache;
    }

    private void log(String s) {
        if (!s.equals(lastLogged)) {
            lastLogged = s;
            MsgLog.add(this, s);
        }
    }

    private void noteEvent(String s) {
        synchronized (recentEvents) {
            recentEvents.append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date())).append("  ").append(s).append("\n");
            if (recentEvents.length() > 2500) recentEvents.delete(0, recentEvents.length() - 2000);
        }
    }

    // ---------- events (main thread: keep it quick) ----------

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (bg == null) return;
        int type = event.getEventType();
        String pkg = event.getPackageName() == null ? "" : event.getPackageName().toString();
        String cls = event.getClassName() == null ? "" : event.getClassName().toString();
        boolean wa = isWhatsApp(pkg);
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            noteEvent(pkg + " / " + cls);
            if (wa) lastWaClass = cls;
        }
        if (!anyCover()) {
            if (coverUp) ui.post(hideRunnable);
            return;
        }
        boolean ime = imePkgs.contains(pkg);

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (!wa && !ime && !pkg.equals("com.android.systemui") && !pkg.equals(getPackageName())) {
                hideCover(); // another app, the home screen or recent apps: gone at once
                bg.post(new Runnable() {
                    public void run() {
                        resetSession();
                    }
                });
                return;
            }
            if (wa && cls.contains("HomeActivity")) {
                preemptiveUntil = 0;
                hideCover(); // back on the chat list: gone at once
                bg.post(new Runnable() {
                    public void run() {
                        resetSession();
                    }
                });
                return;
            }
            if (wa && !coverUp && (cls.contains("Conversation") || cls.equals(knownChatClass))) {
                // a chat is opening: cover first, then check whose chat it is
                preemptiveUntil = SystemClock.uptimeMillis() + 1500;
                showCover(lastArea != null ? lastArea : defaultArea(), new ArrayList<CoverLogic.Msg>());
            }
            if (wa || ime) {
                bg.post(evalFull);
                bg.postDelayed(evalFull, 100);
                bg.postDelayed(evalFull, 250);
                bg.postDelayed(evalFull, 600);
            } else {
                bg.post(evalFull);
            }
            return;
        }

        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            bg.post(evalLight);
            bg.postDelayed(evalLight, 150);
            return;
        }

        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && (coverUp || wa)) {
            bg.removeCallbacks(evalLight);
            bg.postDelayed(evalLight, 120); // bursts of changes become one look
        }
    }

    private Rect defaultArea() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return new Rect(0, (int) (dm.heightPixels * 0.116), dm.widthPixels, (int) (dm.heightPixels * 0.909));
    }

    // ---------- looking at the screen (background thread) ----------

    private void resetSession() {
        sessionWho = null;
        tracker = null;
        lastFull = 0;
    }

    private void postHide() {
        ui.post(hideRunnable);
    }

    // true while the notification shade (or a similar big panel from the system) is pulled down
    private boolean shadeOpen() {
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            if (ws == null) return false;
            DisplayMetrics dm = getResources().getDisplayMetrics();
            Rect b = new Rect();
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                w.getBoundsInScreen(b);
                if (b.top <= 0 && b.height() > dm.heightPixels * 0.35f && b.width() >= dm.widthPixels * 0.8f) return true;
            }
        } catch (Exception e) {
            // no window list available
        }
        return false;
    }

    // top edge of the keyboard, or 0 when there is none
    private int imeTop() {
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            if (ws == null) return 0;
            Rect b = new Rect();
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                w.getBoundsInScreen(b);
                if (b.height() > 0) return b.top;
            }
        } catch (Exception e) {
            // no window list available
        }
        return 0;
    }

    private void evaluate(boolean full) {
        long upNow = SystemClock.uptimeMillis();
        if (upNow - lastEvalAt < 60) return; // never look more often than that
        lastEvalAt = upNow;
        try {
            if (!anyCover()) {
                postHide();
                resetSession();
                return;
            }
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (!pm.isInteractive()) return;

            if (shadeOpen()) {
                if (coverUp) log("[cover: hidden while the shade is open]");
                postHide();
                return;
            }
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            if (!root.refresh()) return; // an out-of-date picture of the screen: wait for a fresh one
            String pkg = String.valueOf(root.getPackageName());
            scanIfAsked(root, pkg);

            if (pkg.equals("com.android.systemui")) {
                postHide();
                return;
            }
            if (imePkgs.contains(pkg)) return; // the keyboard has focus: leave things as they are
            if (!isWhatsApp(pkg)) {
                if (!pkg.equals(getPackageName())) {
                    postHide();
                    resetSession();
                }
                return;
            }

            // a chat screen has this exact title view; the chat list does not
            AccessibilityNodeInfo titleNode = null;
            List<AccessibilityNodeInfo> t = root.findAccessibilityNodeInfosByViewId(pkg + ":id/conversation_contact_name");
            if (t != null && !t.isEmpty()) titleNode = t.get(0);
            String title = titleNode != null && titleNode.getText() != null
                    ? titleNode.getText().toString().trim() : null;
            if (title == null || title.isEmpty()) {
                if (preemptiveUntil > upNow) return; // a chat is still loading: keep the cover for a moment
                postHide();
                resetSession();
                return;
            }

            String who = null;
            for (String n : Config.getContactList(this)) {
                if (n.trim().equalsIgnoreCase(title) && People.getCover(this, n)) who = n;
            }
            if (who == null) {
                preemptiveUntil = 0;
                postHide();
                resetSession();
                return;
            }
            preemptiveUntil = 0;

            if (!who.equals(sessionWho)) {
                sessionWho = who;
                tracker = new CoverLogic.Tracker(upNow, 3000, People.getCoverMsgs(this, who));
                lastFull = 0;
                lastRead = 0;
            }

            // where the message list is
            AccessibilityNodeInfo list = null;
            Rect area = lastArea;
            if (full || area == null || !coverUp || upNow - lastFull > 2000) {
                list = findList(root);
                area = list != null ? boundsOf(list) : fallbackArea(root, pkg, titleNode);
                lastFull = upNow;
                lastArea = new Rect(area);
            }

            // new messages
            if (upNow - lastRead > 500) {
                lastRead = upNow;
                if (list == null) list = findList(root);
                if (list != null && tracker != null) {
                    List<CoverLogic.Msg> visible = readMessages(list);
                    if (tracker.feed(visible, upNow)) People.setCoverMsgs(this, who, tracker.fresh);
                }
            }

            int ime = imeTop();
            Rect show = area;
            if (ime > 0 && area.bottom > ime) show = new Rect(area.left, area.top, area.right, Math.max(ime, area.top + 1));
            postShow(show, tracker == null ? new ArrayList<CoverLogic.Msg>() : new ArrayList<>(tracker.fresh));

            String wc = lastWaClass;
            if (wc.startsWith("com.whatsapp.") && !wc.contains("Dialog") && !wc.contains("Popup")
                    && !wc.contains("HomeActivity") && !wc.equals(knownChatClass)) {
                knownChatClass = wc; // next time the cover can go up the instant this screen opens
                getSharedPreferences("wabot_cover", MODE_PRIVATE).edit().putString("chat_class", wc).apply();
            }
        } catch (Throwable t) {
            log("[cover error: " + t + "]");
        }
    }

    private Rect boundsOf(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    // the message list: the biggest scrolling list on a chat screen
    private AccessibilityNodeInfo findList(AccessibilityNodeInfo root) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        if (listId != null) {
            List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId(listId);
            AccessibilityNodeInfo best = null;
            long bestArea = 0;
            if (l != null) {
                Rect r = new Rect();
                for (AccessibilityNodeInfo n : l) {
                    n.getBoundsInScreen(r);
                    long a = (long) r.width() * r.height();
                    if (r.height() >= dm.heightPixels * 0.2 && a > bestArea) {
                        bestArea = a;
                        best = n;
                    }
                }
            }
            if (best != null) return best;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastListScan < 1500) return null; // scanning the whole screen is the slow way: not too often
        lastListScan = now;
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collect(root, 0, all, 700);
        AccessibilityNodeInfo best = null;
        long bestArea = 0;
        Rect r = new Rect();
        for (AccessibilityNodeInfo n : all) {
            CharSequence cls = n.getClassName();
            if (cls == null) continue;
            String c = cls.toString();
            if (!(c.contains("RecyclerView") || c.contains("ListView"))) continue;
            n.getBoundsInScreen(r);
            if (r.width() >= dm.widthPixels * 0.85 && r.height() >= dm.heightPixels * 0.2) {
                long a = (long) r.width() * r.height();
                if (a > bestArea) {
                    bestArea = a;
                    best = n;
                }
            }
        }
        if (best != null && best.getViewIdResourceName() != null) listId = best.getViewIdResourceName();
        return best;
    }

    // if the list can't be found: the space between the top bar and the message box
    private Rect fallbackArea(AccessibilityNodeInfo root, String pkg, AccessibilityNodeInfo titleNode) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sw = dm.widthPixels;
        int sh = dm.heightPixels;
        int top = (int) (sh * 0.116);
        int bottom = (int) (sh * 0.909);
        Rect r = new Rect();
        if (titleNode != null) {
            titleNode.getBoundsInScreen(r);
            top = r.bottom + Ui.dp(this, 14);
        }
        List<AccessibilityNodeInfo> e = root.findAccessibilityNodeInfosByViewId(pkg + ":id/entry");
        if (e != null && !e.isEmpty()) {
            e.get(0).getBoundsInScreen(r);
            bottom = r.top - Ui.dp(this, 10);
        }
        if (bottom <= top) {
            top = (int) (sh * 0.116);
            bottom = (int) (sh * 0.909);
        }
        return new Rect(0, top, sw, bottom);
    }

    private void collect(AccessibilityNodeInfo node, int depth, List<AccessibilityNodeInfo> out, int max) {
        if (node == null || depth > 30 || out.size() > max) return;
        out.add(node);
        for (int i = 0; i < node.getChildCount(); i++) {
            collect(node.getChild(i), depth + 1, out, max);
        }
    }

    // the text messages currently on screen, top to bottom (only the visible rows are read)
    private List<CoverLogic.Msg> readMessages(AccessibilityNodeInfo list) {
        List<CoverLogic.Msg> out = new ArrayList<>();
        int sw = getResources().getDisplayMetrics().widthPixels;
        int rows = Math.min(list.getChildCount(), 40);
        Rect r = new Rect();
        for (int i = 0; i < rows; i++) {
            AccessibilityNodeInfo row = list.getChild(i);
            if (row == null) continue;
            List<AccessibilityNodeInfo> nodes = new ArrayList<>();
            collect(row, 0, nodes, 60);
            List<CoverLogic.Item> items = new ArrayList<>();
            for (AccessibilityNodeInfo n : nodes) {
                CharSequence tx = n.getText();
                if (tx == null || tx.length() == 0) continue;
                n.getBoundsInScreen(r);
                items.add(new CoverLogic.Item(tx.toString(), r.left, r.right));
            }
            CoverLogic.Msg m = CoverLogic.parseRow(items, sw);
            if (m != null) out.add(m);
        }
        return out;
    }

    // ---------- screen scan (for fixing the cover on a different phone or WhatsApp version) ----------

    private void scanIfAsked(AccessibilityNodeInfo root, String pkg) {
        if (scansLeft <= 0) return;
        long now = System.currentTimeMillis();
        if (pkg.equals(lastScanPkg) && now - lastScan < 4000) return;
        lastScan = now;
        lastScanPkg = pkg;
        scansLeft--;

        StringBuilder sb = new StringBuilder();
        sb.append("=== scan of ").append(pkg).append(" at ")
                .append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date())).append(" ===\n");
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            Rect b = new Rect();
            if (ws != null) {
                for (AccessibilityWindowInfo w : ws) {
                    w.getBoundsInScreen(b);
                    sb.append("WINDOW type=").append(w.getType()).append(" layer=").append(w.getLayer())
                            .append(" active=").append(w.isActive()).append(" title=").append(w.getTitle())
                            .append(" bounds=").append(b.flattenToString()).append("\n");
                }
            }
        } catch (Exception e) {
            sb.append("(no window list)\n");
        }
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collect(root, 0, all, 700);
        Rect r = new Rect();
        int count = 0;
        for (AccessibilityNodeInfo n : all) {
            if (count++ > 90) break;
            n.getBoundsInScreen(r);
            String id = n.getViewIdResourceName();
            String text = n.getText() == null ? "" : n.getText().toString().replace("\n", " ");
            if (text.length() > 30) text = text.substring(0, 30);
            sb.append(id == null ? "-" : id).append(" | ").append(n.getClassName()).append(" | ")
                    .append(text).append(" | ").append(r.flattenToString()).append("\n");
        }
        String old = ScanDump.get(this);
        if (old.length() > 12000) old = "";
        String head;
        synchronized (recentEvents) {
            head = scansLeft == 2 ? "=== recent screens ===\n" + recentEvents + "\n" : "";
        }
        ScanDump.set(this, old + head + sb + "\n");
        MsgLog.add(this, "[scan saved for " + pkg + "; " + scansLeft + " left]");
    }

    // ---------- drawing (main thread) ----------

    private void postShow(final Rect area, final List<CoverLogic.Msg> msgs) {
        ui.post(new Runnable() {
            public void run() {
                boolean was = coverUp;
                showCover(area, msgs);
                if (!was && coverUp) log("[cover: on]");
            }
        });
    }

    private boolean dark() {
        int mode = Config.getCoverTheme(this);
        if (mode == 1) return true;
        if (mode == 2) return false;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private FrameLayout buildCover() {
        boolean dk = dark();
        int bg = dk ? Color.parseColor("#0B141A") : Color.parseColor("#EFEAE2");
        int chipBg = dk ? Color.parseColor("#182229") : Color.parseColor("#FFFFFF");
        int chipText = dk ? Color.parseColor("#8696A0") : Color.parseColor("#54656F");
        int noticeBg = dk ? Color.parseColor("#182229") : Color.parseColor("#FFEECD");
        int noticeText = dk ? Color.parseColor("#FFD279") : Color.parseColor("#54656F");

        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(bg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 12));

        TextView chip = new TextView(this);
        chip.setText("Today");
        chip.setTextSize(13);
        chip.setTextColor(chipText);
        chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        Ui.roundBackground(chip, 8, chipBg);
        col.addView(chip, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView notice = new TextView(this);
        notice.setText("\uD83D\uDD12 Messages and calls are end-to-end encrypted. Only people in this chat can read, listen to, or share them. Learn more");
        notice.setTextSize(13);
        notice.setTextColor(noticeText);
        notice.setGravity(Gravity.CENTER);
        notice.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        Ui.roundBackground(notice, 8, noticeBg);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(this, 12);
        col.addView(notice, nlp);

        msgBox = new LinearLayout(this);
        msgBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(msgBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        scroller = new ScrollView(this);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(col, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        f.addView(scroller, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        shownSig = "";
        return f;
    }

    // the messages sent or received while the cover is up, as chat bubbles
    private void fillMessages(List<CoverLogic.Msg> msgs, int width) {
        StringBuilder sig = new StringBuilder();
        for (CoverLogic.Msg m : msgs) sig.append(m.out ? "o" : "i").append(m.time).append(m.text).append('\u0001');
        if (sig.toString().equals(shownSig)) return;
        shownSig = sig.toString();

        boolean dk = dark();
        int outBg = dk ? Color.parseColor("#005C4B") : Color.parseColor("#D9FDD3");
        int inBg = dk ? Color.parseColor("#202C33") : Color.parseColor("#FFFFFF");
        int textColor = dk ? Color.parseColor("#E9EDEF") : Color.parseColor("#111B21");
        int timeColor = dk ? Color.parseColor("#8696A0") : Color.parseColor("#667781");

        msgBox.removeAllViews();
        for (CoverLogic.Msg m : msgs) {
            LinearLayout bubble = new LinearLayout(this);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 4));
            Ui.roundBackground(bubble, 10, m.out ? outBg : inBg);

            TextView tv = new TextView(this);
            tv.setText(m.text);
            tv.setTextSize(15);
            tv.setTextColor(textColor);
            tv.setMaxWidth((int) (width * 0.78));
            bubble.addView(tv);

            if (!m.time.isEmpty()) {
                TextView tm = new TextView(this);
                tm.setText(m.time);
                tm.setTextSize(11);
                tm.setTextColor(timeColor);
                tm.setGravity(Gravity.END);
                bubble.addView(tm, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }

            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.topMargin = Ui.dp(this, 6);
            blp.gravity = m.out ? Gravity.END : Gravity.START;
            msgBox.addView(bubble, blp);
        }
        scroller.post(new Runnable() {
            public void run() {
                if (scroller != null) scroller.fullScroll(android.view.View.FOCUS_DOWN);
            }
        });
    }

    private void showCover(Rect area, List<CoverLogic.Msg> msgs) {
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (cover == null) {
            cover = buildCover();
            lp = new WindowManager.LayoutParams(area.width(), area.height(),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = area.left;
            lp.y = area.top;
            try {
                wm.addView(cover, lp);
                coverUp = true;
            } catch (Exception ex) {
                cover = null;
                coverUp = false;
                log("[cover error: could not draw it: " + ex + "]");
                return;
            }
        } else if (lp.x != area.left || lp.y != area.top || lp.width != area.width() || lp.height != area.height()) {
            lp.x = area.left;
            lp.y = area.top;
            lp.width = area.width();
            lp.height = area.height();
            try {
                wm.updateViewLayout(cover, lp);
            } catch (Exception ex) {
                // the window is gone
            }
        }
        fillMessages(msgs, area.width());
    }

    private void hideCover() {
        if (cover != null) {
            try {
                wm.removeView(cover);
            } catch (Exception e) {
                // already gone
            }
            cover = null;
            msgBox = null;
            scroller = null;
        }
        coverUp = false;
    }
}
