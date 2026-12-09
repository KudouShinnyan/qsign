package moe.fuqiuluo.api

import com.tencent.mobileqq.channel.ChannelManager
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import moe.fuqiuluo.ext.fetchGet
import moe.fuqiuluo.ext.hex2ByteArray
import moe.fuqiuluo.unidbg.session.SessionManager

fun Routing.submit() {
    get("/submit") {
        val uin = fetchGet("uin")?.toLong() ?: return@get
        val cmd = fetchGet("cmd") ?: return@get
        val callbackId = fetchGet("callback_id")?.toLong() ?: return@get
        val buffer = (fetchGet("buffer") ?: return@get).hex2ByteArray()

        val session = findSession(uin)

        session.withRuntime {
            ChannelManager.onNativeReceive(session.vm, cmd, buffer, callbackId)
            session.vm.global["HAS_SUBMIT"] = true
        }
        SessionManager.markSubmitted(uin)

        call.respond(APIResult(0, "submit success", ""))
    }
}
