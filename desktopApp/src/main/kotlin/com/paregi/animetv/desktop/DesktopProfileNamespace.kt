package com.paregi.animetv.desktop

internal class DesktopProfileNamespace {
    @Volatile
    var prefix: String = ""
        private set

    fun activate(prefix: String) {
        this.prefix = prefix
    }

    fun key(name: String): String = prefix + name
}
