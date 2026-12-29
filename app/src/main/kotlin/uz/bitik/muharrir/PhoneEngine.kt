package uz.bitik.muharrir

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import kotlin.math.roundToInt
import uz.bitik.rules.player.Engine
import uz.bitik.rules.player.Media
import uz.bitik.rules.player.Player
import uz.bitik.rules.player.PlayerError

/** The largest size in a room of [w] by [h] that has the shape of [wide] by [high]; while that is not known (0) all of it. A strip that would come out thinner than a line stays one. */
internal fun fitted(w: Int, h: Int, wide: Int, high: Int): Pair<Int, Int> {
    if (wide <= 0 || high <= 0) return w to h
    val by = minOf(w / wide.toFloat(), h / high.toFloat())
    return (wide * by).roundToInt().coerceAtLeast(1) to (high * by).roundToInt().coerceAtLeast(1)
}

/** What MediaPlayer mentions by the way and is the end of it all the same. A phone that can decode the sound but not the picture (4K HEVC, AV1) reports no error: it plays the sound over black.
 *  The other way round (MEDIA_INFO_AUDIO_NOT_PLAYING, 804) it goes on: a film without its sound is better than none. Said since Android 8. */
internal fun errorIn(info: Int): PlayerError? = if (info == MediaPlayer.MEDIA_INFO_VIDEO_NOT_PLAYING) PlayerError.UNPLAYABLE else null

/** For the journal, which is read by others: what a file says it is, if that is no more than a type. */
internal fun mediaType(mime: String?): String = mime?.takeIf { MIME.matches(it) }.orEmpty()

/** Where the picture is: as large as it fits, in the shape that it has, in the middle of the black. */
internal class PictureRoom(context: Context) : ViewGroup(context) {
    val surface = SurfaceView(context).also(::addView)
    private var wide = 0
    private var high = 0

    fun shape(width: Int, height: Int) {
        if (width <= 0 || height <= 0 || width == wide && height == high) return
        wide = width; high = height
        requestLayout()
    }

