package app.atracker

import android.app.Application
import app.atracker.data.CatalogueRepository
import app.atracker.data.FranchiseRepository
import app.atracker.data.LibraryRepository
import app.atracker.data.MediaRepository
import app.atracker.data.db.AppDatabase
import app.atracker.data.mal.TokenStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class ATrackerApp : Application() {
    val tokenStore by lazy { TokenStore(this) }
    /** Set by MainActivity when MyAnimeList redirects back to atracker://mal-auth. */
    val pendingMalRedirect = MutableStateFlow<android.net.Uri?>(null)
    val database by lazy { AppDatabase.get(this) }
    val mediaRepository by lazy { MediaRepository(database) }
    val libraryRepository by lazy { LibraryRepository(database) }
    val franchiseRepository by lazy { FranchiseRepository(database) }
    override fun onCreate() {
        super.onCreate()
        // Keep the adult-content switch in sync with the stored setting.
        kotlinx.coroutines.MainScope().launch {
            database.settingDao().observe(app.atracker.data.provider.ContentFilter.KEY).collect {
                app.atracker.data.provider.ContentFilter.allowAdult = app.atracker.data.provider.ContentFilter.fromSetting(it)
            }
        }
        kotlinx.coroutines.MainScope().launch {
            database.settingDao().observe(app.atracker.data.provider.TmdbKey.SETTING).collect { app.atracker.data.provider.TmdbKey.value = it }
        }
    }
    val catalogueRepository by lazy {
        CatalogueRepository(database, mediaRepository, CatalogueRepository.defaultProviders())
    }
}
