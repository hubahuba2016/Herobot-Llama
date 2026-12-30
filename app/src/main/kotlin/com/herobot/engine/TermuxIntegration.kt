package com.herobot.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

data class TermuxInstallInfo(
    val isTermuxInstalled: Boolean,
    val installedVersionName: String? = null,
    val installedVersionCode: Long? = null,
    val isFDroidInstalled: Boolean = false
)

data class FDroidPackageInfo(
    val packageName: String,
    val latestVersionName: String?,
    val latestVersionCode: Long
)

data class TermuxUpdateStatus(
    val localInfo: TermuxInstallInfo,
    val remoteInfo: FDroidPackageInfo? = null,
    val isChecking: Boolean = false,
    val errorMessage: String? = null
) {
    val isUpdateAvailable: Boolean
        get() {
            val localCode = localInfo.installedVersionCode ?: return false
            val remoteCode = remoteInfo?.latestVersionCode ?: return false
            return localInfo.isTermuxInstalled && remoteCode > localCode
        }

    val isUpToDate: Boolean
        get() {
            val localCode = localInfo.installedVersionCode ?: return false
            val remoteCode = remoteInfo?.latestVersionCode ?: return false
            return localInfo.isTermuxInstalled && remoteCode <= localCode
        }
}

object TermuxIntegration {

    const val TERMUX_PACKAGE = "com.termux"
    const val FDROID_PACKAGE = "org.fdroid.fdroid"
    const val FDROID_TERMUX_WEB_URL = "https://f-droid.org/packages/com.termux/"
    const val FDROID_TERMUX_APP_URI = "fdroid.app://details?id=com.termux"
    const val FDROID_HOME_WEB_URL = "https://f-droid.org/"
    const val FDROID_TERMUX_API_URL = "https://f-droid.org/api/v1/packages/com.termux"

    fun inspectLocalInstallation(context: Context): TermuxInstallInfo {
        val pm = context.packageManager
        val termuxInfo = getPackageInfoCompat(pm, TERMUX_PACKAGE)
        val fdroidInfo = getPackageInfoCompat(pm, FDROID_PACKAGE)
        return TermuxInstallInfo(
            isTermuxInstalled = termuxInfo != null,
            installedVersionName = termuxInfo?.versionName,
            installedVersionCode = termuxInfo?.let { versionCodeCompat(it) },
            isFDroidInstalled = fdroidInfo != null
        )
    }

    fun parseFDroidPackageJson(rawJson: String, packageName: String = TERMUX_PACKAGE): FDroidPackageInfo? {
        if (rawJson.isBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            val suggestedCode = root.optLong("suggestedVersionCode", -1L)
            val packages = root.optJSONArray("packages")
            var bestCode = suggestedCode
            var bestName: String? = null
            if (packages != null) {
                for (i in 0 until packages.length()) {
                    val item = packages.optJSONObject(i) ?: continue
                    val code = item.optLong("versionCode", -1L)
                    val name = item.optString("versionName", "").trim().takeIf { it.isNotEmpty() }
                    if (suggestedCode > 0L && code == suggestedCode) {
                        bestCode = code
                        bestName = name
                        break
                    }
                    if (code > bestCode) {
                        bestCode = code
                        bestName = name
                    }
                }
            }
            if (bestCode <= 0L) null else FDroidPackageInfo(
                packageName = root.optString("packageName", packageName).ifBlank { packageName },
                latestVersionName = bestName,
                latestVersionCode = bestCode
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchLatestTermuxFromFDroid(): Result<FDroidPackageInfo> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URI.create(FDROID_TERMUX_API_URL).toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "HeroBot-Android/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("F-Droid API returned HTTP $code.")
                )
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val parsed = parseFDroidPackageJson(body)
                ?: return@withContext Result.failure(
                    IllegalStateException("Unable to parse Termux release info from F-Droid.")
                )
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage ?: "Failed to check F-Droid for Termux updates.",
                    e
                )
            )
        } finally {
            conn?.disconnect()
        }
    }

    fun launchTermux(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openTermuxOnFDroid(context: Context): Boolean {
        val candidates = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse(FDROID_TERMUX_APP_URI)),
            Intent(Intent.ACTION_VIEW, Uri.parse(FDROID_TERMUX_WEB_URL))
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
                continue
            }
        }
        return false
    }

    fun openFDroidWebsite(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(FDROID_HOME_WEB_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun getPackageInfoCompat(pm: PackageManager, pkg: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun versionCodeCompat(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }
}
