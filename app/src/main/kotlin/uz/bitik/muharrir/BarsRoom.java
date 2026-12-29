package uz.bitik.muharrir;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;

/**
 * The whole screen: the WebView, the native bars over it, the home page over both. What lies over something else is read out by a screen reader after it, and a bar at the upper edge after
 * the document would be wrong; so the order is said here: the upper bars, the document, what is at its lower edge, then the rest. Neither setAccessibilityTraversalBefore nor After can do it:
 * Compose and the WebView write lists of their own (docs/native-migration.md, "Joylashuv").
 */
final class BarsRoom extends FrameLayout {
    private View[] order = {};

    BarsRoom(Context context) { super(context); }

    /** Children of this, the first to be read first, and to be reached first with the Tab key. */
    void readInOrder(View... children) { order = children; }

    private int place(View v) {
        View child = v;
        while (child != null && child.getParent() != this) child = child.getParent() instanceof View ? (View) child.getParent() : null;
        for (int i = 0; i < order.length; i++) if (order[i] == child) return i;
        return order.length;
    }

    /** Only the order is changed: who is there and who is not, Android and the rooms themselves know (WebRoom). */
    @Override
    public void addChildrenForAccessibility(ArrayList<View> children) {
        ArrayList<View> here = new ArrayList<>();
        super.addChildrenForAccessibility(here);
        if (order.length > 0) here.sort((a, b) -> Integer.compare(place(a), place(b)));          // stable: the others stay as they were
        children.addAll(here);
    }

    /** The Tab key goes the same way round. Android would take them as they were added, for each of them begins at the upper edge: the document, the bars above it and those below. Android 7 sorts once more by itself. */
    @Override
    public void addFocusables(ArrayList<View> views, int direction, int mode) {
        ArrayList<View> here = new ArrayList<>();
        super.addFocusables(here, direction, mode);
        if (order.length > 0 && (direction == FOCUS_FORWARD || direction == FOCUS_BACKWARD)) here.sort((a, b) -> Integer.compare(place(a), place(b)));
        views.addAll(here);
    }

    /** What lies at the lower edge of the document. A second finger beside the button it holds means the document: the button is let go. */
    static final class Low extends WebRoom {
        private boolean letsGo;
        Low(Context context) { super(context); }
        void secondFinger() { letsGo = true; }
        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) letsGo = false;
            return letsGo || super.onInterceptTouchEvent(e);          // whoever had the finger hears that it is cancelled
        }
    }
}
