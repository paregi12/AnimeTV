package com.paregi.animetv

import android.content.Context
import com.paregi.animetv.jvm.JvmExternalHttpClient
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.chromium.net.CronetEngine

internal class CronetExternalHttpClient(context: Context) : JvmExternalHttpClient {
    private val appContext = context.applicationContext

    override val cacheDirName: String = "cronet"

    override fun open(cacheDir: File?, cacheSizeBytes: Long): JvmExternalHttpClient.Session {
        val engine = CronetEngine.Builder(appContext).apply {
            if (cacheDir != null) {
                cacheDir.mkdirs()
                setStoragePath(cacheDir.absolutePath)
                enableHttpCache(CronetEngine.Builder.HTTP_CACHE_DISK, cacheSizeBytes)
            } else {
                enableHttpCache(CronetEngine.Builder.HTTP_CACHE_DISABLED, 0L)
            }
            enableHttp2(true)
            enableQuic(true)
            enableBrotli(true)
        }.build()
        return CronetSession(engine)
    }

    private class CronetSession(
        private val engine: CronetEngine
    ) : JvmExternalHttpClient.Session {
        override fun openConnection(url: URL): HttpURLConnection =
            engine.openConnection(url) as HttpURLConnection

        override fun close() {
            engine.shutdown()
        }
    }
}
