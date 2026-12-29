package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URI

/** The addresses that a page, and any document opened in it, may ask the app for. */
class RouteTest {
    private open class Told : Route.Shelf<String> {
        override fun asset(name: String) = "asset $name"
        override fun thumb(id: String) = "thumb $id"
        override fun file(token: String) = "file $token"
        override fun photo(token: String) = "photo $token"
        override fun missing() = "missing"
    }
    private val token = "0123456789abcdef"
    private val id = "0123456789abcdef01234567"
    private fun of(path: String?) = Route.serve(path, Told())
    /** As the WebView has it: the address, then its decoded path. */
    private fun at(address: String) = of(URI("https://appassets.androidplatform.net$address").path)

    @Test fun `what the app gives out leads to what it stands for`() {
        assertEquals("file $token", of("/__file/$token"))
        assertEquals("photo $token", of("/__file/$token/photo"))
        assertEquals("thumb $id", of("/__thumb/$id"))
        assertEquals("asset pdfjs/pdf.mjs", of("/pdfjs/pdf.mjs"))
        for (home in listOf("/", "", null)) assertEquals("asset index.html", of(home))
        assertEquals("a query is no part of the path", "photo $token", at("/__file/$token/photo?x=/photo#y"))
        assertEquals("nor does an escape make another file of it", "file $token", at("/__file/%30123456789abcdef"))
    }

    @Test fun `what only resembles it is missing, and ends nothing`() {
        val long = "a".repeat(2_000_000)
        for (path in listOf("/__file/photo", "/__file//photo", "/__file/", "/__file", "/__file/photo/photo", "/__file/$token/photo/photo", "/__file/$token/", "/__file/$token//photo", "/__file//$token/photo",
            "/__file/$token/photo/", "/__file/$token/Photo", "/__file/${token}0", "/__file/${token.dropLast(1)}", "/__file/${token.uppercase()}", "/__file/../$token", "/__file/../index.html", "/__file/$token/../photo",
            "/__file/$token\n", "/__file/$token/photo\n", "/__file/$token\u0000", "/__file/$long", "/__file/$long/photo", "/__thumb/", "/__thumb", "/__thumb/$token", "/__thumb/../$id", "/__thumb/$id/photo", "/__thumb/$long", "/__"))
            assertEquals(path.take(60), "missing", of(path))
        for (address in listOf("/__file/%2e%2e/photo", "/__file/%70hoto", "/__file/$token%2Fphoto%2Fphoto", "/%5f_file/photo", "/__file/$token%00/photo")) assertEquals(address, "missing", at(address))
    }

    @Test fun `any other path is the name of an asset, whether there is one or not`() {
        assertEquals("asset ../databases/x", of("/../databases/x"))          // assets/ has nothing above it, Android says so
        assertEquals("asset /index.html", of("//index.html"))
        assertEquals("asset x", of("x"))
    }

    @Test fun `nothing that is thrown while it is served reaches the WebView`() {
        for (thrown in listOf(StringIndexOutOfBoundsException("8, 7"), SecurityException("no grant"), OutOfMemoryError(), StackOverflowError(), NoClassDefFoundError("x"))) {
            val broken = object : Told() {
                override fun asset(name: String) = throw thrown
                override fun thumb(id: String) = throw thrown
                override fun file(token: String) = throw thrown
                override fun photo(token: String) = throw thrown
            }
            for (path in listOf("/", "/index.html", "/__thumb/$id", "/__file/$token", "/__file/$token/photo")) assertEquals("missing", Route.serve(path, broken))
        }
    }
}
