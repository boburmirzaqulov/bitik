package uz.bitik.rules.player

/** What the file says it is. Whether there is a picture to look at is only known once it is prepared: [Media.hasPicture]. */
enum class MediaKind { VIDEO, SOUND }

/**
 * What plays a file: today the phone's own MediaPlayer, and behind this so that another could take its place. Times are in milliseconds.
 * It is told nothing before it has said [Player.prepared], and nothing more after [Player.failed] or [Player.released].
 */
interface Engine {
    fun play()
    fun pause()
    /** [Player.sought] is the answer, once for every call; another place is not asked for before it has come. [exact]: this very place; otherwise the nearest one that is quick to show, for a finger that is still moving. */
    fun seek(to: Long, exact: Boolean)
    /** Another app speaks for a moment and this one goes on under it. Since Android 8 the system does it by itself. */
    fun quiet(on: Boolean)
    val position: Long
    /** How far it has read ahead; null: it does not say, and nothing is drawn. */
    val buffered: Long? get() = null
}

/** What is known of a file once it is prepared. [length] 0: unknown. [hasSound] false: nobody else's music is stopped for it. */
data class Media(val length: Long, val canSeek: Boolean = true, val hasPicture: Boolean, val hasSound: Boolean = true)

/**
 * Where to begin, and whether to play at once: what outlives the activity when it is made again, and (step 4.8) what is known of a file from the last time.
 *
 * @param length of the file in which that place was; 0: it had not been prepared yet. With another length it is another file under the same name: [beginAt]
 */
data class Kept(val position: Long = 0, val isOn: Boolean = true, val length: Long = 0)

/** What Android says about the sound that was asked for. */
enum class SoundChange {
    /** Another app has it for good: music was started there. */
    LOST,
    /** For a while: a call, an alarm. */
    AWAY,
    /** For a moment, and going on quietly is enough ("duck"): a word of the navigation. */
    QUIET,
    /** It is ours again. */
    BACK,
}

enum class PlayerStatus { PREPARING, PLAYING, PAUSED, ENDED, FAILED }

/**
 * What the screen shows.
 *
 * @param position where it is, or where the finger holds the slider, or where it is on its way to
 * @param length 0: unknown
 * @param hasPicture false: a sound, or a video file without a picture; it has a surface of its own, and its buttons stay
 * @param hides the buttons are to go [HIDE_MS] after the last of [calls]; then [Player.rest]
 * @param calls how often the buttons were asked for or used: each time they stay as long again
 * @param isLate the engine is on its way to another place
 * @param isBusy somebody wanted it to play and Android did not give it the sound: a call is going on. Said until something else is done
 * @param moves somebody has to look at the engine every [TICK_MS]: [Player.tick]. Not in the background, where a video that will play on stands still
 */
data class PlayerState(
    val status: PlayerStatus = PlayerStatus.PREPARING, val position: Long = 0, val length: Long = 0, val buffered: Long? = null, val canSeek: Boolean = false, val hasPicture: Boolean = true,
    val isDragged: Boolean = false, val hasControls: Boolean = true, val hides: Boolean = false, val calls: Int = 0, val isLate: Boolean = false, val isBusy: Boolean = false, val moves: Boolean = false,
    val error: PlayerError? = null,
)

/** The page counter of a document stays 2.5 s; here there is more to read and to aim at. As long as MediaController had it. */
const val HIDE_MS = 3500L
const val TICK_MS = 250L
/** What one tap on "10 seconds" is, and one press of an arrow. */
const val SKIP_MS = 10_000L

/**
 * A player: what the person, the phone and the engine do to it, and what comes of that. There is no Android in it, so every order can be tried (PlayerTest). On the main thread only.
 *
 * The rule: whether it plays is never a thing that is switched, but what follows from what is true ([settle]): somebody wants it to, the file is prepared, the screen is in front, no finger
 * is on the slider, and the sound is ours. So the order in which these come does not matter. (PlayerActivity noted while pausing whether the video was playing: left before the file was
 * prepared, it was not yet, and never began.)
 *
 * It begins in the background: [front].
 */
class Player(kind: MediaKind, private val engine: Engine, private val phone: Phone, begin: Kept = Kept()) {
    interface Phone {
        fun show(state: PlayerState)
        /** Asks Android for the sound. false: not now, a call is going on. What Android then says goes to [sound], but only for the last time that was asked. */
        fun takeSound(): Boolean
        fun leaveSound()
    }

    private enum class Phase { PREPARING, READY, FAILED }
    private data class Goal(val to: Long, val exact: Boolean)

