package uz.bitik.devtest;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

/**
 * "The other app". Started by the test harness with extras, it hands one bundled sample to Bitik the way
 * a messenger does: an implicit VIEW or SEND intent limited to Bitik's package, with a read grant and
 * without FLAG_ACTIVITY_NEW_TASK, so Bitik's screen lands in this task.
 *   am start -n uz.bitik.devtest/.Caller --es file qidiruv.pdf [--es action send] [--es source telegram] [--ez persist true] [--ei long 1200] [--ei slow 6000] [--ez over true]
 * "telegram" serves the file from an authority Bitik treats as a temporary source; "persist" lets Bitik keep
 * the permission, as the system file picker does; "long" gives the file a display name with that many letters before its own.
 * "over": the screen of Bitik that is there already, in this task, gets this file too (onNewIntent), and what is above it is closed.
 * "slow", also without a file: from now on, until this process ends, the provider takes so many ms to say what a file is called.
 * "probe", instead of "file": nothing is sent, this app unpacks the picture itself and says in the log whether this Android can (Probe).
 */
public class Caller extends Activity {
    static String mimeOf(String n) {
        String e = n.substring(n.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        switch (e) {
            case "pdf": return "application/pdf";
            case "docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "txt": return "text/plain";
            case "csv": return "text/csv";
            case "json": return "application/json";
            case "heic": return "image/heic";
            case "xlsx": return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "mp4": return "video/mp4";
            case "ts": return "video/mp2t";
            case "wav": return "audio/x-wav";
            case "jpg": return "image/jpeg";
            case "zip": return "application/zip";
            case "rar": return "application/vnd.rar";
            default: return "application/octet-stream";
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView t = new TextView(this);
        t.setText("Bitik test caller");
        t.setTextSize(24);
        t.setPadding(48, 240, 48, 48);
        setContentView(t);
        if (state == null) send(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        send(intent);
    }

    private void send(Intent in) {
        Files.slow = in.getIntExtra("slow", 0);
        if (in.hasExtra("probe")) { Probe.start(getAssets(), "samples/" + in.getStringExtra("probe")); return; }
        String file = in.getStringExtra("file");
        if (file == null) return;                         // started from the launcher: just show this screen
        String auth = "telegram".equals(in.getStringExtra("source")) ? "uz.bitik.devtest.telegram" : "uz.bitik.devtest.files";
        Uri uri = Uri.parse("content://" + auth + "/" + Uri.encode(file) + (in.hasExtra("long") ? "?long=" + in.getIntExtra("long", 0) : ""));
        String mime = mimeOf(file);
        Intent i;
        if ("send".equals(in.getStringExtra("action"))) {
            i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri);   // startActivity moves it to ClipData
        } else {
            i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime);
        }
        i.setPackage("uz.bitik.muharrir");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (in.getBooleanExtra("persist", false)) i.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (in.getBooleanExtra("over", false)) i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(i);
            Log.i("BitikCaller", "sent " + i.getAction() + " " + uri);
        } catch (Exception e) {
            Log.e("BitikCaller", "send failed", e);
        }
    }
}
