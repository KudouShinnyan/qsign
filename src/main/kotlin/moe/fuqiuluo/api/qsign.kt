@file:Suppress("UNCHECKED_CAST")

package moe.fuqiuluo.api

import CONFIG
import com.tencent.mobileqq.channel.SsoPacket
import com.tencent.mobileqq.qsec.qsecurity.QSec
import com.tencent.mobileqq.sign.QQSecuritySign
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.util.pipeline.*
import kotlinx.serialization.Serializable
import moe.fuqiuluo.comm.EnvState
import moe.fuqiuluo.ext.*
import moe.fuqiuluo.unidbg.session.SessionManager
import moe.fuqiuluo.comm.ENV
import moe.fuqiuluo.comm.EnvData

fun Routing.sign() {
    get("/sign") {
        val uin = fetchGet("uin") ?: return@get
        val qua = fetchGet("qua", CONFIG.protocol.qua) ?: return@get
        val cmd = fetchGet("cmd") ?: return@get
        val seq = fetchGet("seq")?.toInt() ?: return@get
        val buffer = fetchGet("buffer")?.hex2ByteArray() ?: return@get
        val qimei36 = fetchGet("qimei36", def = "") ?: return@get
        val androidId = fetchGet("android_id", def = "") ?: return@get
        val guid = fetchGet("guid", def = "") ?: return@get

        requestSign(cmd, uin, qua, seq, buffer, qimei36, androidId, guid)
    }

    post("/sign") {
        val param = call.receiveParameters()
        val uin = fetchPost(param, "uin") ?: return@post
        val qua = fetchPost(param, "qua", CONFIG.protocol.qua) ?: return@post
        val cmd = fetchPost(param, "cmd") ?: return@post
        val seq = fetchPost(param, "seq")?.toInt() ?: return@post
        val buffer = fetchPost(param, "buffer")?.hex2ByteArray() ?: return@post
        val qimei36 = fetchPost(param, "qimei36", def = "") ?: return@post
        val androidId = param["android_id"] ?: ""
        val guid = param["guid"] ?: ""

        requestSign(cmd, uin, qua, seq, buffer, qimei36, androidId, guid)
    }
}

@Serializable
private data class Sign(
    val token: String,
    val extra: String,
    val sign: String,
    val o3did: String,
    val requestCallback: List<SsoPacket>
)

private suspend fun PipelineContext<Unit, ApplicationCall>.requestSign(
    cmd: String,
    uin: String,
    qua: String,
    seq: Int,
    buffer: ByteArray,
    qimei36: String,
    androidId: String,
    guid: String
) {
    val qimei = qimei36.lowercase()
    val session = initSession(uin.toLong()) ?: run {
        if (androidId.isEmpty() || guid.isEmpty()) {
            throw MissingKeyError
        }
        SessionManager.register(EnvData(
            uin.toLong(),
            androidId,
            guid.lowercase(),
            qimei,
            qua,
            CONFIG.protocol.version,
            CONFIG.protocol.code
        ))
        findSession(uin.toLong())
    }
    val vm = session.vm
    if (qimei.isNotEmpty()) {
        vm.global["qimei36"] = qimei
    }

    var o3did = ""
    val list = arrayListOf<SsoPacket>()

    EnvState.markSign()
    val sign = session.withRuntime {
        // guest 进程视图随真实请求推进，异常路径也要还原
        EnvState.registerThread(); EnvState.openFd()
        try {
            if (ENV.is9x(vm.envData.version)) {
                runCatching { QSec.getEst(vm)?.let { vm.global["est_data"] = it } }
            }
            QQSecuritySign.getSign(vm, qua, cmd, buffer, seq, uin).value.also {
                o3did = vm.global["o3did"] as? String ?: ""
                val requiredPacket = vm.global["PACKET"] as ArrayList<SsoPacket>
                list.addAll(requiredPacket)
                requiredPacket.clear()
            }
        } finally {
            EnvState.unregisterThread(); EnvState.closeFd()
        }
    }

    if (sign == null) {
        call.respond(APIResult(-1, "failed", null))
    } else {
        call.respond(
            APIResult(
                0, "success", Sign(
                    sign.token.toHexString(),
                    sign.extra.toHexString(),
                    sign.sign.toHexString(), o3did, list
                )
            )
        )
    }
}
