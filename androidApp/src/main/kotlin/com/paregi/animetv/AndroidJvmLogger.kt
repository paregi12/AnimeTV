package com.paregi.animetv

import android.util.Log
import com.paregi.animetv.jvm.JvmLogger

internal object AndroidJvmLogger : JvmLogger {
    override fun info(tag: String, message: String) {
        Log.i(tag, message)
    }

    override fun warn(tag: String, message: String, error: Throwable?) {
        if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
    }

    override fun error(tag: String, message: String, error: Throwable?) {
        if (error != null) Log.e(tag, message, error) else Log.e(tag, message)
    }
}
