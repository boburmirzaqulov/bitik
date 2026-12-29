package uz.bitik.muharrir;

import android.content.Context;
import android.view.DragEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import java.util.ArrayList;

/**
 * Where the WebView stands, or the bars over it. With a native home page in front the page behind it is covered and still visible for Android: a WebView that is INVISIBLE
 * draws nothing in advance, and the first document was a second later for it. So here everything else is kept from it while it is behind: the finger, the
 * keyboard, and whoever reads the screen out. Not with importantForAccessibility: a service may ask for what is not important too.
 */
class WebRoom extends FrameLayout {
    private boolean seen = true;

    WebRoom(Context context) { super(context); }

    /** Is the page in front? */
    void setSeen(boolean on) {
        if (seen == on) return;
        seen = on;
        setDescendantFocusability(on ? ViewGroup.FOCUS_BEFORE_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (!on) {
            // Android takes both kinds of focus, the keyboard's and the screen reader's, from what goes out of sight, and that is all this is for: no frame comes in
            // between. Only after the page is blocked: with a keyboard Android looks for the next one to have the focus at once, and the page would be the first.
            setVisibility(INVISIBLE);
            setVisibility(VISIBLE);
        }
        tellReaders();
    }

    /** Whoever reads the screen out has to ask again what there is in here: the page, or nothing any more. */
    private void tellReaders() {
        AccessibilityManager m = (AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (m == null || !m.isEnabled()) return;
        AccessibilityEvent e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        e.setContentChangeTypes(AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE);
        sendAccessibilityEventUnchecked(e);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return !seen; }
    @SuppressWarnings("ClickableViewAccessibility")          // nothing is clicked here: what the home page leaves over ends here
    @Override public boolean onTouchEvent(MotionEvent e) { return !seen; }
    /** A mouse: its pointer and its wheel. */
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { return !seen || super.dispatchGenericMotionEvent(e); }
    @Override public boolean dispatchDragEvent(DragEvent e) { return seen && super.dispatchDragEvent(e); }
    @Override public void addChildrenForAccessibility(ArrayList<View> children) { if (seen) super.addChildrenForAccessibility(children); }
    /** What the page says by itself: changes, announcements. */
    @Override public boolean requestSendAccessibilityEvent(View child, AccessibilityEvent event) { return seen && super.requestSendAccessibilityEvent(child, event); }
}
