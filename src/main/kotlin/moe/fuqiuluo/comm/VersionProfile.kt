package moe.fuqiuluo.comm

import org.slf4j.LoggerFactory
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

private val logger = LoggerFactory.getLogger("VersionProfile")

enum class VersionProfile {
    LEGACY, HIGH, QVMP;

    val isHigh: Boolean get() = this != LEGACY
}

private val QVMP_SYMBOLS = listOf(
    "_arm64_qvmp_interpreter_default",
    "_arm64_qvmp_interpreter_int32",
    "_arm64_qvmp_interpreter_double",
    "_arm64_qvmp_interpreter_float",
)

private val HIGH_MARKERS = listOf("socket", "connect", "fstat", "getrusage", "mincore")

data class VersionInfo(
    val profile: VersionProfile,
    val version: String,
    val reason: String,
    val qvmpSymbols: List<String> = emptyList(),
    val highMarkers: List<String> = emptyList(),
) {
    fun summary(): String = "profile=$profile version=$version reason=$reason qvmp=${qvmpSymbols.size} markers=${highMarkers.size}"
}

private fun dynSymbols(soFile: File): Set<String> = runCatching {
    val d = soFile.readBytes()
    if (d.size < 64 || d[0] != 0x7f.toByte() || d[1] != 0x45.toByte() ||
        d[2] != 0x4c.toByte() || d[3] != 0x46.toByte() || d[4] != 2.toByte()
    ) return emptySet()

    fun u64(o: Int) = ByteBuffer.wrap(d, o, 8).order(ByteOrder.LITTLE_ENDIAN).long
    fun u32(o: Int) = ByteBuffer.wrap(d, o, 4).order(ByteOrder.LITTLE_ENDIAN).int
    fun u16(o: Int) = (d[o].toInt() and 0xff) or ((d[o + 1].toInt() and 0xff) shl 8)
    fun cString(off: Int): String {
        if (off < 0 || off >= d.size) return ""
        var i = off
        while (i < d.size && i < off + 256 && d[i] != 0.toByte()) i++
        return if (i > off) String(d, off, i - off, Charsets.UTF_8) else ""
    }

    val shoff = u64(0x28).toInt()
    val shentsize = u16(0x3a)
    val shnum = u16(0x3c)
    val shstrndx = u16(0x3e)
    if (shoff <= 0 || shnum > 256 || shoff + shnum * shentsize > d.size) return emptySet()

    fun shOff(i: Int) = u64(shoff + i * shentsize + 24).toInt()
    fun shSize(i: Int) = u64(shoff + i * shentsize + 32).toInt()
    fun shName(i: Int): String = cString(shOff(shstrndx) + u32(shoff + i * shentsize))

    var dynsym = -1
    var dynstr = -1
    for (i in 0 until shnum) {
        when (shName(i)) {
            ".dynsym" -> dynsym = i
            ".dynstr" -> dynstr = i
        }
    }
    if (dynsym < 0 || dynstr < 0) return emptySet()

    val out = HashSet<String>()
    var p = shOff(dynsym)
    val end = (p + shSize(dynsym)).coerceAtMost(d.size)
    while (p + 24 <= end) {
        val name = cString(shOff(dynstr) + u32(p))
        if (name.isNotEmpty()) out.add(name)
        p += 24
    }
    out
}.getOrElse {
    logger.warn("读取 dynsym 失败: {} ({})", soFile.name, it.javaClass.simpleName)
    emptySet()
}

private fun atLeast(v: String, major: Int, minor: Int, patch: Int): Boolean {
    val n = v.split('.').mapNotNull { it.toIntOrNull() }
    return n.getOrElse(0) { 0 } > major ||
        (n.getOrElse(0) { 0 } == major && (n.getOrElse(1) { 0 } > minor ||
            (n.getOrElse(1) { 0 } == minor && n.getOrElse(2) { 0 } >= patch)))
}

fun detectVersionProfile(version: String, soFile: File?, force: String? = null): VersionInfo {
    val symbols = soFile?.takeIf { it.exists() }?.let { dynSymbols(it) } ?: emptySet()
    val qvmp = QVMP_SYMBOLS.filter { it in symbols }
    val markers = HIGH_MARKERS.filter { it in symbols }
    val byVersion = atLeast(version, 9, 1, 70)

    val forced = when (force?.lowercase()) {
        "legacy" -> VersionProfile.LEGACY
        "high" -> VersionProfile.HIGH
        "qvmp" -> VersionProfile.QVMP
        else -> null
    }

    val profile = forced ?: when {
        qvmp.isNotEmpty() -> VersionProfile.QVMP
        markers.isNotEmpty() -> VersionProfile.HIGH
        byVersion -> VersionProfile.HIGH
        else -> VersionProfile.LEGACY
    }
    val reason = when {
        forced != null -> "force=$force"
        qvmp.isNotEmpty() -> "dynsym 命中 ${qvmp.size} 个 QVMP 解释器符号"
        markers.isNotEmpty() -> "dynsym 命中 ${markers.size} 个网络/进程符号"
        byVersion -> "版本 >= 9.1.70"
        else -> "无高版本动态符号"
    }

    return VersionInfo(profile, version, reason, qvmp, markers).also {
        logger.info("版本分档: {}", it.summary())
    }
}
