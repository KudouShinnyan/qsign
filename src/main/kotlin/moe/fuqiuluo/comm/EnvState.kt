package moe.fuqiuluo.comm

import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

// 只在 HIGH / QVMP 档被引用；设备侧标识跨请求稳定，进程侧状态随真实时间推进。
object EnvState {

    private val bootWallMs = System.currentTimeMillis()
    private val threadCount = AtomicInteger(32)
    private val fdCount = AtomicInteger(16)
    private val signCount = AtomicLong(0)

    fun bootWallMs(): Long = bootWallMs
    fun uptimeMs(): Long = System.currentTimeMillis() - bootWallMs
    fun threadCount(): Int = threadCount.get()
    fun fdCount(): Int = fdCount.get()
    fun signCount(): Long = signCount.get()

    fun registerThread() { threadCount.incrementAndGet() }
    fun unregisterThread() { if (threadCount.get() > 32) threadCount.decrementAndGet() }
    fun openFd(): Int = fdCount.incrementAndGet()
    fun closeFd() { if (fdCount.get() > 16) fdCount.decrementAndGet() }
    fun markSign(): Long = signCount.incrementAndGet()

    fun deviceSeed(uin: Long, androidId: String, guid: String): String =
        sha256("$uin|$androidId|$guid|qsign-device-v1")

    fun stableHex(seed: String, key: String, bytes: Int = 16): String =
        sha256Bytes(seed, key).copyOf(bytes.coerceIn(1, 32)).toHex()

    fun stableUuid(seed: String, key: String): String {
        val h = sha256Bytes(seed, key)
        fun part(i: Int) = (0 until 4).joinToString("") { "%02x".format(h[i + it].toInt() and 0xff) }
        return "${part(0)}-${part(4)}-${part(8)}-${part(12)}-${stableHex(seed, "$key:tail", 6)}"
    }

    /** 稳定字节流，用于 star_est / system_android_l2 / mmQsecKVValueBytes。 */
    fun stableBytes(seed: String, key: String, len: Int): ByteArray {
        require(len > 0)
        val out = ByteArray(len)
        var block = 0
        var off = 0
        while (off < len) {
            val b = sha256Bytes(seed, "$key#$block")
            val n = minOf(b.size, len - off)
            System.arraycopy(b, 0, out, off, n)
            off += n; block++
        }
        return out
    }

    fun sha256(s: String): String = sha256Bytes(s, "").copyOf(32).toHex()

    private fun sha256Bytes(seed: String, key: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest("$seed|$key".toByteArray(Charsets.UTF_8))

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
