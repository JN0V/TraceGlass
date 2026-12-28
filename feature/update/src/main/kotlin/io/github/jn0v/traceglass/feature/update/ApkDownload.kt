package io.github.jn0v.traceglass.feature.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

private const val LATEST_APK_URL =
    "https://github.com/JN0V/TraceGlass/releases/latest/download/TraceGlass.apk"

/**
 * Opens the latest APK's address in the browser, which downloads it; Android then asks whether
 * to install it. The app itself downloads and installs nothing.
 */
fun openApkDownload(context: Context) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(LATEST_APK_URL))
    // The selector asks for an app that opens any web address: without it, GitHub's own app,
    // where installed, takes the link and shows a page instead of downloading the file.
    val inBrowser = Intent(view).apply {
        selector = Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null))
            .addCategory(Intent.CATEGORY_BROWSABLE)
    }
    if (!context.tryStart(inBrowser) && !context.tryStart(view)) {
        Toast.makeText(context, R.string.update_no_browser, Toast.LENGTH_LONG).show()
    }
}

private fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}
