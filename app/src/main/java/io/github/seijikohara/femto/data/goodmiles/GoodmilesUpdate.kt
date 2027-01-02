package io.github.seijikohara.femto.data.goodmiles

import android.content.Context
import android.content.pm.PackageManager
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException

internal data class GoodmilesVersion(
    val name: String,
    val code: Long,
)

internal data class GoodmilesUpdateState(
    val installed: GoodmilesVersion? = null,
    val available: GoodmilesVersion? = null,
    val checking: Boolean = false,
    val checked: Boolean = false,
    val failed: Boolean = false,
)

internal fun Context.installedGoodmiles(): GoodmilesVersion? =
    try {
        packageManager.getPackageInfo(GoodmilesRepository.PACKAGE_NAME, 0).let {
            GoodmilesVersion(it.versionName.orEmpty(), it.longVersionCode)
        }
    } catch (_: SecurityException) {
        null
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

internal fun parseGoodmilesVersion(text: String): GoodmilesVersion? =
    text
        .lineSequence()
        .takeWhile { it.isNotBlank() }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
        .let { values ->
            val code = values["versionCode"]?.toLongOrNull()?.takeIf { it > 0 }
            val name = values["versionName"]?.takeIf {
                it.isNotBlank() && it.length <= 80 && it.none(Char::isISOControl)
            }
            if (code != null && name != null) GoodmilesVersion(name, code) else null
        }

/** Reads only version metadata; Goodmiles owns its download and installation. */
internal suspend fun latestGoodmilesVersion(): GoodmilesVersion =
    withContext(Dispatchers.IO) {
        val request = Request
            .Builder()
            .url("https://github.com/thawee/Goodmiles/releases/latest/download/goodmiles-update.txt")
            .build()
        HttpClients.plain.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("Goodmiles release HTTP ${response.code}")
            val source = response.body.source()
            if (source.request(65_537)) throw IOException("Goodmiles release metadata too large")
            parseGoodmilesVersion(source.readUtf8()) ?: throw IOException("Invalid Goodmiles version metadata")
        }
    }
