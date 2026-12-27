package app.offlinefit.core

/** The language on screen. Texts are written as pairs, so a missing translation cannot compile. */
object Lang {
    @Volatile var arabic = false
}

fun t(en: String, ar: String) = if (Lang.arabic) ar else en
