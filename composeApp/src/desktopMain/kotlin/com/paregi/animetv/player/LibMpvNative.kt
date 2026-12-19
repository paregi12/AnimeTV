package com.paregi.animetv.player

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.PointerByReference
import java.io.File
import java.util.Locale

internal interface MpvRenderUpdateCallback : Callback {
    fun onUpdate(ctx: Pointer?)
}

@Structure.FieldOrder("eventId", "error", "replyUserdata", "data")
internal open class MpvEvent : Structure {
    @JvmField var eventId: Int = 0
    @JvmField var error: Int = 0
    @JvmField var replyUserdata: Long = 0L
    @JvmField var data: Pointer? = null

    constructor() : super()
    constructor(pointer: Pointer) : super(pointer) {
        read()
    }
}

@Structure.FieldOrder("name", "format", "data")
internal open class MpvEventProperty : Structure {
    @JvmField var name: String? = null
    @JvmField var format: Int = 0
    @JvmField var data: Pointer? = null

    constructor() : super()
    constructor(pointer: Pointer) : super(pointer) {
        read()
    }
}

@Structure.FieldOrder("reason", "error", "playlistEntryId", "playlistInsertId", "playlistInsertNumEntries")
internal open class MpvEventEndFile : Structure {
    @JvmField var reason: Int = 0
    @JvmField var error: Int = 0
    @JvmField var playlistEntryId: Long = 0L
    @JvmField var playlistInsertId: Long = 0L
    @JvmField var playlistInsertNumEntries: Int = 0

    constructor() : super()
    constructor(pointer: Pointer) : super(pointer) {
        read()
    }
}

@Structure.FieldOrder("type", "data")
internal open class MpvRenderParam : Structure {
    @JvmField var type: Int = 0
    @JvmField var data: Pointer? = null

    constructor() : super()
    constructor(pointer: Pointer) : super(pointer) {
        read()
    }
}

internal interface LibMpvLibrary : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_free(data: Pointer)
    fun mpv_error_string(error: Int): String?
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_observe_property(ctx: Pointer, replyUserdata: Long, name: String, format: Int): Int
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_command_async(ctx: Pointer, replyUserdata: Long, args: Array<String?>): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer?
    fun mpv_wakeup(ctx: Pointer)

    // Pass pointer to the first element of a contiguous Structure.toArray() block.
    fun mpv_render_context_create(res: PointerByReference, mpv: Pointer, params: Pointer): Int
    fun mpv_render_context_set_update_callback(
        ctx: Pointer,
        callback: MpvRenderUpdateCallback?,
        callbackCtx: Pointer?
    )
    fun mpv_render_context_update(ctx: Pointer): Long
    fun mpv_render_context_render(ctx: Pointer, params: Pointer): Int
    fun mpv_render_context_free(ctx: Pointer)
}

private interface LibCLocale : Library {
    fun setlocale(category: Int, locale: String): String?
}

internal object MpvConst {
    const val FORMAT_NONE = 0
    const val FORMAT_STRING = 1
    const val FORMAT_FLAG = 3
    const val FORMAT_INT64 = 4
    const val FORMAT_DOUBLE = 5

    const val EVENT_NONE = 0
    const val EVENT_SHUTDOWN = 1
    const val EVENT_START_FILE = 6
    const val EVENT_END_FILE = 7
    const val EVENT_FILE_LOADED = 8
    const val EVENT_VIDEO_RECONFIG = 17
    const val EVENT_SEEK = 20
    const val EVENT_PLAYBACK_RESTART = 21
    const val EVENT_PROPERTY_CHANGE = 22

    const val END_FILE_REASON_EOF = 0
    const val END_FILE_REASON_REDIRECT = 1
    const val END_FILE_REASON_STOP = 2
    const val END_FILE_REASON_QUIT = 3
    const val END_FILE_REASON_ERROR = 4

