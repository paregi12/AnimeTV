package com.paregi.animetv.desktop

import com.paregi.animetv.jvm.JvmLogger

internal class DesktopJvmLogger(
    private val debugLogRepository: DesktopDebugLogRepository
) : JvmLogger {
    override fun info(tag: String, message: String) {
        debugLogRepository.append("I", tag, message)
    }

    override fun warn(tag: String, message: String, error: Throwable?) {
        debugLogRepository.append("W", tag, formatMessage(message, error))
    }

    override fun error(tag: String, message: String, error: Throwable?) {
        debugLogRepository.append("E", tag, formatMessage(message, error))
    }

    private fun formatMessage(message: String, error: Throwable?): String {
        if (error == null) return message
        val type = error.javaClass.simpleName.ifEmpty { error.javaClass.name }
        val detail = error.message?.takeIf { it.isNotBlank() }
        return if (detail != null) "$message ($type: $detail)" else "$message ($type)"
    }
}
