package uz.bitik.muharrir;

import android.annotation.TargetApi;
import android.app.Activity;
import android.window.OnBackInvokedDispatcher;

/**
 * Back on Android 13 and later, where it is delivered through an OnBackInvokedCallback.
 * In a class of its own on purpose: that interface does not exist on older Android, and a class whose code
 * creates such a callback cannot be verified there. While this lived in MainActivity, Android 7-12 logged
 * "Rejecting re-init on previously-failed class ... OnBackInvokedCallback" at every start and had to check the
 * whole activity class again each time. Here only this small class is affected, and it is never loaded there.
 */
@TargetApi(33)
final class Back33 {
    private Back33() { }

    static void register(Activity activity, Runnable onBack) {
        activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, onBack::run);
    }
}
