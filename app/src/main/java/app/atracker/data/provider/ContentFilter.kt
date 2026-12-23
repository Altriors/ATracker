package app.atracker.data.provider

/**
 * Process-wide switch for adult (18+) catalogue results. ATracker is a private, offline app, so the owner decides;
 * it is on by default and can be turned off in Settings → Online catalogues. Providers read it on every request.
 */
object ContentFilter {
    const val KEY = "adult.enabled"
    @Volatile var allowAdult: Boolean = true
    fun fromSetting(v: String?) = v != "off"
}
