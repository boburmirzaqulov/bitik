package uz.bitik.muharrir

import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.webkit.WebView

/** What Diagnostika says about the app and the phone, for the page (Bridge.diagInfo) and for the native sheet: the same words from one place. */
internal class PhoneFacts(context: Context) {
    /** null: the phone does not say. */
    @JvmField val version: String?
    @JvmField val code: Long
    @JvmField val android: String = Build.VERSION.RELEASE
    @JvmField val sdk: Int = Build.VERSION.SDK_INT
    @JvmField val maker: String = Build.MANUFACTURER
    @JvmField val model: String = Build.MODEL
    @JvmField val webView: String?
    @JvmField val webViewVersion: String?
    /** The phone's first language. Not Locale.getDefault(): that is the first one the app has resources in, and a phone set to Karakalpak and Russian would be a Russian one. */
    @JvmField val locale: String = LocaleList.getDefault()[0].toLanguageTag()

    init {
        val own = try { context.packageManager.getPackageInfo(context.packageName, 0) } catch (e: Exception) { Journal.log("diagInfo.app", e); null }
        version = own?.versionName
        @Suppress("DEPRECATION")
        code = if (own == null) 0 else if (Build.VERSION.SDK_INT >= 28) own.longVersionCode else own.versionCode.toLong()
        val web = if (Build.VERSION.SDK_INT >= 26) WebView.getCurrentWebViewPackage() else null
        webView = web?.packageName
        webViewVersion = web?.versionName
    }
}
