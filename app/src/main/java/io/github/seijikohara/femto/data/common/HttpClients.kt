package io.github.seijikohara.femto.data.common

import android.content.Context
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

private const val HTTP_CACHE_DIR = "http_cache"

// A forecast response is ~50 KB and Nominatim answers are tiny, so 5 MiB holds days of both with headroom.
private const val HTTP_CACHE_BYTES = 5L * 1024 * 1024

/**
 * The app's HTTP clients: one base client with OkHttp's defaults, and the variants derived from it with
 * `newBuilder()`, so every feature shares one connection pool and one dispatcher instead of building its own. Each
 * client is built on its first use, never when this object loads: the first caller pays what it paid for its own
 * client before.
 */
internal object HttpClients {
    private val transport: OkHttpClient by lazy { OkHttpClient() }

    // The manifest allows plain HTTP for the music servers of the local network ([lan]), so the clients that talk to
    // the internet refuse it themselves, a redirect from HTTPS to HTTP included.
    private val base: OkHttpClient by lazy { transport.newBuilder().addNetworkInterceptor(HttpsOnly).build() }

    private val cachedClient =
        ProcessSingleton { app ->
            base
                .newBuilder()
                .cache(Cache(File(app.cacheDir, HTTP_CACHE_DIR), HTTP_CACHE_BYTES))
                .build()
        }

    /** OkHttp's defaults: no cache, and redirects are followed. */
    val plain: OkHttpClient get() = base

    /** For large files on one pinned host: no cache, no redirects. */
    val download: OkHttpClient by lazy {
        base
            .newBuilder()
            .cache(null)
            // A redirect could lead off the one host every request is pinned to; it is a failure instead.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * For a device on the local network, which has no certificate: plain HTTP is allowed, and no redirect can lead to
     * another host. Short timeouts, because a device that is there answers at once.
     */
    val lan: OkHttpClient by lazy {
        transport
            .newBuilder()
            .followRedirects(false)
            .connectTimeout(LanConnectTimeout)
            .readTimeout(LanReadTimeout)
            .build()
    }

    /**
     * The client with the 5 MiB disk cache in the app's `http_cache` directory. The cache is created once per process,
     * whatever [context] is passed: OkHttp treats two caches on one directory as an error.
     */
    fun cached(context: Context): OkHttpClient = cachedClient.get(context)
}

private val LanConnectTimeout = 4.seconds
private val LanReadTimeout = 10.seconds

// The device itself is exempt: nothing leaves it.
private val HttpsOnly =
    Interceptor { chain ->
        val url = chain.request().url
        if (!url.isHttps && url.host !in LoopbackHosts) throw IOException("plain HTTP refused")
        chain.proceed(chain.request())
    }

private val LoopbackHosts = setOf("localhost", "127.0.0.1", "::1")
