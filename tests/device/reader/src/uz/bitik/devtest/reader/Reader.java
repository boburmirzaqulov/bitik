package uz.bitik.devtest.reader;

import android.accessibilityservice.AccessibilityService;
import android.annotation.TargetApi;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Build;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * An accessibility service that stays connected, as TalkBack does. `uiautomator dump` comes and goes with every look, and with it the tree that a WebView keeps
 * of its page; now and then the WebView does not get over that and a part of the page is missing from then on.
 *   am broadcast -a uz.bitik.devtest.LOOK
 * answers with the window in front, written as uiautomator writes it, with the name of what the reader stands on (focus), and with whether the phone's
 * keyboard is there. --ez kept true: as TalkBack
 * has it in its memory, where only what the app has said to be another one is asked for again. --es stand NAME: puts the reader on that first.
 * --ez windows true: every window that the app in front has on the screen, the largest first. The buttons of Android's own video player are such a second window.
 * --es step NAME: what TalkBack does with a slider when a volume key is pressed, forward or with --ez back true the other way; the answer says whether that was taken.
 *   am broadcast -a uz.bitik.devtest.SOUND --ei gain 1
 * takes the phone's sound as another app does: 1 for good, 2 for a while (a call), 3 for a word; 0 gives it back.
 * What a web page says by itself (a change, focus, an announcement) is in the log as it comes: "web TYPE".
 */
public class Reader extends AccessibilityService {
    private final BroadcastReceiver asked = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (SOUND.equals(i.getAction())) { setResultData(sound(i.getIntExtra("gain", 0))); return; }
            if (!i.getBooleanExtra("kept", false)) fresh();
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;          // between two windows: no answer
            String name = i.getStringExtra("stand");
            if (name != null) act(root, name, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
            String slider = i.getStringExtra("step");
            if (slider != null) { setResultData("stepped " + act(root, slider, i.getBooleanExtra("back", false) ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)); return; }
            AccessibilityNodeInfo at = findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
            StringBuilder out = new StringBuilder("<hierarchy");
            attribute(out, "focus", at == null ? null : name(at));
            attribute(out, "keyboard", String.valueOf(isKeyboardThere()));
            out.append('>');
            for (AccessibilityNodeInfo r : i.getBooleanExtra("windows", false) ? windowsOf(root) : Collections.singletonList(root)) {
                Rect window = new Rect();
                r.getBoundsInScreen(window);
                write(r, window, out);
            }
            setResultData(out.append("</hierarchy>").toString());
        }
    };

    private List<AccessibilityNodeInfo> windowsOf(AccessibilityNodeInfo front) {
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        all.add(front);
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getId() == front.getWindowId() ? null : w.getRoot();
            if (r != null && String.valueOf(front.getPackageName()).contentEquals(String.valueOf(r.getPackageName()))) all.add(r);
        }
        all.sort(new Comparator<AccessibilityNodeInfo>() {          // no lambda: it is compiled against android.jar alone
            @Override public int compare(AccessibilityNodeInfo a, AccessibilityNodeInfo b) { return Long.compare(area(b), area(a)); }
        });
        return all;
    }

    private static long area(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return (long) r.width() * r.height();
    }

    private boolean isKeyboardThere() {
        for (AccessibilityWindowInfo w : getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
        return false;
    }

    private static CharSequence name(AccessibilityNodeInfo n) { return n.getText() != null && n.getText().length() > 0 ? n.getText() : n.getContentDescription(); }

    private static boolean act(AccessibilityNodeInfo n, String name, int action) {
        if (name.contentEquals(String.valueOf(name(n)))) return n.performAction(action);
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null && act(c, name, action)) return true; }
        return false;
    }

    private static final String SOUND = "uz.bitik.devtest.SOUND";
    private final AudioManager.OnAudioFocusChangeListener taken = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { Log.i("BitikReader", "sound " + change); }
    };
    private String sound(int gain) {
        AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
        return "sound " + (gain == 0 ? a.abandonAudioFocus(taken) : a.requestAudioFocus(taken, AudioManager.STREAM_MUSIC, gain));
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
        attribute(out, "focused", String.valueOf(n.isFocused()));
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
        f.addAction(SOUND);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(asked, f, Context.RECEIVER_EXPORTED); else registerReceiver(asked, f);
        Log.i("BitikReader", "listens");
    }

    @Override public boolean onUnbind(Intent i) { try { unregisterReceiver(asked); } catch (RuntimeException e) { /* it never listened */ } return super.onUnbind(i); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if ("android.webkit.WebView".contentEquals(String.valueOf(e.getClassName()))) Log.i("BitikReader", "web " + AccessibilityEvent.eventTypeToString(e.getEventType()));
    }
    @Override public void onInterrupt() { }
}