    private var phase = Phase.PREPARING
    private var media = Media(0, canSeek = false, hasPicture = kind == MediaKind.VIDEO)
    private var error: PlayerError? = null
    /** Somebody wants it to play. It may be waiting for something all the same. */
    private var isOn = begin.isOn
    private var isInFront = false
    private var hasReader = false
    private var hasSound = false
    private var isAway = false
    private var isQuiet = false
    private var isRunning = false
    private var isBusy = false

    private var position = begin.position.coerceAtLeast(0)
    private var keptOf = begin.length
    private var buffered: Long? = null
    private var isDragged = false
    private var isAtEnd = false
    /** Where the engine is on its way to, and where it has to go after that: of all the places under a moving finger only the last one. */
    private var goal: Goal? = null
    private var next: Goal? = null
    private var waited = 0
    /** Answers that did not come in time and may still come, and whether one came meanwhile: they are not about the place where it is sent now. */
    private var owed = 0
    private var isAnswered = false

    private var hasControls = true
    private var calls = 0

    var state = seen()
        private set

    /** For the activity that takes the place of this one. */
    val kept: Kept get() = Kept(position, isOn, keptOf)

    // ---------------------------------------------------------------- the engine speaks

    /** Also a second time, after [released]: it goes on where it was. */
    fun prepared(media: Media) {
        if (phase != Phase.PREPARING) return
        phase = Phase.READY
        this.media = media.copy(length = media.length.coerceAtLeast(0))
        position = if (canSeek) within(beginAt(position, keptOf, media.length)) else 0
        keptOf = this.media.length
        if (isEnd(position)) isOn = false
        if (position > 0) go(position, exact = true)
        settle()
    }

    /** The engine has let go of the file, for the phone wants its decoder back or its surface is gone. It will be prepared again. */
    fun released() {
        if (phase != Phase.READY) return
        phase = Phase.PREPARING
        forget()
        settle()
    }

    /** It has come to the end by itself and stands still, without having been told to. If it was sent elsewhere meanwhile, this is about the place where it was before: from the new one it plays on. */
    fun ended() {
        if (phase != Phase.READY) return
        isRunning = false
        if (goal == null && !isDragged) {
            isAtEnd = true; isOn = false
            if (media.length > 0) position = media.length
        }
        settle()
    }

    fun sought() {
        if (owed > 0) { owed--; isAnswered = true } else arrived()
    }

    private fun arrived() {
        if (goal == null) return
        val then = next
        goal = null; next = null; waited = 0
        if (then != null) go(then.to, then.exact)
        settle()
    }

    fun failed(error: PlayerError) {
        if (phase == Phase.FAILED) return
        phase = Phase.FAILED
        this.error = error
        isOn = false
        forget()
        settle()
    }

    /** Where it is by now: every [TICK_MS] while the state [moves][PlayerState.moves]. */
    fun tick() {
        if (phase != Phase.READY) return
        // an engine that never says that it has arrived would never be sent anywhere again
        if (goal != null && ++waited >= LATE_TICKS) { if (!isAnswered) owed++; arrived() }
        if (goal == null && !isDragged && !isAtEnd) position = within(engine.position)
        buffered = engine.buffered
        settle()
    }

    // ---------------------------------------------------------------- a person

    fun toggle() = if (state.status == PlayerStatus.PLAYING || phase == Phase.PREPARING && isOn) pause() else play()

    /** At the end: from the beginning. While another app has the sound: it is asked for again, for this person wants it now. */
    fun play() {
        if (phase == Phase.FAILED) return
        if (isAway) leaveSound()
        isBusy = false
        if (isAtEnd) { isAtEnd = false; position = 0; if (canSeek) go(0, exact = true) }
        isOn = true
        touch()
    }

    fun pause() { isOn = false; isBusy = false; touch() }

    fun back() = skip(-SKIP_MS)
    fun ahead() = skip(SKIP_MS)

    /** From where it is on its way to, not from where it still is: three quick taps are thirty seconds. */
    private fun skip(by: Long) { if (canSeek && !isDragged) goTo(position + by) else touch() }

    /** The slider is held there. Nothing plays under the finger, the picture follows it, and letting go lets it play on. */
    fun drag(to: Long) {
        if (!canSeek) return
        isDragged = true
        stop()
        go(within(to), exact = false)
        touch()
    }

    /** The finger is gone, or was taken away from the slider by something else. */
    fun drop() {
        if (!isDragged) return
        isDragged = false
        goTo(position)
    }

    /** A tap beside the buttons. Paused it puts them away too, for whoever wants to see the picture, and nothing but another one brings them back. */
    fun tapped() { if (hasControls && canPutAway) { hasControls = false; settle() } else touch() }

