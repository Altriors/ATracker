package app.atracker.data

import app.atracker.data.provider.ApiHttp
import app.atracker.data.provider.RateLimiter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A newer build published on GitHub. [notes] is the release text ("Build N … What's new: …"). */
data class UpdateInfo(val build: Int, val notes: String, val downloadUrl: String)

/**
 * Looks at the rolling "latest" GitHub release. Builds are numbered by CI (versionCode = run number), and the
 * release notes start with "Build N". The APK is signed with the same key every time, so installing the download
 * over the current app is a normal update and keeps all data.
 */
class UpdateChecker(
    private val http: ApiHttp = ApiHttp(RateLimiter(1000)),
    private val url: String = "https://api.github.com/repos/Altriors/ATracker/releases/tags/latest"
) {
    suspend fun check(currentBuild: Int): UpdateInfo? {
        val root = Json.parseToJsonElement(http.get(url)) as? JsonObject ?: return null
        return parse(root["body"]?.jsonPrimitive?.content.orEmpty(), currentBuild)
    }

    companion object {
        const val DOWNLOAD_URL = "https://github.com/Altriors/ATracker/releases/download/latest/ATracker.apk"
        fun parse(notes: String, currentBuild: Int): UpdateInfo? {
            val build = Regex("""Build\s+(\d+)""").find(notes)?.groupValues?.get(1)?.toIntOrNull() ?: return null
            return if (build > currentBuild) UpdateInfo(build, notes, DOWNLOAD_URL) else null
        }
    }
}
