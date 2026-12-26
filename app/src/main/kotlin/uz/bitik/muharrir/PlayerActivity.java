package uz.bitik.muharrir;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.VideoView;

/**
 * Full-screen video player built on the system MediaPlayer. It reads the file straight
 * from its content URI, so multi-gigabyte files and seeking work without loading anything
 * into memory.
 */
public class PlayerActivity extends Activity {
    private VideoView video;
    private MediaController controls;
    private TextView title;
    private int position;
    private boolean wasPlaying = true;

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    /** The name and the buttons are Android's own text: they get the size that was chosen in Settings here. */
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        Configuration chosen = TextSizes.forAndroid(base);
        if (chosen != null) applyOverrideConfiguration(chosen);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Journal.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT < 35) { getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(Color.BLACK); }
        if (state != null) { position = state.getInt("pos", 0); wasPlaying = state.getBoolean("playing", true); }

        final Uri uri = getIntent().getData();
        final String name = getIntent().getStringExtra("title");
        final String mime = getIntent().getStringExtra("mime");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.view.DisplayCutout dc = insets.getDisplayCutout();
                title.setPadding(dp(16) + (dc == null ? 0 : dc.getSafeInsetLeft()), dp(12) + (dc == null ? 0 : dc.getSafeInsetTop()), dp(16) + (dc == null ? 0 : dc.getSafeInsetRight()), dp(12));
                return insets;
            });
        }

        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        title = new TextView(this);
        title.setText(name == null ? "" : name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        title.setPadding(dp(16), dp(12), dp(16), dp(12));
        title.setBackgroundColor(0x99000000);
        root.addView(title, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        controls = new MediaController(this) {
            @Override public void show(int timeout) { super.show(timeout); title.setVisibility(View.VISIBLE); }
            @Override public void hide() { super.hide(); title.setVisibility(View.GONE); }
        };
        controls.setAnchorView(root);
        video.setMediaController(controls);

        video.setOnPreparedListener(mp -> {
            if (position > 0) video.seekTo(position);
            if (wasPlaying) video.start();
            controls.show(3500);
        });
        video.setOnCompletionListener(mp -> controls.show(0));
        video.setOnErrorListener((mp, what, extra) -> {
            Journal.note("player", "MediaPlayer error " + what + "/" + extra, mime != null && mime.matches("(video|audio)/[\\w.+-]{1,40}") ? mime : "");
            showError(root, uri, mime);
            return true;
        });
        video.setVideoURI(uri);
    }

    private void showError(FrameLayout root, Uri uri, String mime) {
        video.setVisibility(View.GONE);
        title.setVisibility(View.VISIBLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        // The message lies over the title bar (its scroll view is added after the bar), so it starts below the bar, however
        // high a large font or a cutout makes that. The same room at the bottom: a message that fits stays in the middle.
        final int edge = dp(28);
        box.setPadding(edge, Math.max(edge, title.getHeight()), edge, Math.max(edge, title.getHeight()));
        title.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            final int room = Math.max(edge, b - t);
            if (box.getPaddingTop() != room) box.post(() -> box.setPadding(edge, room, edge, room));          // not in the middle of a layout
        });
        TextView msg = new TextView(this);
        msg.setText(I18n.t(this, "player_error"));
        msg.setTextColor(Color.WHITE);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        msg.setGravity(Gravity.CENTER);
        msg.setLineSpacing(0, 1.2f);
        box.addView(msg);
        Button other = new Button(this);
        other.setText(I18n.t(this, "open_with"));
        other.setAllCaps(false);
        other.setTypeface(Typeface.DEFAULT_BOLD);
        other.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mime == null ? "video/*" : mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent c = Intent.createChooser(i, I18n.t(this, "open_with"));
            c.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[]{
                    new ComponentName(this, MainActivity.class), new ComponentName(this, OpenActivity.class), new ComponentName(this, PlayerActivity.class)});
            try { startActivity(c); } catch (ActivityNotFoundException ignored) { /* no other player */ }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(20);
        box.addView(other, lp);
        // with a large font on a phone held sideways the text and the button are higher than the screen
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(box, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) immersive();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (video.getVisibility() == View.VISIBLE) {
            wasPlaying = video.isPlaying();
            position = video.getCurrentPosition();
            video.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (video.getVisibility() == View.VISIBLE && position > 0) {
            video.seekTo(position);
            if (wasPlaying) video.start();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("pos", position);
        out.putBoolean("playing", wasPlaying);
    }

    @Override
    protected void onDestroy() {
        video.stopPlayback();
        super.onDestroy();
    }
}
