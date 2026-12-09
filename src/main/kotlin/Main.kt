import com.tencent.mobileqq.dt.model.FEBound
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.Json
import moe.fuqiuluo.api.*
import moe.fuqiuluo.comm.*
import moe.fuqiuluo.unidbg.session.SessionManager
import org.slf4j.LoggerFactory
import java.io.File

lateinit var CONFIG: QSignConfig
lateinit var BASE_PATH: File
private val logger = LoggerFactory.getLogger("Main")

private val API_LIST = arrayOf(
    Routing::index,
    Routing::sign,
    Routing::energy,
    Routing::submit,
    Routing::requestToken,
    Routing::register
)

private fun parseArgs(args: Array<String>): Map<String, String> =
    args.mapNotNull {
        val raw = it.removePrefix("--").removePrefix("-")
        if ('=' !in raw) null else raw.substringBefore('=') to raw.substringAfter('=')
    }.toMap()

fun main(args: Array<String>) {
    val opts = parseArgs(args)
    val baseDir = File(opts["basePath"] ?: error("Lack of basePath."))
    BASE_PATH = baseDir
    require(
        baseDir.isDirectory &&
            baseDir.resolve("libfekit.so").exists() &&
            baseDir.resolve("config.json").exists() &&
            baseDir.resolve("dtconfig.json").exists()
    ) { "The base path is invalid, perhaps it is not a directory or something is missing inside." }

    FEBound.initAssertConfig(baseDir)
    logger.info("FEBond sum = {}", FEBound.checkCurrent())
    CONFIG = Json { ignoreUnknownKeys = true }
        .decodeFromString<QSignConfig>(baseDir.resolve("config.json").readText())
        .apply { checkIllegal() }
    loadEnv(baseDir)
    logger.info("Load Package = {}", CONFIG.protocol)

    val hv = ENV.highVersion
    val info = detectVersionProfile(
        version = CONFIG.protocol.version,
        soFile = baseDir.resolve("libfekit.so"),
        force = hv.profile.takeUnless { it.equals("auto", ignoreCase = true) },
    )
    Diagnostics.versionInfo = info
    Diagnostics.note("detect: ${info.summary()}")
    Diagnostics.envConsistency = ENV.consistencyIssues(CONFIG.protocol.version).joinToString(" | ")
    Diagnostics.envMode = if (ENV.is9x(CONFIG.protocol.version)) "9x-profile(LEGACY untouched)" else "legacy-original"
    logger.info("环境一致性: mode={}, issues={}", Diagnostics.envMode, Diagnostics.envConsistency)
    SessionManager.restore()

    if (hv.enabled && info.profile == VersionProfile.QVMP) {
        if (hv.lockUnicorn) {
            CONFIG.unidbg.unicorn = true
            CONFIG.unidbg.dynarmic = false
        }
        if (hv.forceCountOne) CONFIG.count = 1
        Diagnostics.note("QVMP 后端策略: unicorn=${CONFIG.unidbg.unicorn}, dynarmic=${CONFIG.unidbg.dynarmic}, count=${CONFIG.count}")
    }

    val engine = embeddedServer(Netty, host = CONFIG.server.host, port = CONFIG.server.port, module = Application::init)
    Runtime.getRuntime().addShutdownHook(Thread {
        runCatching { SessionManager.closeAll() }
        runCatching { engine.stop(1_000, 2_000) }
        logger.info("qsign 已停止")
        // 等 worker 线程退出，避免 JVM 销毁阶段残留 native 线程
        Thread.sleep(1_000)
    })
    engine.start(wait = true)
}

fun Application.init() {
    install(ContentNegotiation) {
        json(Json { prettyPrint = true; isLenient = true; ignoreUnknownKeys = true })
    }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            if (CONFIG.unidbg.debug) cause.printStackTrace()
            Diagnostics.record(cause)
            logger.error("API {} 失败", call.request.uri, cause)
            call.respond(APIResult(1, cause.message ?: cause.javaClass.name, call.request.uri))
        }
    }
    routing {
        API_LIST.forEach { it(this) }
        get("/diagnose") { call.respond(APIResult(0, "ok", Diagnostics.snapshot())) }
    }
}
