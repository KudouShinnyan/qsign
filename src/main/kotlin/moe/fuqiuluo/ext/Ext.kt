package moe.fuqiuluo.ext

import io.ktor.http.Parameters
import io.ktor.server.application.*
import io.ktor.server.response.respond
import io.ktor.util.pipeline.PipelineContext
import moe.fuqiuluo.api.APIResult

fun String.hex2ByteArray(): ByteArray {
    require(length % 2 == 0) { "Hex string length must be even." }
    return ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

suspend fun PipelineContext<Unit, ApplicationCall>.fetchGet(
    key: String,
    def: String? = null,
    err: String? = "Parameter '$key' is missing."
): String? = fetchFrom(call.parameters, key, def, err)

suspend fun PipelineContext<Unit, ApplicationCall>.fetchPost(
    params: Parameters,
    key: String,
    def: String? = null,
    err: String? = "Parameter '$key' is missing."
): String? = fetchFrom(params, key, def, err)

private suspend fun PipelineContext<Unit, ApplicationCall>.fetchFrom(
    params: Parameters,
    key: String,
    def: String?,
    err: String?
): String? {
    val value = params[key] ?: def
    if (value == null && err != null) failure(1, err)
    return value
}

suspend fun PipelineContext<Unit, ApplicationCall>.failure(code: Int, msg: String) {
    call.respond(APIResult(code, msg, "failed"))
}
