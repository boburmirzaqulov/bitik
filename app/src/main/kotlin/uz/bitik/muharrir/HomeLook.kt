package uz.bitik.muharrir

import android.content.Context
import java.io.File

/**
 * Which home page the launcher's screen has: the page's own, or, while the file [NATIVE] is there, the native one (PhoneHome.kt). Both show and change
 * what is in the one store, so nothing else depends on it. Nobody writes the file yet but the emulator tests (step 2.10 of docs/native-migration.md
 * turns it round and gives the user a way back). Not in the preferences: a folder of those that is not empty means that Bitik has run here (Install).
 */
internal object HomeLook {
    private const val NATIVE = "home.native"

    @JvmStatic
    fun isNative(context: Context): Boolean = File(context.noBackupFilesDir, NATIVE).exists()
}
