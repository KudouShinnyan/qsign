package moe.fuqiuluo.unidbg.session

import BASE_PATH
import CONFIG
import com.github.unidbg.worker.WorkerPool
import com.github.unidbg.worker.WorkerPoolFactory
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.fuqiuluo.api.BlackListError
import moe.fuqiuluo.comm.ENV
import moe.fuqiuluo.comm.EnvData
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private val sessionLogger = LoggerFactory.getLogger("SessionManager")

@Serializable
private data class SessionStoreEntry(
    val uin: Long,
    val envData: EnvData,
    val submitted: Boolean,
)

object SessionManager {
    private val workerPoolMap = ConcurrentHashMap<Long, WorkerPool>()
    private val envDataByUin = ConcurrentHashMap<Long, EnvData>()
    private val submittedUins = ConcurrentHashMap.newKeySet<Long>()
    private val storeLock = Any()

    fun closeAll() {
        workerPoolMap.values.forEach { runCatching { it.close() } }
        workerPoolMap.clear()
        envDataByUin.clear()
        submittedUins.clear()
    }

    fun get(uin: Long): Session? {
        if (uin !in this) return null
        val envData = envDataByUin[uin] ?: return null
        val key = if (CONFIG.shareToken) 0L else uin
        if (!workerPoolMap.containsKey(key)) {
            runCatching { createPool(envData) }.getOrElse { return null }
        }
        val pool = workerPoolMap[key] ?: return null
        return pool.borrow<Session?>(60 * 1000L, TimeUnit.MILLISECONDS)
            .also { syncRuntime(it, uin, envData) }
    }

    operator fun contains(uin: Long) = envDataByUin.containsKey(uin)

    fun register(envData: EnvData) {
        if (CONFIG.blackList?.contains(envData.uin) == true) throw BlackListError
        val previous = envDataByUin[envData.uin]
        if (previous != null && previous != envData) submittedUins.remove(envData.uin)
        if (envData.uin in this && !CONFIG.shareToken) {
            workerPoolMap.remove(envData.uin)?.let { runCatching { it.close() } }
        }

        envDataByUin[envData.uin] = envData
        val key = if (CONFIG.shareToken) 0L else envData.uin
        if (workerPoolMap.containsKey(key)) {
            persist()
            return
        }
        createPool(envData)
        persist()
    }

    fun recreate(uin: Long): Session? {
        val envData = envDataByUin[uin] ?: return null
        return runCatching {
            val key = if (CONFIG.shareToken) 0L else uin
            workerPoolMap.remove(key)?.let { runCatching { it.close() } }
            createPool(envData)
            get(uin)
        }.onFailure { sessionLogger.warn("Session recreate failed: {}", it.toString()) }
            .getOrNull()
    }

    fun close(uin: Long) {
        envDataByUin.remove(uin)
        submittedUins.remove(uin)
        if (CONFIG.shareToken) {
            if (envDataByUin.isEmpty()) {
                workerPoolMap.remove(0)?.let { runCatching { it.close() } }
            }
        } else {
            workerPoolMap.remove(uin)?.let { runCatching { it.close() } }
        }
        persist()
    }

    fun markSubmitted(uin: Long) {
        if (!persistenceEnabled() || uin !in this) return
        submittedUins.add(uin)
        persist()
    }

    fun restore() {
        if (!persistenceEnabled()) return
        val file = storeFile()
        if (!file.exists()) return
        runCatching {
            val entries = Json { ignoreUnknownKeys = true; isLenient = true }
                .decodeFromString<List<SessionStoreEntry>>(file.readText())
            entries.forEach { entry ->
                if (CONFIG.blackList?.contains(entry.uin) == true) return@forEach
                val data = entry.envData
                if (data.version != CONFIG.protocol.version) {
                    data.qua = CONFIG.protocol.qua
                    data.version = CONFIG.protocol.version
                    data.code = CONFIG.protocol.code
                    data.packageName = CONFIG.protocol.packageName ?: "com.tencent.mobileqq"
                }
                envDataByUin[entry.uin] = data
                if (entry.submitted) submittedUins.add(entry.uin) else submittedUins.remove(entry.uin)
            }
            sessionLogger.info("Session store restored: {} uin(s) from {}", entries.size, file.absolutePath)
        }.onFailure { sessionLogger.warn("Session store restore failed: {}", it.toString()) }
    }

    private fun createPool(envData: EnvData) {
        val key = if (CONFIG.shareToken) 0L else envData.uin
        workerPoolMap[key] = WorkerPoolFactory.create({ pool ->
            Session(envData, pool, submittedUins.contains(envData.uin))
        }, CONFIG.count)
    }

    private fun syncRuntime(session: Session?, uin: Long, envData: EnvData) {
        if (session == null) return
        val vm = session.vm
        vm.envData?.apply {
            this.uin = uin
            androidId = envData.androidId
            guid = envData.guid
            qimei36 = envData.qimei36
            qua = envData.qua
            version = envData.version
            code = envData.code
            packageName = envData.packageName
        }
        vm.global["qimei36"] = envData.qimei36.lowercase()
        vm.global["guid"] = envData.guid.lowercase()
        if (!persistenceEnabled()) return
        if (submittedUins.contains(uin)) {
            vm.global["HAS_SUBMIT"] = true
        } else {
            vm.global.remove("HAS_SUBMIT")
        }
    }

    private fun persistenceEnabled(): Boolean =
        ENV.persistSessions && runCatching { ENV.is9x(CONFIG.protocol.version) }.getOrDefault(false)

    private fun storeFile(): File {
        val configured = ENV.sessionStore.ifBlank { "sessions.json" }
        val file = File(configured)
        return if (file.isAbsolute) file else BASE_PATH.resolve(configured).normalize()
    }

    private fun persist() {
        if (!persistenceEnabled()) return
        synchronized(storeLock) {
            runCatching {
                val file = storeFile()
                val tmp = File(file.absolutePath + ".tmp")
                file.parentFile?.mkdirs()
                val entries = envDataByUin.entries
                    .sortedBy { it.key }
                    .map { SessionStoreEntry(it.key, it.value, submittedUins.contains(it.key)) }
                tmp.writeText(Json { prettyPrint = true }.encodeToString(entries))
                runCatching {
                    Files.move(
                        tmp.toPath(), file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
                    )
                }.getOrElse {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }.onFailure { sessionLogger.warn("Session store write failed: {}", it.toString()) }
        }
    }
}
