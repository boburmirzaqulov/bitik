package uz.bitik.muharrir

import android.content.SharedPreferences
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Who is new here: that decides the language on a phone in Uzbek Cyrillic, and who is asked for one. Nobody who had Bitik before may be taken for new. */
class InstallTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var data: File
    private val noBackup get() = File(data, "no_backup").apply { mkdirs() }
    private val kept = HashMap<String, Boolean>()
    private var diskIsFull = false

    @Before fun open() { data = File(folder.root, "data").apply { mkdirs() } }

    private fun <T> stand(of: Class<T>, answer: (String, List<Any?>, T) -> Any?): T { var me: T? = null; me = of.cast(Proxy.newProxyInstance(of.classLoader, arrayOf(of)) { _, m, a -> answer(m.name, a.orEmpty().toList(), me!!) }); return me!! }
    private fun prefs(): SharedPreferences = stand(SharedPreferences::class.java) { name, a, _ -> when (name) {
        "getBoolean" -> kept[a[0]] ?: a[1]
        "edit" -> { val new = HashMap<String, Boolean>(); stand(SharedPreferences.Editor::class.java) { what, b, me -> when (what) { "putBoolean" -> { new[b[0] as String] = b[1] as Boolean; me }; "commit" -> { if (!diskIsFull) kept += new; !diskIsFull }; else -> error(what) } } }
        else -> error(name)
    } }
    private fun look(version: Int = 44) = Install.look(prefs(), data, noBackup, version)
    private fun put(name: String) = File(data, name).run { parentFile!!.mkdirs(); writeText("x") }
    /** What a first start leaves behind. */
    private fun run() = listOf("app_webview/Default/x", "databases/bitik.db", "files/bitik.db.copy", "shared_prefs/bitik.xml").forEach(::put)

    @Test fun `new is new at every later start, and is asked until there is an answer`() {
        File(data, "cache").mkdirs(); File(data, "code_cache").mkdirs(); File(data, "databases").mkdirs(); put("files/profileinstaller_profileWrittenFor_lastUpdateTime.dat")          // Android's, before the first start
        look().let { assertTrue(it.isNew && it.isFirstStart && it.asks) }
        run(); look().let { assertTrue(it.isNew && it.asks); assertFalse(it.isFirstStart) }
        look().answered(); look().let { assertTrue(it.isNew); assertFalse(it.asks) }
    }

    @Test fun `after an update nobody is asked, whether the question was ever shown or not`() {
        look(); run(); look(45).let { assertTrue("the letters stay", it.isNew); assertFalse(it.asks) }
        assertTrue("the version that was installed", look().asks)
        kept.clear(); data.deleteRecursively(); data.mkdirs(); look(0).let { assertTrue(it.isNew); assertFalse("a version that is not known", it.asks) }
    }

    @Test fun `whoever had Bitik is not new, whatever is left of it`() {
        for (name in listOf("app_webview/Default/x", "app_webview/Cookies", "app_hws_webview/x", "databases/bitik.db", "shared_prefs/bitik.xml", "files/fav/a1/x.pdf", "files/bitik.db.copy")) {
            data.deleteRecursively(); data.mkdirs(); kept.clear(); put(name)
            repeat(2) { look().let { assertFalse(name, it.isNew || it.isFirstStart || it.asks) } }
            assertEquals(name, emptyMap<String, Boolean>(), kept); assertEquals(name, emptyList<String>(), noBackup.list()!!.toList())
        }
    }

    @Test fun `what cannot be told or kept is not new, and stays so`() {
        assertTrue(Install.ranBefore(File(data, "none")))
        put("databases"); assertTrue("a folder that cannot be read", Install.ranBefore(data)); File(data, "databases").delete()
        diskIsFull = true; look().let { assertFalse(it.isNew || it.asks) }; run(); diskIsFull = false; look().let { assertFalse(it.isNew || it.asks) }
    }

    @Test fun `killed between the two notes the next start decides the same`() {
        File(noBackup, "ask.language").writeText(""); look().let { assertTrue(it.isNew && it.asks && it.isFirstStart) }
        kept.clear(); look(45).let { assertTrue("and an update in between is a new installation still", it.isNew && it.asks) }
    }

    @Test fun `from a backup nobody is asked, and a new user keeps the letters`() {
        look(); run(); noBackup.deleteRecursively()
        look().let { assertTrue(it.isNew); assertFalse(it.asks || it.isFirstStart) }
    }
}
