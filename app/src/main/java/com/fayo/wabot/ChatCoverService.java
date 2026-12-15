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
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

// Draws a blank "brand new chat" over the message area of the WhatsApp chats you chose.
// Long-press the blank area to look at the chat; leaving the chat and coming back covers it again.
public class ChatCoverService extends AccessibilityService {
    public static volatile boolean connected = false;
    public static volatile boolean scanNext = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private FrameLayout cover;
    private WindowManager.LayoutParams lp;
    private String coverTitle = null;
    private boolean coverIsApp = false;
    private String lastLogged = "";

    private final Runnable tick = new Runnable() {
        public void run() {
            evaluate();
            handler.postDelayed(this, 1000);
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

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        // a new screen opened: look now, and again once its text has loaded
        handler.post(new Runnable() {
            public void run() {
                evaluate();
            }
        });
        handler.postDelayed(new Runnable() {
            public void run() {
                evaluate();
            }
        }, 300);
        handler.postDelayed(new Runnable() {
            public void run() {
                evaluate();
            }
        }, 900);
    }

    // A normal "display over other apps" window sits below the notification shade; the accessibility one sits above it.
    private boolean useAppOverlay() {
        return Settings.canDrawOverlays(this);
    }

    private boolean anyCover() {
        for (String n : Config.getContactList(this)) {
            if (People.getCover(this, n)) return true;
        }
        return false;
    }

    private void log(String s) {
        if (!s.equals(lastLogged)) {
            lastLogged = s;
            MsgLog.add(this, s);
        }
    }

    private void evaluate() {
        try {
            if (!anyCover()) {
                removeCover();
                return;
            }
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (!pm.isInteractive()) return;

            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            String pkg = String.valueOf(root.getPackageName());
            boolean wa = pkg.equals("com.whatsapp") || pkg.equals("com.whatsapp.w4b");
            if (!wa) {
                if (pkg.equals("com.android.systemui")) {
                    // the pulled-down shade: a normal overlay stays under it, the fallback one must hide
                    if (!useAppOverlay()) removeCover();
                } else if (!pkg.equals(getPackageName())) {
                    removeCover(); // any other app, home screen or recent apps
                }
                return;
            }

            List<AccessibilityNodeInfo> all = new ArrayList<>();
            collect(root, 0, all);
            if (scanNext) {
                scanNext = false;
                dump(all);
            }

            AccessibilityNodeInfo titleNode = findById(all, pkg + ":id/conversation_contact_name");
            if (titleNode == null) {
                // a different WhatsApp version may name it slightly differently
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
            if (title == null || title.isEmpty()) {
                // chat list or another WhatsApp screen
                removeCover();
                return;
            }

            String who = null;
            for (String n : Config.getContactList(this)) {
                if (n.trim().equalsIgnoreCase(title)) who = n;
            }
            if (who == null || !People.getCover(this, who)) {
                removeCover();
                return;
            }
            Rect area = findMessageArea(all, pkg, titleNode);
            showCover(area, title);
            log("[cover: on for " + who + "]");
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

        int top = (int) (sh * 0.12);
        int bottom = (int) (sh * 0.88);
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
            top = (int) (sh * 0.12);
            bottom = (int) (sh * 0.88);
        }
        return new Rect(0, top, sw, bottom);
    }

    private void dump(List<AccessibilityNodeInfo> all) {
        StringBuilder sb = new StringBuilder();
        Rect r = new Rect();
        int count = 0;
        for (AccessibilityNodeInfo n : all) {
            if (count++ > 160) break;
            n.getBoundsInScreen(r);
            String id = n.getViewIdResourceName();
            String text = n.getText() == null ? "" : n.getText().toString().replace("\n", " ");
            if (text.length() > 40) text = text.substring(0, 40);
            sb.append(id == null ? "-" : id).append(" | ")
                    .append(n.getClassName()).append(" | ")
                    .append(text).append(" | ")
                    .append(r.flattenToString()).append("\n");
        }
        ScanDump.set(this, sb.toString());
        MsgLog.add(this, "[scan saved: " + count + " items. Open Settings > Debug log to read it]");
    }

    // ---------- the blank "new chat" screen ----------

    private boolean dark() {
        int mode = Config.getCoverTheme(this);
        if (mode == 1) return true;
        if (mode == 2) return false;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private View buildCover() {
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
        col.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), 0);

        TextView chip = new TextView(this);
        chip.setText("Today");
        chip.setTextSize(13);
        chip.setTextColor(chipText);
        chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        Ui.roundBackground(chip, 8, chipBg);
        col.addView(chip);

        TextView notice = new TextView(this);
        notice.setText("\uD83D\uDD12 Messages and calls are end-to-end encrypted. Only people in this chat can read, listen to, or share them. Learn more");
        notice.setTextSize(13);
        notice.setTextColor(noticeText);
        notice.setGravity(Gravity.CENTER);
        notice.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        Ui.roundBackground(notice, 8, noticeBg);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(this, 12);
        col.addView(notice, nlp);

        f.addView(col, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        return f;
    }

    private void showCover(Rect area, String title) {
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        boolean app = useAppOverlay();
        if (cover != null && coverIsApp != app) removeCover(); // permission changed: start again with the right type
        if (cover == null) {
            cover = (FrameLayout) buildCover();
            coverIsApp = app;
            lp = new WindowManager.LayoutParams(area.width(), area.height(),
                    app ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = area.left;
            lp.y = area.top;
            coverTitle = title;
            try {
                wm.addView(cover, lp);
            } catch (Exception ex) {
                cover = null;
                log("[cover error: could not draw it: " + ex + "]");
                return;
            }
        } else if (lp.x != area.left || lp.y != area.top || lp.width != area.width() || lp.height != area.height()) {
            lp.x = area.left;
            lp.y = area.top;
            lp.width = area.width();
            lp.height = area.height();
            wm.updateViewLayout(cover, lp);
        }
        coverTitle = title;
    }

    private void removeCover() {
        if (cover != null) {
            try {
                wm.removeView(cover);
            } catch (Exception e) {
                // already gone
            }
            cover = null;
            coverTitle = null;
        }
    }
}
