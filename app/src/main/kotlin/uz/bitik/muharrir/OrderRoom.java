package uz.bitik.muharrir;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;

/** PROBE, not to be merged: says itself in which order its views are read out. */
final class OrderRoom extends FrameLayout {
    View[] order;
    OrderRoom(Context c) { super(c); }
    @Override public void addChildrenForAccessibility(ArrayList<View> out) {
        if (order == null) { super.addChildrenForAccessibility(out); return; }
        for (View v : order) add(v, out);
        for (int i = 0; i < getChildCount(); i++) { boolean has = false; for (View v : order) has |= v == getChildAt(i); if (!has) add(getChildAt(i), out); }
    }
    private static void add(View v, ArrayList<View> out) {
        if (v.getVisibility() != VISIBLE) return;
        if (v.isImportantForAccessibility()) out.add(v); else if (v instanceof android.view.ViewGroup) v.addChildrenForAccessibility(out);
    }
}
