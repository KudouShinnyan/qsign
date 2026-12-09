package moe.fuqiuluo.comm

import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@Serializable
data class DiagnosticsSnapshot(
    val profile: String,
    val version: String,
    val reason: String,
    val qvmpSymbols: String,
    val highMarkers: String,
    val hookHits: String,
    val notes: String,
    val firstException: String,
    val lastException: String,
    val lastExceptionAt: String,
    val exceptionCount: Int,
    val envConsistency: String,
    val envMode: String,
)

object Diagnostics {
    @Volatile var versionInfo: VersionInfo? = null
    @Volatile var firstException: String? = null
    @Volatile var lastException: String? = null
    @Volatile var lastExceptionAt: String = ""
    @Volatile var envConsistency: String = ""
    @Volatile var envMode: String = ""

    private val exceptionCount = AtomicInteger()
    private val hooks = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()
    private val notes = CopyOnWriteArrayList<String>()

    fun hit(name: String) {
        hooks.computeIfAbsent(name) { AtomicInteger() }.incrementAndGet()
    }

    fun read(kind: String, key: String) {
        if (!ENV.traceReads) return
        val name = "$kind:$key"
        if (!hooks.containsKey(name) && hooks.size >= 512) return
        hit(name)
    }

    fun note(text: String) {
        if (notes.size < 200) notes.add(text)
    }

    fun record(cause: Throwable) {
        val text = "${cause.javaClass.name}: ${cause.message} @ ${cause.stackTrace.firstOrNull() ?: "?"}"
        synchronized(this) {
            if (firstException == null) firstException = text
            lastException = text
            lastExceptionAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        }
        exceptionCount.incrementAndGet()
    }

    fun snapshot(): DiagnosticsSnapshot = DiagnosticsSnapshot(
        profile = versionInfo?.profile?.name ?: "UNKNOWN",
        version = versionInfo?.version ?: "",
        reason = versionInfo?.reason ?: "",
        qvmpSymbols = versionInfo?.qvmpSymbols?.joinToString(",") ?: "",
        highMarkers = versionInfo?.highMarkers?.joinToString(",") ?: "",
        hookHits = hooks.map { "${it.key}=${it.value.get()}" }.sorted().joinToString("; "),
        notes = notes.joinToString(" | "),
        firstException = firstException ?: "",
        lastException = lastException ?: "",
        lastExceptionAt = lastExceptionAt,
        exceptionCount = exceptionCount.get(),
        envConsistency = envConsistency,
        envMode = envMode,
    )
}
