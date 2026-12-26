package uz.bitik.muharrir

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one address the app itself leads to is written in both Settings pages until the web one goes: a new policy must not reach only one of them. */
class PrivacyPolicyTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private fun only(file: String, what: String) = Regex(what).findAll(root.resolve(file).readText()).map { it.groupValues[1] }.toList().also { assertEquals("$what in $file", 1, it.size) }.single()

    @Test fun `both Settings pages lead to the same policy`() = assertEquals(
        only("web/index.html", """id="privRow" href="(https://[^"]+)""""),
        only("app/src/main/kotlin/uz/bitik/muharrir/PhoneHome.kt", """PRIVACY = "(https://[^"]+)""""),
    )
}
