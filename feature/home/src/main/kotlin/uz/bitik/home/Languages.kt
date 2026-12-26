package uz.bitik.home

import uz.bitik.design.components.LanguageChoice
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikSvg
import uz.bitik.i18n.Lang

/** The five, in the order of [Lang]. */
internal val LANGUAGES = Lang.entries.map { LanguageChoice(it.label, it.flag, it.tag) }

/** The web's `LANGS`: one flag for both ways to write Uzbek. */
internal val Lang.flag: BitikSvg get() = when (this) { Lang.UZ, Lang.UZC -> BitikFlags.Uz; Lang.KAA -> BitikFlags.Kk; Lang.RU -> BitikFlags.Ru; Lang.EN -> BitikFlags.Gb }