    /** A key that only goes from one button to the next. */
    fun used() = touch()

    /** Nothing was touched for [HIDE_MS]. */
    fun rest() { if (canHide) { hasControls = false; settle() } }

    // ---------------------------------------------------------------- the phone

    /** Whether the screen can be seen. Left while it plays or is about to, it plays on when it is back; there is no playing in the background. */
    fun front(isInFront: Boolean) {
        if (isInFront == this.isInFront) return
        this.isInFront = isInFront
        isBusy = false
        if (!isInFront) drop()          // no finger comes back to the slider
        touch()          // and the buttons are there when it is back
    }

    fun sound(change: SoundChange) {
        if (!hasSound) return          // of an app that has given it back already
        when (change) {
            SoundChange.LOST -> isOn = false
            SoundChange.AWAY -> { isAway = true; quiet(false) }
            SoundChange.QUIET -> quiet(true)
            SoundChange.BACK -> { isAway = false; quiet(false) }
        }
        settle()
    }

    /** The headphones are gone: nothing goes on aloud, not after a call or in front again either, until somebody wants it. */
    fun unplugged() {
        if (!media.hasSound) return
        isOn = false
        settle()
    }

    /** A screen reader is on: buttons that go away cannot be found by it. */
    fun reader(isOn: Boolean) { hasReader = isOn; settle() }

    // ---------------------------------------------------------------- what follows

    private val canSeek get() = phase == Phase.READY && media.canSeek && media.length > 0
    private fun within(at: Long) = if (media.length > 0) at.coerceIn(0, media.length) else at.coerceAtLeast(0)
    private fun isEnd(at: Long) = media.length > 0 && at >= media.length
    /** By a tap; by themselves ([canHide]) only while it plays. */
    private val canPutAway get() = phase == Phase.READY && media.hasPicture && !isDragged && !hasReader
    private val canHide get() = canPutAway && status() == PlayerStatus.PLAYING

    /** Sent to the very end it has ended, playing or not: what an engine says of that itself differs. */
    private fun goTo(at: Long) {
        val to = within(at)
        if (isEnd(to)) isOn = false
        go(to, exact = true)
        touch()
    }

    private fun go(to: Long, exact: Boolean) {
        position = to
        if (!isDragged) isAtEnd = isEnd(to)
        val there = Goal(to, exact)
        if (goal != null) { next = there; return }
        goal = there; waited = 0; isAnswered = false
        engine.seek(to, exact)
    }

    /** The engine has no file any more: it is not to be told to pause. */
    private fun forget() { isRunning = false; isQuiet = false; isDragged = false; goal = null; next = null; waited = 0; owed = 0; buffered = null; isBusy = false }

    private fun quiet(on: Boolean) { if (on != isQuiet) { isQuiet = on; engine.quiet(on) } }

    private fun leaveSound() {
        if (!hasSound) return
        stop()
        quiet(false)
        hasSound = false; isAway = false
        phone.leaveSound()
    }

    private fun stop() { if (isRunning) { isRunning = false; engine.pause() } }

    private fun touch() { hasControls = true; calls++; settle() }

    /** The sound is asked for only when everything else is there, and given back as soon as something is not. Refused, it is paused, and says why: a call that ends does not start a video. */
    private fun settle() {
        val isDue = phase == Phase.READY && isOn && isInFront
        if (!isDue) { stop(); leaveSound() }
        else if (media.hasSound && !hasSound) { if (phone.takeSound()) hasSound = true else { isOn = false; isBusy = true } }
        val runs = isDue && isOn && !isAway && !isDragged
        if (runs && !isRunning) { isRunning = true; engine.play() } else if (!runs) stop()
        // whatever stops it by itself (the end, a call, the headphones), somebody will want them now
        if (!canPutAway || state.status == PlayerStatus.PLAYING && status() != PlayerStatus.PLAYING) hasControls = true
        val now = seen()
        if (now != state) { state = now; phone.show(now) }
    }

    private fun status() = when {
        phase == Phase.FAILED -> PlayerStatus.FAILED
        phase == Phase.PREPARING -> PlayerStatus.PREPARING
        isOn && !isAway -> PlayerStatus.PLAYING
        isAtEnd -> PlayerStatus.ENDED
        else -> PlayerStatus.PAUSED
    }

    private fun seen() = PlayerState(status(), position, media.length, buffered, canSeek, media.hasPicture, isDragged, hasControls, hides = hasControls && canHide, calls, isLate = goal != null, isBusy, moves = isRunning || goal != null, error)

    private companion object {
        /** Four seconds. */
        const val LATE_TICKS = 16
    }
}
