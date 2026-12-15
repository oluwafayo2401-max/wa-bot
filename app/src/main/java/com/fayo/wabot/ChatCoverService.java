package com.fayo.wabot;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

// Draws a blank "brand new chat" over the message area of the WhatsApp chats you chose.
// It can only be switched off from that person's page in WA Bot.
public class ChatCoverService extends AccessibilityService {
    public static volatile boolean connected = false;
    public static volatile int scansLeft = 0;

    private static final StringBuilder recentEvents = new StringBuilder();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private FrameLayout cover;
    private WindowManager.LayoutParams lp;
    private String lastLogged = "";
    private Rect lastArea = null;
    private long lastFull = 0;
    private long lastContentEval = 0;
    private long preemptiveUntil = 0;
    private long lastScan = 0;
    private String lastScanPkg = "";
    private boolean anyCoverCache = false;
    private long anyCoverAt = 0;

    private final Runnable tick = new Runnable() {
        public void run() {
            evaluate(true);
            handler.postDelayed(this, 1000);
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
        handler.post(tick);
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        connected = false;
        handler.removeCallbacks(tick);
        removeCover();
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {
    }

    private boolean isWhatsApp(String pkg) {
        return pkg.equals("com.whatsapp") || pkg.equals("com.whatsapp.w4b");
    }

    private boolean anyCover() {
        long now = System.currentTimeMillis();
        if (now - anyCoverAt > 1500) {
            anyCoverAt = now;
            anyCoverCache = false;
            for (String n : Config.getContactList(this)) {
                if (People.getCover(this, n)) {
                    anyCoverCache = true;
                    break;
                }
            }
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
        recentEvents.append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date())).append("  ").append(s).append("\n");
        if (recentEvents.length() > 2500) recentEvents.delete(0, recentEvents.length() - 2000);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        int type = event.getEventType();
        String pkg = event.getPackageName() == null ? "" : event.getPackageName().toString();
        String cls = event.getClassName() == null ? "" : event.getClassName().toString();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) noteEvent(pkg + " / " + cls);

        if (!anyCover()) {
            if (cover != null) removeCover();
            return;
        }
        boolean wa = isWhatsApp(pkg);

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (!wa && !pkg.equals("com.android.systemui") && !pkg.equals(getPackageName())) {
                removeCover(); // another app, the home screen or recent apps: gone at once
                return;
            }
            if (wa && cls.contains("HomeActivity")) {
                preemptiveUntil = 0;
                removeCover(); // back on the chat list: gone at once
                return;
            }
            if (wa && cls.contains("Conversation") && cover == null && !shadeOpen()) {
                // a chat is opening: cover first, then check whose chat it is
                preemptiveUntil = System.currentTimeMillis() + 1500;
                showCover(lastArea != null ? lastArea : defaultArea());
            }
            handler.post(evalFull);
            handler.postDelayed(evalFull, 150);
            handler.postDelayed(evalFull, 400);
            handler.postDelayed(evalFull, 900);
            return;
        }

        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (shadeOpen()) {
                hideForShade("window list");
            } else {
                handler.post(evalLight);
                handler.postDelayed(evalLight, 150);
            }
            return;
        }

        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && (cover != null || wa)) {
            long now = System.currentTimeMillis();
            if (now - lastContentEval > 200) {
                lastContentEval = now;
                handler.post(evalLight);
            }
        }
    }

    private Rect defaultArea() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return new Rect(0, (int) (dm.heightPixels * 0.116), dm.widthPixels, (int) (dm.heightPixels * 0.909));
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

    private void hideForShade(String how) {
        preemptiveUntil = 0;
        if (cover != null) {
            removeCover();
            log("[cover: hidden while the shade is open (" + how + ")]");
        }
    }

    private void evaluate(boolean full) {
        try {
            if (!anyCover()) {
                removeCover();
                return;
            }
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (!pm.isInteractive()) return;

            if (shadeOpen()) {
                hideForShade("window list");
                return;
            }
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            root.refresh();
            String pkg = String.valueOf(root.getPackageName());
            scanIfAsked(root, pkg);

            if (pkg.equals("com.android.systemui")) {
                hideForShade("active window");
                return;
            }
            if (!isWhatsApp(pkg)) {
                if (!pkg.equals(getPackageName())) removeCover();
                return;
            }

            AccessibilityNodeInfo titleNode = null;
            List<AccessibilityNodeInfo> t = root.findAccessibilityNodeInfosByViewId(pkg + ":id/conversation_contact_name");
            if (t != null && !t.isEmpty()) titleNode = t.get(0);
            List<AccessibilityNodeInfo> all = null;
            if (titleNode == null) {
                // a different WhatsApp version may name it slightly differently
                all = new ArrayList<>();
                collect(root, 0, all);
                for (AccessibilityNodeInfo n : all) {
                    String r = n.getViewIdResourceName();
                    if (r != null && r.contains("contact_name") && n.getText() != null) {
                        titleNode = n;
                        break;
                    }
                }
            }
            String title = titleNode != null && titleNode.getText() != null
                    ? titleNode.getText().toString().trim() : null;
            long now = System.currentTimeMillis();
            if (title == null || title.isEmpty()) {
                if (preemptiveUntil > now) return; // still loading: keep the cover for a moment
                removeCover(); // chat list or another WhatsApp screen
                return;
            }

            String who = null;
            for (String n : Config.getContactList(this)) {
                if (n.trim().equalsIgnoreCase(title) && People.getCover(this, n)) who = n;
            }
            if (who == null) {
                preemptiveUntil = 0;
                removeCover();
                return;
            }
            preemptiveUntil = 0;

            Rect area = null;
            if (cover == null || full || now - lastFull > 1000) {
                if (all == null) {
                    all = new ArrayList<>();
                    collect(root, 0, all);
                }
                area = findMessageArea(all, pkg, titleNode);
                lastFull = now;
                lastArea = new Rect(area);
            }
            boolean wasShown = cover != null;
            showCover(area != null ? area : (lastArea != null ? lastArea : defaultArea()));
            if (!wasShown) log("[cover: on for " + who + "]");
        } catch (Throwable t) {
            log("[cover error: " + t + "]");
        }
    }

    private void collect(AccessibilityNodeInfo node, int depth, List<AccessibilityNodeInfo> out) {
        if (node == null || depth > 30 || out.size() > 700) return;
        out.add(node);
        for (int i = 0; i < node.getChildCount(); i++) {
            collect(node.getChild(i), depth + 1, out);
        }
    }

    private AccessibilityNodeInfo findById(List<AccessibilityNodeInfo> all, String id) {
        for (AccessibilityNodeInfo n : all) {
            String r = n.getViewIdResourceName();
            if (r != null && r.equals(id)) return n;
        }
        return null;
    }

    // the message list: the biggest scrolling list on a chat screen; otherwise the space between the top bar and the message box
    private Rect findMessageArea(List<AccessibilityNodeInfo> all, String pkg, AccessibilityNodeInfo titleNode) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sw = dm.widthPixels;
        int sh = dm.heightPixels;
        Rect best = null;
        long bestArea = 0;
        Rect r = new Rect();
        for (AccessibilityNodeInfo n : all) {
            CharSequence cls = n.getClassName();
            if (cls == null) continue;
            String c = cls.toString();
            if (!(c.contains("RecyclerView") || c.contains("ListView"))) continue;
            n.getBoundsInScreen(r);
            if (r.width() >= sw * 0.85 && r.height() >= sh * 0.3) {
                long a = (long) r.width() * r.height();
                if (a > bestArea) {
                    bestArea = a;
                    best = new Rect(r);
                }
            }
        }
        if (best != null) return best;

        int top = (int) (sh * 0.116);
        int bottom = (int) (sh * 0.909);
        if (titleNode != null) {
            titleNode.getBoundsInScreen(r);
            top = r.bottom + Ui.dp(this, 14);
        }
        AccessibilityNodeInfo entry = findById(all, pkg + ":id/entry");
        if (entry != null) {
            entry.getBoundsInScreen(r);
            bottom = r.top - Ui.dp(this, 10);
        }
        if (bottom <= top) {
            top = (int) (sh * 0.116);
            bottom = (int) (sh * 0.909);
        }
        return new Rect(0, top, sw, bottom);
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
        collect(root, 0, all);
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
        String head = scansLeft == 2 ? "=== recent screens ===\n" + recentEvents + "\n" : "";
        ScanDump.set(this, old + head + sb + "\n");
        MsgLog.add(this, "[scan saved for " + pkg + "; " + scansLeft + " left]");
    }

    // ---------- the blank "new chat" screen ----------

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
        col.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), 0);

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

        f.addView(col, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        return f;
    }

    private void showCover(Rect area) {
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (cover == null) {
            cover = buildCover();
            lp = new WindowManager.LayoutParams(area.width(), area.height(),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = area.left;
            lp.y = area.top;
            try {
                wm.addView(cover, lp);
            } catch (Exception ex) {
                cover = null;
                log("[cover error: could not draw it: " + ex + "]");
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
    }

    private void removeCover() {
        if (cover != null) {
            try {
                wm.removeView(cover);
            } catch (Exception e) {
                // already gone
            }
            cover = null;
        }
    }
}
