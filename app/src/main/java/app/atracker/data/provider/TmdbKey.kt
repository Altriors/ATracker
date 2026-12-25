package app.atracker.data.provider

/** The owner's own free TMDB key (Settings → Online catalogues). Movies cannot be searched without it. */
object TmdbKey {
    const val SETTING = "tmdb.key"
    @Volatile var value: String? = null
}