    const val RENDER_PARAM_INVALID = 0
    const val RENDER_PARAM_API_TYPE = 1
    const val RENDER_PARAM_SW_SIZE = 17
    const val RENDER_PARAM_SW_FORMAT = 18
    const val RENDER_PARAM_SW_STRIDE = 19
    const val RENDER_PARAM_SW_POINTER = 20

    const val RENDER_UPDATE_FRAME = 1L
    const val RENDER_API_TYPE_SW = "sw"
}

internal sealed interface LibMpvLoadResult {
    data class Available(val library: LibMpvLibrary, val libraryName: String) : LibMpvLoadResult
    data class Unavailable(val hint: String) : LibMpvLoadResult
}

internal object LibMpvLoader {
    @Volatile
    private var cached: LibMpvLoadResult? = null

    fun load(): LibMpvLoadResult {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: loadInternal().also { cached = it }
        }
    }

    private fun loadInternal(): LibMpvLoadResult {
        val os = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
        // libmpv refuses to initialize on POSIX when LC_NUMERIC is not "C".
        ensureNumericLocaleC(os)
        val systemCandidates = when {
            os.contains("win") -> listOf("libmpv-2", "mpv-2", "mpv-1", "libmpv")
            os.contains("mac") -> listOf(
                "mpv",
                "libmpv.2",
                "libmpv",
                "/opt/homebrew/lib/libmpv.dylib",
                "/usr/local/lib/libmpv.dylib"
            )
            else -> listOf("mpv", "libmpv.so.2", "libmpv.so.1")
        }
        val candidates = bundledCandidates(os) + systemCandidates
        val loadOptions = mapOf(Library.OPTION_STRING_ENCODING to "UTF-8")
        for (candidate in candidates) {
            if (os.contains("win")) {
                preloadWindowsSibling(candidate, "vulkan-1.dll")
            }
            val loaded = runCatching {
                Native.load(candidate, LibMpvLibrary::class.java, loadOptions)
            }.getOrNull()
            if (loaded != null) {
                return LibMpvLoadResult.Available(loaded, candidate)
            }
        }
        val hint = when {
            os.contains("win") -> "Place libmpv-2.dll in the AnimeTV app folder or on PATH."
            os.contains("mac") -> "Install mpv via Homebrew: brew install mpv"
            else -> "Install libmpv (e.g. sudo apt install libmpv2 or your distro's mpv package)."
        }
        return LibMpvLoadResult.Unavailable(hint)
    }

    private fun bundledCandidates(os: String): List<String> {
        val resourcesDir = System.getProperty("compose.application.resources.dir")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return emptyList()
        val fileNames = when {
            os.contains("win") -> listOf("libmpv-2.dll", "mpv-2.dll")
            os.contains("mac") -> listOf("libmpv.dylib", "libmpv.2.dylib")
            else -> listOf("libmpv.so.2", "libmpv.so.2.7.0", "libmpv.so")
        }
        val searchDirs = listOf(File(resourcesDir, "mpv"), File(resourcesDir))
        return buildList {
            for (dir in searchDirs) {
                for (name in fileNames) {
                    val file = File(dir, name)
                    if (file.isFile) add(file.absolutePath)
                }
            }
        }
    }

    private fun preloadWindowsSibling(candidatePath: String, dllName: String) {
        val candidateFile = File(candidatePath)
        if (!candidateFile.isAbsolute) return
        val sibling = File(candidateFile.parentFile, dllName)
        if (sibling.isFile) {
            // Load sibling DLL by path so libmpv finds it without widening process DLL search order.
            runCatching { System.load(sibling.absolutePath) }
        }
    }

    private fun ensureNumericLocaleC(os: String) {
        if (os.contains("win")) return
        val category = if (os.contains("mac")) 4 else 1
        runCatching {
            val libc = Native.load("c", LibCLocale::class.java)
            libc.setlocale(category, "C")
        }
    }
}
