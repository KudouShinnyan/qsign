package moe.fuqiuluo.api

import CONFIG
import com.tencent.crypt.Crypt
import com.tencent.mobileqq.qsec.qsecdandelionsdk.Dandelion
import com.tencent.mobileqq.qsec.qsecurity.QSec
import com.tencent.secprotocol.ByteData
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.util.pipeline.*
import moe.fuqiuluo.ext.failure
import moe.fuqiuluo.ext.fetchGet
import moe.fuqiuluo.ext.hex2ByteArray
import moe.fuqiuluo.ext.toHexString
import moe.fuqiuluo.unidbg.session.Session
import moe.fuqiuluo.unidbg.session.SessionManager
import moe.fuqiuluo.utils.EMPTY_BYTE_ARRAY
import moe.fuqiuluo.utils.md5
import java.nio.ByteBuffer
import moe.fuqiuluo.comm.EnvData

fun Routing.energy() {
    get("/custom_energy") {
        val uin = fetchGet("uin")?.toLong() ?: return@get
        val data = fetchGet("data") ?: return@get
        val salt = fetchGet("salt")?.hex2ByteArray() ?: return@get

        val session = ensureSession(uin, fetchGet("guid", def = ""))
        val sign = session.withRuntime { Dandelion.energy(session.vm, data, salt) }
        respondEnergy(sign)
    }

    get("/get_byte") {
        val uin = fetchGet("uin")?.toLong() ?: return@get
        val guid = fetchGet("guid", err = "lack of guid") ?: return@get

        val session = ensureSession(uin, guid)
        val data = fetchGet("data") ?: return@get
        val mode = energyParams(data) ?: return@get
        val salt = buildSalt(mode, uin, data)

        val sign = session.withRuntime {
            session.vm.global["est_data"] = QSec.getEst(session.vm)
            ByteData.getByte(session.vm, uin.toString(), data, salt, guid)
        }
        respondEnergy(sign)
    }

    get("/energy") {
        val uin = fetchGet("uin")?.toLong() ?: return@get
        val session = ensureSession(uin, fetchGet("guid", def = ""))

        val data = fetchGet("data") ?: return@get
        val mode = energyParams(data) ?: return@get
        val salt = buildSalt(mode, uin, data)

        val sign = session.withRuntime { Dandelion.energy(session.vm, data, salt) }
        respondEnergy(sign)
    }
}

private suspend fun PipelineContext<Unit, ApplicationCall>.ensureSession(
    uin: Long,
    guid: String?
): Session = initSession(uin) ?: run {
    val androidId = fetchGet("android_id", def = "")
    if (androidId.isNullOrEmpty() || guid.isNullOrEmpty()) throw MissingKeyError
    SessionManager.register(EnvData(uin, androidId, guid.lowercase(), "", CONFIG.protocol.qua, CONFIG.protocol.version, CONFIG.protocol.code))
    findSession(uin)
}

private suspend fun PipelineContext<Unit, ApplicationCall>.respondEnergy(sign: ByteArray?) {
    if (sign == null) {
        call.respond(APIResult(-1, "failed", null))
    } else {
        call.respond(APIResult(0, "success", sign.toHexString()))
    }
}

private suspend fun PipelineContext<Unit, ApplicationCall>.energyParams(data: String): String? {
    if (!(data.startsWith("810_") || data.startsWith("812_"))) {
        failure(-2, "data参数不合法")
        return null
    }
    val mode = fetchGet("mode", def = autoMode(data))
    if (mode.isNullOrBlank()) {
        failure(-3, "无法自动决断mode，请主动提供")
        return null
    }
    return mode
}

private fun autoMode(data: String): String = when (data) {
    "810_d", "810_a", "810_f", "810_9" -> "v2"
    "810_2", "810_25", "810_7", "810_24" -> "v1"
    "812_a" -> "v3"
    "812_5" -> "v4"
    else -> ""
}

private suspend fun PipelineContext<Unit, ApplicationCall>.buildSalt(
    mode: String,
    uin: Long,
    data: String
): ByteArray {
    return when (mode) {
    "v1" -> {
        val version = fetchGet("version", err = "lack of version") ?: return EMPTY_BYTE_ARRAY
        val guid = (fetchGet("guid", err = "lack of guid") ?: return EMPTY_BYTE_ARRAY).hex2ByteArray()
        val sub = data.substring(4).toInt(16)
        ByteBuffer.allocate(8 + 2 + guid.size + 2 + version.length + 4).apply {
            putLong(uin)
            putShort(guid.size.toShort())
            put(guid)
            putShort(version.length.toShort())
            put(version.toByteArray())
            putInt(sub)
        }.array()
    }
    "v2" -> {
        val version = fetchGet("version", err = "lack of version") ?: return EMPTY_BYTE_ARRAY
        val guid = (fetchGet("guid", err = "lack of guid") ?: return EMPTY_BYTE_ARRAY).hex2ByteArray()
        val sub = data.substring(4).toInt(16)
        ByteBuffer.allocate(4 + 2 + guid.size + 2 + version.length + 4 + 4).apply {
            putInt(0)
            putShort(guid.size.toShort())
            put(guid)
            putShort(version.length.toShort())
            put(version.toByteArray())
            putInt(sub)
            putInt(0)
        }.array()
    }
    "v3" -> {
        val version = fetchGet("version", err = "lack of version") ?: return EMPTY_BYTE_ARRAY
        val phone = (fetchGet("phone", err = "lack of phone") ?: return EMPTY_BYTE_ARRAY).toByteArray()
        ByteBuffer.allocate(phone.size + 2 + 2 + version.length + 2).apply {
            put(phone)
            putShort(0)
            putShort(version.length.toShort())
            put(version.toByteArray())
            putShort(0)
        }.array()
    }
    "v4" -> {
        val receipt = (fetchGet("receipt", err = "lack of receipt") ?: return EMPTY_BYTE_ARRAY).toByteArray()
        val code = fetchGet("code", err = "lack of code") ?: return EMPTY_BYTE_ARRAY
        val encrypt = Crypt().encrypt(receipt, md5(code))
        ByteBuffer.allocate(receipt.size + 2 + encrypt.size).apply {
            put(receipt)
            putShort(encrypt.size.toShort())
            put(encrypt)
        }.array()
    }
    else -> EMPTY_BYTE_ARRAY
    }
}
