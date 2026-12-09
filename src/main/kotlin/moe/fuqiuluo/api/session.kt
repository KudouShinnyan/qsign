@file:OptIn(DelicateCoroutinesApi::class)
package moe.fuqiuluo.api

import CONFIG
import kotlinx.coroutines.*
import moe.fuqiuluo.unidbg.session.Session
import moe.fuqiuluo.unidbg.session.SessionManager

fun initSession(uin: Long): Session? {
    return SessionManager.get(uin) ?: if (!CONFIG.autoRegister) {
        throw SessionNotFoundError
    } else {
        null
    }
}

fun findSession(uin: Long): Session {
    val session = SessionManager.get(uin)
    if (session != null) return session
    if (uin !in SessionManager) throw SessionNotFoundError
    return SessionManager.recreate(uin) ?: throw WorkerBusyError
}

internal inline fun <T> Session.withRuntime(crossinline action: () -> T): T? {
    // 异常路径也要归还 WorkerPool
    return try {
        action()
    } finally {
        pool.release(this)
    }
}
