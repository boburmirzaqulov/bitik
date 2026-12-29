package uz.bitik.devtest;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.util.Log;

/** Can this Android read a HEIC at all, without any code of Bitik's? "probe: 480x640; hevc: c2.android.hevc.decoder", or "probe: DecodeException; hevc: none". */
final class Probe {
    static void start(final AssetManager assets, final String file) {
        new Thread() { @Override public void run() {
            String said;
            try {
                Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(assets, file));
                said = b.getWidth() + "x" + b.getHeight();
            } catch (Throwable e) {
                said = e.getClass().getSimpleName();
            }
            StringBuilder hevc = new StringBuilder();
            for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos())
                for (String t : i.getSupportedTypes()) if (!i.isEncoder() && ("video/hevc".equals(t) || "image/vnd.android.heic".equals(t))) hevc.append(' ').append(i.getName());
            Log.i("BitikCaller", "probe: " + said + "; hevc:" + (hevc.length() == 0 ? " none" : hevc));
        } }.start();
    }
}
