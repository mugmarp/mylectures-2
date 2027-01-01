package com.lectures.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.lectures.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Manages checking for remote application releases and directing users to
 * the official HTTPS release or store page via [Intent.ACTION_VIEW].
 */
object InAppUpdateManager {

    private const val TAG = "InAppUpdateManager"

    // Primary endpoint: raw version.json from project repo
    const val DEFAULT_VERSION_METADATA_URL =
        "https://raw.githubusercontent.com/mugmarp/mylectures-2/main/version.json"

    // Secondary fallback: GitHub Releases Latest API
    const val GITHUB_RELEASES_API_URL =
        "https://api.github.com/repos/mugmarp/mylectures-2/releases/latest"

    const val FALLBACK_RELEASES_WEB_URL =
        "https://github.com/mugmarp/mylectures-2/releases/latest"

    // In-memory cache to prevent exhausting GitHub unauthenticated 60 req/hr rate limit
    @Volatile
    private var cachedUpdateInfo: Pair<Long, AppUpdateInfo?>? = null
    private const val CACHE_TTL_MS = 15 * 60 * 1000L // 15 minutes

    internal const val MAX_UPDATE_JSON_BYTES = 64L * 1024L
    internal const val MAX_GITHUB_RELEASE_BYTES = 512L * 1024L
    private const val MAX_REDIRECTS = 5
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * Validates that a remote update or metadata URL strictly uses HTTPS with a non-blank host
     * and no embedded userinfo (username/password) to prevent URL spoofing or parser mismatches.
     */
    fun isSecureHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        if (trimmed.length <= 8 || trimmed[8] == '/' || trimmed.contains('\\')) return false
        val parsed = trimmed.toHttpUrlOrNull() ?: return false
        return parsed.scheme.equals("https", ignoreCase = true) &&
            parsed.host.isNotBlank() &&
            parsed.username.isEmpty() &&
            parsed.password.isEmpty()
    }

    internal fun clearCacheForTest() {
        cachedUpdateInfo = null
    }

    /**
     * Checks if a new app version is available.
     * Compares remote version against local BuildConfig.
     */
    suspend fun checkForUpdate(
        context: Context,
        customUrl: String? = null,
        forceRefresh: Boolean = false
    ): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        purgeStaleUpdateFiles(context)

        val now = System.currentTimeMillis()
        if (!forceRefresh && customUrl == null) {
            cachedUpdateInfo?.let { (timestamp, info) ->
                if (now - timestamp < CACHE_TTL_MS) {
                    Log.d(TAG, "Using cached update check result")
                    val isNewer = info?.let { isNewerRelease(it) } ?: false
                    return@withContext Result.success(if (isNewer) info else null)
                }
            }
        }

        try {
            val urlToFetch = customUrl ?: DEFAULT_VERSION_METADATA_URL
            val versionJsonResult = fetchFromVersionJson(urlToFetch)
            var updateInfo = versionJsonResult.getOrNull()

            // Fallback to GitHub Releases API if version.json returned nothing or failed,
            // or on manual refresh when version.json is not newer than the installed build.
            val primaryIsNewer = updateInfo?.let { isNewerRelease(it) } ?: false
            if (updateInfo == null) {
                val ghResult = fetchFromGitHubReleases()
                if (ghResult.isSuccess) {
                    updateInfo = ghResult.getOrNull()
                } else if (versionJsonResult.isFailure) {
                    val primaryException = versionJsonResult.exceptionOrNull() ?: ghResult.exceptionOrNull()
                    return@withContext Result.failure(
                        primaryException ?: IllegalStateException("Unable to connect to update servers")
                    )
                }
            } else if (customUrl == null && forceRefresh && !primaryIsNewer) {
                val ghResult = fetchFromGitHubReleases()
                val ghInfo = ghResult.getOrNull()
                if (ghInfo != null && isNewerRelease(
                        remoteVersionName = ghInfo.versionName,
                        remoteVersionCode = ghInfo.versionCode,
                        localVersionName = updateInfo.versionName,
                        localVersionCode = updateInfo.versionCode,
                        remoteHasExplicitVersionCode = ghInfo.hasExplicitVersionCode
                    )
                ) {
                    updateInfo = ghInfo
                }
            }

            if (customUrl == null) {
                cachedUpdateInfo = now to updateInfo
            }

            if (updateInfo == null) {
                return@withContext Result.success(null)
            }

            val isNewer = isNewerRelease(updateInfo)

            Log.d(
                TAG,
                "Local build ${BuildConfig.VERSION_NAME} (code=${BuildConfig.VERSION_CODE}), " +
                    "Remote release ${updateInfo.versionName} (code=${updateInfo.versionCode}), isNewer=$isNewer"
            )

            if (isNewer) {
                Result.success(updateInfo)
            } else {
                Result.success(null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Check for update failed: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Cleans up any legacy cached update files from previous builds.
     */
    fun purgeStaleUpdateFiles(context: Context) {
        try {
            val updatesDir = File(context.cacheDir, "updates")
            if (updatesDir.exists() && updatesDir.isDirectory) {
                updatesDir.deleteRecursively()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to purge legacy update cache: ${e.message}")
        }
    }

    /**
     * Opens the verified HTTPS update/release page in the user's browser or store app.
     */
    fun openUpdatePage(context: Context, updateInfo: AppUpdateInfo): Result<Unit> {
        val targetUrl = updateInfo.downloadUrl.takeIf { isSecureHttpsUrl(it) }
            ?: return Result.failure(SecurityException("Insecure or invalid update URL rejected"))

        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open release URL: ${e.message}", e)
            Result.failure(e)
        }
    }

    internal fun executeHttpsGetBounded(
        url: String,
        acceptHeader: String,
        maxBytes: Long,
        client: OkHttpClient = httpClient
    ): Result<String> {
        var currentUrl = url
        if (!isSecureHttpsUrl(currentUrl)) {
            return Result.failure(SecurityException("Metadata URL must use HTTPS"))
        }
        return try {
            var redirects = 0
            while (redirects <= MAX_REDIRECTS) {
                val request = Request.Builder()
                    .url(currentUrl)
                    .header("Accept", acceptHeader)
                    .header("User-Agent", "Lectures-Updater/${BuildConfig.VERSION_NAME}")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.code in REDIRECT_CODES) {
                        redirects++
                        if (redirects > MAX_REDIRECTS) {
                            return Result.failure(IOException("Too many redirects while fetching update metadata"))
                        }
                        val location = response.header("Location")
                            ?: return Result.failure(IOException("Redirect response missing Location header"))
                        val resolvedUrl = request.url.resolve(location)?.toString()
                        if (!isSecureHttpsUrl(resolvedUrl)) {
                            return Result.failure(SecurityException("Insecure or invalid redirect URL rejected"))
                        }
                        currentUrl = resolvedUrl!!
                        return@use
                    }

                    if (!response.isSuccessful) {
                        val message = if (response.code == 403 && currentUrl.contains("api.github.com")) {
                            "GitHub API rate limit exceeded (HTTP 403)"
                        } else {
                            "HTTP ${response.code} from update endpoint"
                        }
                        return Result.failure(IllegalStateException(message))
                    }

                    val body = readBodyBounded(response, maxBytes)
                    return Result.success(body)
                }
            }
            Result.failure(IOException("Too many redirects while fetching update metadata"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun readBodyBounded(response: Response, maxBytes: Long): String {
        val body = response.body ?: throw IllegalStateException("Empty response body")
        val contentLength = body.contentLength()
        if (contentLength > maxBytes) {
            throw IOException("Update response exceeds maximum allowed size ($contentLength > $maxBytes bytes)")
        }
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        body.byteStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IOException("Update response exceeds maximum allowed size (> $maxBytes bytes)")
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toString(StandardCharsets.UTF_8.name())
    }

    private fun fetchFromVersionJson(url: String): Result<AppUpdateInfo?> {
        val bodyResult = executeHttpsGetBounded(
            url = url,
            acceptHeader = "application/json",
            maxBytes = MAX_UPDATE_JSON_BYTES
        )
        return bodyResult.fold(
            onSuccess = { body -> Result.success(parseUpdateJson(body)) },
            onFailure = { e ->
                Log.d(TAG, "fetchFromVersionJson failed: ${e.message}")
                Result.failure(e)
            }
        )
    }

    private fun fetchFromGitHubReleases(): Result<AppUpdateInfo?> {
        val bodyResult = executeHttpsGetBounded(
            url = GITHUB_RELEASES_API_URL,
            acceptHeader = "application/vnd.github.v3+json",
            maxBytes = MAX_GITHUB_RELEASE_BYTES
        )
        return bodyResult.fold(
            onSuccess = { body ->
                try {
                    val json = JSONObject(body)

                    val tagName = json.optString("tag_name", "").removePrefix("v")
                    val releaseNotes = json.optString("body", "Bug fixes and improvements")
                    val publishedAt = json.optString("published_at", "").ifBlank { null }
                    val releasePageUrl = json.optString("html_url", "").ifBlank { FALLBACK_RELEASES_WEB_URL }
                    if (!isSecureHttpsUrl(releasePageUrl)) {
                        return Result.failure(SecurityException("Release URL must use HTTPS"))
                    }

                    val parsedCode = parseVersionCodeFromTag(tagName)

                    Result.success(
                        AppUpdateInfo(
                            versionCode = parsedCode,
                            versionName = tagName.ifBlank { "Latest" },
                            releaseNotes = releaseNotes,
                            downloadUrl = releasePageUrl,
                            fileSizeBytes = 0L,
                            publishedAt = publishedAt,
                            hasExplicitVersionCode = false
                        )
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "fetchFromGitHubReleases parse failed: ${e.message}")
                    Result.failure(e)
                }
            },
            onFailure = { e ->
                Log.d(TAG, "fetchFromGitHubReleases failed: ${e.message}")
                Result.failure(e)
            }
        )
    }

    fun parseUpdateJson(jsonString: String): AppUpdateInfo? {
        return try {
            val root = JSONObject(jsonString)
            val obj = if (root.has("app_update")) root.getJSONObject("app_update") else root

            val vName = obj.optString("versionName", obj.optString("latest_version_name", ""))
            if (vName.isBlank()) return null

            var vCode = obj.optInt("versionCode", obj.optInt("latest_version_code", -1))
            val hasExplicitVersionCode = vCode > 0
            if (!hasExplicitVersionCode) {
                vCode = parseVersionCodeFromTag(vName)
            }

            val notes = obj.optString("releaseNotes", obj.optString("release_notes", "General improvements and fixes"))
            val url = obj.optString("downloadUrl", obj.optString("download_url", ""))
            if (!isSecureHttpsUrl(url)) return null

            val sha256 = if (obj.has("sha256")) obj.optString("sha256").ifBlank { null } else null
            val size = obj.optLong("fileSizeBytes", obj.optLong("file_size_bytes", 0L))
            val mandatory = obj.optBoolean("force_update", obj.optBoolean("isMandatory", false))
            val publishedAt = obj.optString("published_at", "").ifBlank { null }

            AppUpdateInfo(
                versionCode = vCode,
                versionName = vName,
                releaseNotes = notes,
                downloadUrl = url,
                fileSizeBytes = size,
                sha256 = sha256,
                isMandatory = mandatory,
                publishedAt = publishedAt,
                hasExplicitVersionCode = hasExplicitVersionCode
            )
        } catch (e: Exception) {
            Log.w(TAG, "parseUpdateJson error: ${e.message}")
            null
        }
    }

    /**
     * Compares two semantic version strings (e.g. "1.1.2" vs "1.1.1").
     * Returns > 0 if v1 is newer than v2, < 0 if older, 0 if equal.
     */
    fun compareSemVer(v1: String, v2: String): Int {
        val clean1 = v1.trim().removePrefix("v").substringBefore("-").substringBefore("+")
        val clean2 = v2.trim().removePrefix("v").substringBefore("-").substringBefore("+")

        val parts1 = clean1.split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val parts2 = clean2.split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

        val maxLen = maxOf(parts1.size, parts2.size, 3)
        for (i in 0 until maxLen) {
            val p1 = parts1.getOrElse(i) { 0 }
            val p2 = parts2.getOrElse(i) { 0 }
            if (p1 != p2) {
                return p1.compareTo(p2)
            }
        }
        return 0
    }

    /**
     * Determines whether a remote release is strictly newer than the currently installed app.
     * Prevents any downgrades or re-installing the identical version.
     */
    fun isNewerRelease(
        remoteInfo: AppUpdateInfo,
        localVersionName: String = BuildConfig.VERSION_NAME,
        localVersionCode: Int = BuildConfig.VERSION_CODE
    ): Boolean = isNewerRelease(
        remoteVersionName = remoteInfo.versionName,
        remoteVersionCode = remoteInfo.versionCode,
        localVersionName = localVersionName,
        localVersionCode = localVersionCode,
        remoteHasExplicitVersionCode = remoteInfo.hasExplicitVersionCode
    )

    fun isNewerRelease(
        remoteVersionName: String,
        remoteVersionCode: Int,
        localVersionName: String = BuildConfig.VERSION_NAME,
        localVersionCode: Int = BuildConfig.VERSION_CODE,
        remoteHasExplicitVersionCode: Boolean = true
    ): Boolean {
        val semVerCmp = compareSemVer(remoteVersionName, localVersionName)
        if (semVerCmp > 0) return true
        if (semVerCmp < 0) return false
        if (!remoteHasExplicitVersionCode) return false
        return remoteVersionCode > localVersionCode
    }

    fun parseVersionCodeFromTag(tag: String): Int {
        return try {
            val clean = tag.trim().removePrefix("v")
            val mainSemVer = clean.substringBefore("-").substringBefore("+")
            val parts = mainSemVer.split(".").mapNotNull { it.filter { c -> c.isDigit() }.take(4).toIntOrNull() }
            val major = parts.getOrElse(0) { 0 }.coerceIn(0, 999)
            val minor = parts.getOrElse(1) { 0 }.coerceIn(0, 99)
            val patch = parts.getOrElse(2) { 0 }.coerceIn(0, 99)

            val suffixNum = if (clean.contains("-") || clean.contains("+")) {
                val suffix = if (clean.contains("-")) clean.substringAfter("-") else clean.substringAfter("+")
                (suffix.filter { it.isDigit() }.take(2).toIntOrNull() ?: 0).coerceIn(0, 99)
            } else 0

            (major * 1_000_000) + (minor * 10_000) + (patch * 100) + suffixNum
        } catch (_: Exception) {
            0
        }
    }
}