    override fun onMeasure(width: Int, height: Int) {
        val w = MeasureSpec.getSize(width); val h = MeasureSpec.getSize(height)
        setMeasuredDimension(w, h)
        val (pw, ph) = fitted(w, h, wide, high)
        surface.measure(MeasureSpec.makeMeasureSpec(pw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val x = (r - l - surface.measuredWidth) / 2; val y = (b - t - surface.measuredHeight) / 2
        surface.layout(x, y, x + surface.measuredWidth, y + surface.measuredHeight)
    }
}

/**
 * The phone's own MediaPlayer behind [Engine]. It has the file as long as there is a surface to draw on: Android takes that away when the screen is left, and a decoder that is kept without
 * one is missing in the next app. When it is there again the file is prepared again, and [Player] sends it to where it was.
 */
internal class PhoneEngine(private val context: Context, private val uri: Uri, private val mime: String?, private val room: PictureRoom) : Engine, SurfaceHolder.Callback {
    companion object {
        val FILM: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
        /** Android's media service has crashed, or was stopped with somebody else's file: that says nothing about this one. Three times it does. */
        private const val SERVER_DIED = MediaPlayer.MEDIA_ERROR_SERVER_DIED
        private const val TRIES = 3
        private const val AGAIN_MS = 500L
        private val MAIN = Handler(Looper.getMainLooper())

        /** For a thread that may hang in another app for good: made here, where there is no screen to take along. */
        private fun handedOver(files: ContentResolver, uri: Uri, mime: String?, signal: CancellationSignal, before: () -> Unit): () -> AssetFileDescriptor? = {
            before()
            try { files.openAssetFileDescriptor(uri, "r", signal) }
            catch (e: Exception) { if (!signal.isCanceled) Journal.note("player", "not opened: ${e.javaClass.simpleName}", mediaType(mime)); null }
        }
    }

    lateinit var player: Player
    private var media: MediaPlayer? = null
    /** Of the opening that counts: whatever an earlier one still has to say is about nothing. */
    private var turn = 0
    private var deaths = 0
    private var opening: Opening<AssetFileDescriptor>? = null
    private var asked: CancellationSignal? = null
    private val letting = LettingGo()

    init { room.surface.holder.addCallback(this) }

    override fun surfaceCreated(holder: SurfaceHolder) = open()
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) { letGo(); player.released() }

    fun close() { room.surface.holder.removeCallback(this); letGo() }

    private fun letGo() {
        turn++
        opening?.cancel(); opening = null
        asked?.cancel(); asked = null
        val had = media ?: return
        media = null
        had.setOnPreparedListener(null); had.setOnVideoSizeChangedListener(null); had.setOnSeekCompleteListener(null); had.setOnCompletionListener(null); had.setOnErrorListener(null); had.setOnInfoListener(null)
        // the surface is gone when surfaceDestroyed returns: nothing may be drawn on it after that, so this cannot wait for the other thread
        try { had.setDisplay(null) } catch (_: RuntimeException) { /* it has none any more */ }
        letting.go(had::release)
    }

    private fun open() {
        letGo()
        if (player.state.error != null) return
        val mine = turn
        val signal = CancellationSignal().also { asked = it }
        opening = Opening<AssetFileDescriptor>({ MAIN.post(it) }) { file -> if (file == null) player.failed(PlayerError.UNREADABLE) else prepare(file, mine) }
            .also { it.begin(handedOver(context.applicationContext.contentResolver, uri, mime, signal, letting.before())) }
    }

    private fun prepare(file: AssetFileDescriptor, mine: Int) {
        val media = MediaPlayer()
        this.media = media
        fun ifMine(what: () -> Unit) { if (turn == mine) what() }
        media.setOnPreparedListener { ifMine { player.prepared(about(it)) } }
        media.setOnVideoSizeChangedListener { _, width, height -> ifMine { room.shape(width, height) } }
        media.setOnSeekCompleteListener { ifMine { player.sought() } }
        media.setOnCompletionListener { ifMine { player.ended() } }
        media.setOnErrorListener { _, what, extra -> ifMine { failed(what, extra) }; true }
        // before it is prepared or after: failed is failed, and what comes later is of an earlier turn
        media.setOnInfoListener { _, what, extra -> ifMine { errorIn(what)?.let { Journal.note("player", "MediaPlayer info $what/$extra", mediaType(mime)); letGo(); player.failed(it) } }; true }
        try {
            file.use { media.setDataSource(it) }
            media.setAudioAttributes(FILM)
            media.setDisplay(room.surface.holder)
            media.prepareAsync()
        } catch (e: Exception) {
            Journal.note("player", "not prepared: ${e.javaClass.simpleName}", mediaType(mime))
            letGo()
            player.failed(PlayerError.ofMediaPlayer(0))          // it could be read, and nothing in it is known here
        }
    }

    /** Whether one can go to another place in it no public part of Android says. Where one cannot, the answer to a seek stays away, and [Player] waits for no more than four seconds. */
    private fun about(media: MediaPlayer): Media {
        val kinds = try { media.trackInfo.map { it.trackType } } catch (_: RuntimeException) { null }
        return Media(
            media.duration.toLong(), hasPicture = media.videoWidth > 0 || kinds == null || MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO in kinds,
            hasSound = kinds == null || MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO in kinds,
        )
    }

    private fun failed(what: Int, extra: Int) {
        Journal.note("player", "MediaPlayer error $what/$extra", mediaType(mime))
        letGo()
        if (what == SERVER_DIED && ++deaths < TRIES) {
            player.released()
            val mine = turn
            MAIN.postDelayed({ if (turn == mine) open() }, AGAIN_MS)          // unless the surface has gone, or has come back, meanwhile
        } else player.failed(PlayerError.ofMediaPlayer(extra))
    }

    // ---------------------------------------------------------------- Engine

    /** A MediaPlayer whose error is still on its way refuses everything; the error is what counts. */
    private fun tell(what: (MediaPlayer) -> Unit) { try { media?.let(what) } catch (e: IllegalStateException) { Journal.note("player", "refused", mediaType(mime)) } }

    override fun play() = tell { it.start() }
    override fun pause() = tell { it.pause() }
    /** Before Android 8 only to the last whole picture before that place. */
    override fun seek(to: Long, exact: Boolean) = tell { if (Build.VERSION.SDK_INT >= 26) it.seekTo(to, if (exact) MediaPlayer.SEEK_CLOSEST else MediaPlayer.SEEK_CLOSEST_SYNC) else it.seekTo(to.toInt()) }
    /** Since Android 8 Android does it. */
    override fun quiet(on: Boolean) { if (Build.VERSION.SDK_INT < 26) tell { val loud = if (on) .2f else 1f; it.setVolume(loud, loud) } }
    override val position: Long get() = try { media?.currentPosition?.toLong() ?: 0 } catch (_: IllegalStateException) { 0 }
}

private val MIME = Regex("(video|audio)/[\\w.+-]{1,40}")
