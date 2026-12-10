package moe.fuqiuluo.api

import CONFIG
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import moe.fuqiuluo.ext.failure
import moe.fuqiuluo.ext.fetchGet
import moe.fuqiuluo.unidbg.session.SessionManager
import moe.fuqiuluo.comm.EnvData

fun Routing.register() {
    get("/register") {
        val uin = fetchGet("uin")?.toLong() ?: return@get
        val androidId = fetchGet("android_id") ?: return@get
        val guid = (fetchGet("guid") ?: return@get).lowercase()
        val qimei36 = (fetchGet("qimei36", def = "") ?: "").lowercase()
        val key = fetchGet("key") ?: return@get
        val qua = fetchGet("qua", CONFIG.protocol.qua) ?: return@get
        val version = fetchGet("version", CONFIG.protocol.version) ?: return@get
        val code = fetchGet("code", CONFIG.protocol.code) ?: return@get

        val hasRegister = uin in SessionManager
        if (key == CONFIG.key) {
            SessionManager.register(EnvData(uin, androidId, guid, qimei36, qua, version, code))
            if (hasRegister) {
                call.respond(APIResult(0, "The QQ has already loaded an instance; the device profile has been refreshed.", ""))
            } else {
                call.respond(APIResult(0, "Instance loaded successfully.", ""))
            }
        } else {
            throw WrongKeyError
        }
    }

    get("/destroy") {
        val uin = fetchGet("uin")?.toLong() ?: return@get
        val key = fetchGet("key") ?: return@get

        if (key == CONFIG.key) {
            if (uin in SessionManager) {
                SessionManager.close(uin)
                call.respond(APIResult(0, "Instance destroyed successfully.", ""))
            } else {
                failure(1, "Instance does not exist.")
            }
        } else {
            throw WrongKeyError
        }
    }
}
