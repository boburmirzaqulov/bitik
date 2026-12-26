package uz.bitik.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Every database version that ever shipped can be opened by this one, with its data.
 *
 * The schemas in core/data/schemas are what Room wrote when each version was built. For every version a database is made
 * from its schema file alone (not from today's classes), filled, and then opened by today's code: Room runs the
 * migrations and compares the result with the schema it expects, table by table. A version without a migration, a
 * migration that forgets a column, or a schema file changed after the fact fails here.
 *
 * When VERSION is raised: add its fingerprint to [shipped], add a case to [fill] with rows as that version wrote them, and to [check] what must be left.
 */
class MigrationTest {
    @get:Rule val folder = TemporaryFolder()

    private val schemas = File(checkNotNull(System.getProperty("bitik.schemas")) { "bitik.schemas is set by build.gradle.kts" }, BitikDatabase::class.java.name)

    private fun database(version: Int) = JsonText.fields(File(schemas, "$version.json").readText())!!.getValue("database").let { JsonText.fields(it)!! }

    /** The statements that made a database of this version, as recorded then. */
    private fun statements(version: Int): List<String> {
        val db = database(version)
        assertEquals(version, JsonText.int(db["version"]))
        val out = ArrayList<String>()
        for (raw in JsonText.items(db.getValue("entities"))!!) {
            val entity = JsonText.fields(raw)!!
            val table = JsonText.string(entity["tableName"])!!
            fun sql(from: Map<String, String>) { out += JsonText.string(from["createSql"])!!.replace("\${TABLE_NAME}", table) }
            sql(entity)
            for (index in JsonText.items(entity["indices"] ?: "[]")!!) sql(JsonText.fields(index)!!)
        }
        assertTrue(out.size >= 6, "the schema file was not understood")
        return out + JsonText.items(db.getValue("setupQueries"))!!.map { JsonText.string(it)!! } + "PRAGMA user_version = $version"
    }

    /**
     * Room's fingerprint of every schema that shipped. Its schema file alone cannot tell that a table was changed without
     * raising VERSION: the build writes the file again, and the app then refuses to open the users' databases. A line
     * here is changed only while its version has not been released yet.
     */
    private val shipped = mapOf(1 to "817e947d9afa2ef639cff1b41ad1c332")

    private fun fill(version: Int, c: SQLiteConnection) {
        when (version) {
            1 -> {
                c.execSQL("""INSERT INTO favourite (ord, favId, uri, name, nameFold, title, titleFold, ext, copied, json) VALUES (0, 'f1', 'content://a', 'n.pdf', 'n.pdf', 'Nom', 'nom', 'pdf', 1, '{"id":"f1","uri":"content://a","name":"n.pdf","copied":true,"title":"Nom","kelajak":[1]}')""")
                c.execSQL("INSERT INTO web_value (`key`, text, quoted) VALUES ('bitik.fav.v1', NULL, 0), ('bitik.lang', 'kaa', 0)")
            }
            else -> error("version $version: say here what its data looked like")
        }
    }

    private fun check(db: BitikDatabase) {
        val store = MirrorStore({ db }, { 0 }) { place, e -> throw AssertionError(place, e) }
        assertEquals("""[{"id":"f1","uri":"content://a","name":"n.pdf","copied":true,"title":"Nom","kelajak":[1]}]""", store.text(WebKeys.FAVOURITES))
        assertEquals("kaa", store.text("bitik.lang"))
        assertEquals("Nom", db.mirror().favourites().single().title)
    }

    @Test fun `a schema file is there for every version, and none for a later one`() {
        assertEquals((1..BitikDatabase.VERSION).map { "$it.json" }.toSet(), assertNotNull(schemas.list()).toSet())
        assertEquals((1 until BitikDatabase.VERSION).map { it to it + 1 }, BitikDatabase.MIGRATIONS.map { it.startVersion to it.endVersion })
    }

    @Test fun `no version was changed after the fact`() {
        assertEquals(shipped, (1..BitikDatabase.VERSION).associateWith { JsonText.string(database(it)["identityHash"]) })
    }

    @Test fun `what tells a foreign file from ours is what the schema says`() {
        val db = database(BitikDatabase.VERSION)
        assertEquals(BitikDatabase.IDENTITY, JsonText.string(db["identityHash"]))
        assertEquals(BitikDatabase.TABLES, JsonText.items(db.getValue("entities"))!!.map { JsonText.fields(it)!! }.associate { e ->
            JsonText.string(e["tableName"])!! to JsonText.items(e.getValue("fields"))!!.map { JsonText.string(JsonText.fields(it)!!["columnName"])!! }.toSet()
        })
    }

    @Test fun `every version opens with today's code and keeps its data`() {
        for (version in 1..BitikDatabase.VERSION) {
            val file = File(folder.root, "v$version.db")
            BundledSQLiteDriver().open(file.path).run {
                try { statements(version).forEach { execSQL(it) }; fill(version, this) } finally { close() }
            }
            val db = testDatabase(file)
            try { check(db) } finally { db.close() }
        }
    }
}
