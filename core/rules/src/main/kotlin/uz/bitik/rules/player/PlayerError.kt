package uz.bitik.rules.player

import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

/** Why nothing is played. [video] and [sound]: what is said of it, as the dictionary has it. */
enum class PlayerError(private val video: String, private val sound: String) {
    /** The file is gone, or the permission to read it is. */
    UNREADABLE("Videoni öqib bölmadi: fayl öçirilgan yoki unga ruxsat tugagan bölişi mumkin.", "Audioni öqib bölmadi: fayl öçirilgan yoki unga ruxsat tugagan bölişi mumkin."),
    DAMAGED("Video buzilgan: uni ijro etib bölmaydi.", "Audio buzilgan: uni ijro etib bölmaydi."),
    /** The phone has no decoder for it, or does not say what is wrong. */
    UNPLAYABLE("Bu telefon bu videoni ijro eta olmadi. Boşqa ilova oça olişi mumkin.", "Bu telefon bu audioni ijro eta olmadi. Boşqa ilova oça olişi mumkin.");

    fun text(kind: MediaKind, lang: Lang): String = Words.t(if (kind == MediaKind.VIDEO) video else sound, lang)

    companion object {
        /** `MediaPlayer.MEDIA_ERROR_IO`, `_MALFORMED`: what Android's player says as the second number of an error. Mostly it says one of its own that means nothing, also for a damaged file. */
        private const val IO = -1004
        private const val MALFORMED = -1007

        fun ofMediaPlayer(extra: Int): PlayerError = when (extra) {
            IO -> UNREADABLE
            MALFORMED -> DAMAGED
            else -> UNPLAYABLE
        }
    }
}
