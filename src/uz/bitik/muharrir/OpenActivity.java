package uz.bitik.muharrir;

/**
 * Opens files handed over by other apps ("Open with Bitik", "Share to Bitik").
 * It is a normal (non-singleTask) activity, so it runs on top of the app that sent the file —
 * Telegram, a file manager, mail — and Back returns to that app instead of Bitik's home screen.
 */
public class OpenActivity extends MainActivity {
    @Override
    protected boolean isExternalLaunch() {
        return true;
    }
}
