package moe.fuqiuluo.utils

import java.security.MessageDigest

val EMPTY_BYTE_ARRAY = ByteArray(0)

fun int32ToBuf(value: Int): ByteArray = byteArrayOf(
    (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte()
)

fun md5(data: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(data)

fun md5(text: String): ByteArray = md5(text.toByteArray(Charsets.ISO_8859_1))

// FEKit 的 QsecEst::getEstInfo 使用这张非标准字母表，padding 仍为 '='。
private const val Q_BASE64 = "EBnuvwxCD+FGHIopqrstJKLRSTUlmyz012VWXYZaMNOPQbcdefghijk3456789A/"

fun qBase64(data: ByteArray): String {
    val out = StringBuilder((data.size + 2) / 3 * 4)
    var i = 0
    while (i + 3 <= data.size) {
        val n = (data[i].toInt() and 0xff shl 16) or
            (data[i + 1].toInt() and 0xff shl 8) or
            (data[i + 2].toInt() and 0xff)
        out.append(Q_BASE64[n shr 18 and 63])
            .append(Q_BASE64[n shr 12 and 63])
            .append(Q_BASE64[n shr 6 and 63])
            .append(Q_BASE64[n and 63])
        i += 3
    }
    val rest = data.size - i
    if (rest == 1) {
        val n = data[i].toInt() and 0xff
        out.append(Q_BASE64[n shr 2]).append(Q_BASE64[n shl 4 and 63]).append("==")
    } else if (rest == 2) {
        val n = (data[i].toInt() and 0xff shl 8) or (data[i + 1].toInt() and 0xff)
        out.append(Q_BASE64[n shr 10])
            .append(Q_BASE64[n shr 4 and 63])
            .append(Q_BASE64[n shl 2 and 63])
            .append('=')
    }
    return out.toString()
}
