package uz.bitik.muharrir;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import java.util.ArrayList;

/**
 * Where the WebView stands. With a native home page in front the page behind it is covered and still visible for Android: a WebView that is INVISIBLE
 * draws nothing in advance, and the first document was a second later for it. So here everything else is kept from it while it is behind: the finger, the
 * keyboard, and whoever reads the screen out. Not with importantForAccessibility: a service may ask for what is not important too.
 */
final class WebRoom extends FrameLayout {
    private boolean seen = true;

    WebRoom(Context context) { super(context); }

    /** Is the page in front? */
    void setSeen(boolean on) {
        if (seen == on) return;
        seen = on;
        if (!on) clearChildFocus();
        setDescendantFocusability(on ? ViewGroup.FOCUS_BEFORE_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (on) sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }

    private void clearChildFocus() { View f = findFocus(); if (f != null) f.clearFocus(); }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return !seen; }
    @SuppressWarnings("ClickableViewAccessibility")          // nothing is clicked here: what the home page leaves over ends here
    @Override public boolean onTouchEvent(MotionEvent e) { return !seen; }
    @Override public void addChildrenForAccessibility(ArrayList<View> children) { if (seen) super.addChildrenForAccessibility(children); }
    /** What the page says by itself: changes, announcements. */
    @Override public boolean requestSendAccessibilityEvent(View child, AccessibilityEvent event) { return seen && super.requestSendAccessibilityEvent(child, event); }
}
