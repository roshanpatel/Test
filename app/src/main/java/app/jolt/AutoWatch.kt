package app.jolt

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Closes the "just install another browser" loophole: every app that can open ordinary web
 * pages is watched, and so is any newly installed social or video app.
 */
object AutoWatch {
    /**
     * Real browsers: apps that can open any web page *and* show a sign of being a browser
     * (opening saved web pages, registering as a browser app, or handling web searches).
     * Some games and other apps include a little web viewer (for ads or sign-in) that answers
     * web links too; they don't count, and nor does anything labelled as a game.
     */
    fun browsers(context: Context): Set<String> {
        val browserSigns = handlers(context, Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://jolt/page.html"), "text/html")) +
            handlers(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)) +
            handlers(context, Intent(Intent.ACTION_WEB_SEARCH))
        return (webHandlers(context) intersect browserSigns).filterNot { isGame(context, it) }.toSet()
    }

    private fun webHandlers(context: Context): Set<String> =
        handlers(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE))

    private fun handlers(context: Context, intent: Intent): Set<String> {
        @Suppress("DEPRECATION")
        return context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
            .filter { it != context.packageName }
            .toSet()
    }

    fun isGame(context: Context, pkg: String): Boolean = try {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        @Suppress("DEPRECATION")
        info.category == ApplicationInfo.CATEGORY_GAME || (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /**
     * Adds any browser not yet watched, and un-watches apps an earlier version mistook for
     * browsers (they answer web links but show no sign of being one). Returns the ones added.
     */
    fun sync(context: Context, prefs: Prefs): Set<String> {
        if (!prefs.autoWatch) return emptySet()
        val real = browsers(context)
        // Before auto-added apps were recorded, any watched web-link app may have been ours.
        val ours = prefs.autoAdded ?: webHandlers(context)
        val mistaken = ours.filter { it in prefs.watched && it !in real }.toSet()
        if (mistaken.isNotEmpty()) prefs.watched = prefs.watched - mistaken
        val added = real - prefs.watched
        if (added.isNotEmpty()) prefs.watched = prefs.watched + added
        prefs.autoAdded = (ours - mistaken) + added
        return added
    }

    /** Watches [pkg] if it's a newly installed browser, social or video app. */
    fun onInstalled(context: Context, prefs: Prefs, pkg: String): Boolean {
        if (!prefs.autoWatch || pkg == context.packageName || pkg in prefs.watched) return false
        val info = try {
            context.packageManager.getApplicationInfo(pkg, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return false
        }
        if (isGame(context, pkg)) return false
        val social = info.category == ApplicationInfo.CATEGORY_SOCIAL || info.category == ApplicationInfo.CATEGORY_VIDEO
        if (!social && pkg !in browsers(context)) return false
        prefs.watched = prefs.watched + pkg
        prefs.autoAdded = (prefs.autoAdded ?: emptySet()) + pkg
        return true
    }

    fun label(context: Context, pkg: String): String = try {
        context.packageManager.getApplicationInfo(pkg, 0).loadLabel(context.packageManager).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }
}
