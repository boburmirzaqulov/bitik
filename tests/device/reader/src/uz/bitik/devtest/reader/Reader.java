package uz.bitik.devtest.reader;

import android.accessibilityservice.AccessibilityService;
import android.annotation.TargetApi;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.Build;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

/**
 * An accessibility service that stays connected, as TalkBack does. `uiautomator dump` comes and goes with every look, and with it the tree that a WebView keeps
 * of its page; now and then the WebView does not get over that and a part of the page is missing from then on.
 *   am broadcast -a uz.bitik.devtest.LOOK
 * answers with the window in front, written as uiautomator writes it, with the name of what the reader stands on (focus), and with whether the phone's
 * keyboard is there. --ez kept true: as TalkBack
 * has it in its memory, where only what the app has said to be another one is asked for again. --es stand NAME: puts the reader on that first.
 * What a web page says by itself (a change, focus, an announcement) is in the log as it comes: "web TYPE".
 */
public class Reader extends AccessibilityService {
    private final BroadcastReceiver asked = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!i.getBooleanExtra("kept", false)) fresh();
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;          // between two windows: no answer
            if (i.hasExtra("strokes")) { setResultData(gesture(i.getStringExtra("strokes"), i.getIntExtra("ms", 500))); return; }
            String name = i.getStringExtra("stand");
            if (name != null) stand(root, name);
            AccessibilityNodeInfo at = findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
            StringBuilder out = new StringBuilder("<hierarchy");
            attribute(out, "focus", at == null ? null : name(at));
            attribute(out, "keyboard", String.valueOf(isKeyboardThere()));
            out.append('>');
            Rect window = new Rect();
            root.getBoundsInScreen(window);
            write(root, window, out);
            setResultData(out.append("</hierarchy>").toString());
        }
    };

    /** PROBE: fingers that go down together, "x1,y1,x2,y2;x1,y1,x2,y2". */
    @TargetApi(24) private String gesture(String strokes, int ms) {
        android.accessibilityservice.GestureDescription.Builder g = new android.accessibilityservice.GestureDescription.Builder();
        for (String s : strokes.split(";")) {
            String[] n = s.split(",");
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(Float.parseFloat(n[0]), Float.parseFloat(n[1])); p.lineTo(Float.parseFloat(n[2]), Float.parseFloat(n[3]));
            g.addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, ms));
        }
        return String.valueOf(dispatchGesture(g.build(), new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription d) { Log.i("BitikReader", "gesture done"); }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription d) { Log.i("BitikReader", "gesture cancelled"); }
        }, null));
    }

    private boolean isKeyboardThere() {
        for (AccessibilityWindowInfo w : getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
        return false;
    }

    private static CharSequence name(AccessibilityNodeInfo n) { return n.getText() != null && n.getText().length() > 0 ? n.getText() : n.getContentDescription(); }

    private static boolean stand(AccessibilityNodeInfo n, String name) {
        if (name.contentEquals(String.valueOf(name(n)))) return n.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null && stand(c, name)) return true; }
        return false;
    }

    /** The tree as it is now and not as the last events told it. */
    @TargetApi(33) private void fresh() { if (Build.VERSION.SDK_INT >= 33) clearCache(); }

    /** Only what is inside the window, as with uiautomator: the boxes of a web page are rounded up and may be some pixels wider than that. */
    private static void write(AccessibilityNodeInfo n, Rect window, StringBuilder out) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (!r.intersect(window)) r.setEmpty();
        out.append("<node");
        attribute(out, "text", n.getText());
        attribute(out, "resource-id", n.getViewIdResourceName());
        attribute(out, "class", n.getClassName());
        attribute(out, "package", n.getPackageName());
        attribute(out, "content-desc", n.getContentDescription());
        AccessibilityNodeInfo before = n.getTraversalBefore(), after = n.getTraversalAfter();
        if (before != null) attribute(out, "before", String.valueOf(before.getClassName()) + " " + name(before));
        if (after != null) attribute(out, "after", String.valueOf(after.getClassName()) + " " + name(after));
        attribute(out, "bounds", "[" + r.left + "," + r.top + "][" + r.right + "," + r.bottom + "]");
        out.append('>');
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c != null && c.isVisibleToUser()) write(c, window, out);
        }
        out.append("</node>");
    }

    private static void attribute(StringBuilder out, String name, CharSequence value) {
        out.append(' ').append(name).append("=\"");
        for (int i = 0; value != null && i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '&') out.append("&amp;"); else if (c == '<') out.append("&lt;"); else if (c == '>') out.append("&gt;"); else if (c == '"') out.append("&quot;");
            else if (c < ' ') out.append("&#").append((int) c).append(';'); else out.append(c);
        }
        out.append('"');
    }

    @Override @TargetApi(33)
    protected void onServiceConnected() {
        IntentFilter f = new IntentFilter("uz.bitik.devtest.LOOK");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(asked, f, Context.RECEIVER_EXPORTED); else registerReceiver(asked, f);
        Log.i("BitikReader", "listens");
    }

    @Override public boolean onUnbind(Intent i) { try { unregisterReceiver(asked); } catch (RuntimeException e) { /* it never listened */ } return super.onUnbind(i); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if ("android.webkit.WebView".contentEquals(String.valueOf(e.getClassName()))) Log.i("BitikReader", "web " + AccessibilityEvent.eventTypeToString(e.getEventType()));
    }
    @Override public void onInterrupt() { }
}
