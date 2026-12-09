@file:OptIn(ExperimentalSerializationApi::class)
package moe.fuqiuluo.comm

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.io.File
import java.time.LocalDate

private val envLogger = LoggerFactory.getLogger("EnvConfig")

// 档位隔离：LEGACY 只读 properties；9.x 基线、归一化与自检仅在 HIGH / QVMP 生效。
@Serializable
data class EnvConfig(
    var resolverSdk: Int = 23,
    var sdkInt: Int = 26,
    var targetSdkVersion: Int = 29,
    var packageInstallFolder: String = "/data/app/~~vbcRLwPxS0GyVfqT-nCYrQ==/\${packageName}-xJKJPVp9lorkCgR_w5zhyA==",
    var screenSize: String = "[800,1217]",
    var density: String = "1.3125",
    var storage: String = "137438953471",
    var ime: String = "com.netease.nemu_vinput.nemu/com.android.inputmethodcommon.SoftKeyboard",
    var screenSize9x: String = "[1440,3200]",
    var density9x: String = "3.5",
    var storage9x: String = "256018739200",
    var ime9x: String = "com.android.inputmethod.latin/.LatinIME",
    var virtualRoot: String = "",
    var strictProp: Boolean = false,
    var strictMethod: Boolean = false,
    var normalize9x: Boolean = true,
    @kotlinx.serialization.SerialName("trace_reads")
    var traceReads: Boolean = false,
    @kotlinx.serialization.SerialName("persist_sessions")
    var persistSessions: Boolean = true,
    @kotlinx.serialization.SerialName("session_store")
    var sessionStore: String = "sessions.json",
    var uid: Int = 10281,
    var uid9x: Int = 10001,
    var properties: Map<String, String> = DEFAULT_PROPERTIES,
    var systemProperties: Map<String, String> = DEFAULT_SYSTEM_PROPERTIES,
    var properties9x: Map<String, String> = DEFAULT_PROPERTIES_9X,
    var dtcResponses: Map<String, String> = DEFAULT_DTC_RESPONSES,
    var dtcResponses9x: Map<String, String> = DEFAULT_DTC_RESPONSES_9X,
    @kotlinx.serialization.SerialName("high_version_adapt")
    var highVersion: HighVersionConfig = HighVersionConfig(),
) {
    fun is9x(version: String): Boolean =
        Diagnostics.versionInfo?.profile?.isHigh ?: version.startsWith("9.")

    fun prop(key: String, version: String = "", quiet: Boolean = false): String {
        Diagnostics.read("prop", key)
        val high = is9x(version)
        val raw = if (high) {
            listOf(properties9x, DEFAULT_PROPERTIES_9X, DEFAULT_PROPERTIES_9X_BASE, properties)
                .firstNotNullOfOrNull { it[key] } ?: fallback("prop", key, quiet)
        } else {
            properties[key] ?: fallback("prop", key, quiet)
        }
        return if (high) normalize(key, raw) else raw
    }

    fun sysProp(key: String, version: String = ""): String {
        Diagnostics.read("sysprop", key)
        val raw = systemProperties[key] ?: fallback("systemGetSafe", key)
        return if (is9x(version)) normalize("sys:$key", raw) else raw
    }

    fun uidFor(version: String): Int = if (is9x(version)) uid9x else uid

    fun dtc(signature: String, version: String = ""): String? =
        if (is9x(version)) dtcResponses9x[signature] ?: dtcResponses[signature]
        else dtcResponses[signature]
    fun installFolder(packageName: String): String =
        packageInstallFolder.replace("\${packageName}", packageName)

    fun screenSizeFor(version: String): String = if (is9x(version)) screenSize9x else screenSize
    fun densityFor(version: String): String = if (is9x(version)) density9x else density
    fun storageFor(version: String): String = if (is9x(version)) storage9x else storage
    fun imeFor(version: String): String = if (is9x(version)) ime9x else ime

    private fun normalize(key: String, raw: String): String {
        if (!normalize9x) return raw
        return when (key) {
            "ro.build.version.security_patch" -> if (isPatch(raw)) raw else "2023-11-01"
            "ro.build.version.release" -> if (raw in setOf("10", "11", "12", "13", "14")) raw else "14"
            "ro.build.description" -> if (raw.contains(" 14 ") || raw.contains(":14/")) raw else "shennong-user 14 UKQ1.230804.001 V816.0.9.0.UNBCNXM release-keys"
            "ro.boot.verifiedbootstate" -> if (raw.lowercase() in setOf("green", "yellow", "orange", "red")) raw else "green"
            "sys:persist.sys.timezone" -> if (raw == "-1" || raw.isBlank() || raw == "null") "Asia/Shanghai" else raw
            "sys:http.agent" -> if (raw.contains("114514") || raw.contains("O11019") || raw.contains("Android 10") || raw.contains("QKQ1.190825.002")) "Dalvik/2.1.0 (Linux; U; Android 14; 23116PN5BC Build/UKQ1.230804.001)" else raw
            "sys:os.version" -> if (raw in setOf("3.18.79", "4.19.157-perf", "4.19.157-perf-g9611a0b8") || raw.isBlank()) "6.1.25-android14-11" else raw
            else -> raw
        }
    }

    private fun isPatch(v: String): Boolean = runCatching {
        LocalDate.parse(v).year in 2015..2030
    }.getOrDefault(false)

    fun consistencyIssues(version: String): List<String> {
        if (!is9x(version)) return listOf("[档位] LEGACY 沿用原始画像")
        val out = ArrayList<String>()
        val patch = properties9x["ro.build.version.security_patch"]
            ?: DEFAULT_PROPERTIES_9X_BASE["ro.build.version.security_patch"] ?: ""
        if (!isPatch(patch)) out += "[已归一] security_patch=$patch 非法日期 -> ${normalize("ro.build.version.security_patch", patch)}"
        val tzSys = systemProperties["persist.sys.timezone"] ?: ""
        val tzProp = properties["persist.sys.timezone"] ?: ""
        if (tzSys == "-1" || tzSys != tzProp) out += "[已归一] timezone 两条路径 $tzProp / $tzSys -> ${sysProp("persist.sys.timezone", version)}"
        val agent = systemProperties["http.agent"] ?: ""
        if (agent.contains("114514") || agent.contains("O11019") || agent.contains("Android 10") || agent.contains("QKQ1.190825.002")) out += "[已归一] http.agent -> ${normalize("sys:http.agent", agent)}"
        val osVer = systemProperties["os.version"] ?: ""
        if (osVer in setOf("3.18.79", "4.19.157-perf", "4.19.157-perf-g9611a0b8") || osVer.isBlank()) out += "[已归一] os.version -> ${normalize("sys:os.version", osVer)}"
        if (ime9x.contains("nemu", true) || ime9x.contains("mumu", true)) out += "[已归一] 9.x 输入法含模拟器特征"
        out += "[画像] 23116PN5BC / shennong / SM8650 / Android 14"
        return out
    }

    private fun fallback(where: String, key: String, quiet: Boolean = false): String {
        val msg = "未配置的环境键 [$where] $key，返回空值。可在 qsign.json 的 properties / properties9x / systemProperties 中补齐。"
        if (strictProp) error(msg)
        if (!quiet) envLogger.warn(msg)
        return ""
    }

    companion object {
        // LEGACY 基线，逐字保留。
        val DEFAULT_PROPERTIES: Map<String, String> = mapOf(
            "ro.build.id" to "TKQ1.220905.001",
            "ro.build.display.id" to "TKQ1.220905.001 test-keys",
            "ro.build.fingerprint" to "Xiaomi/mondrian/mondrian:12/TKQ1.220905.001/V14.0.18.0.CNMLGB:user/release-keys",
            "ro.build.product" to "mondrian",
            "ro.product.device" to "mondrian",
            "ro.product.name" to "mondrian",
            "ro.product.model" to "22041211AC",
            "ro.product.board" to "taro",
            "ro.product.manufacturer" to "Xiaomi",
            "ro.product.brand" to "Redmi",
            "ro.product.cpu.abi" to "arm64-v8a",
            "ro.product.cpu.abilist" to "arm64-v8a, armeabi-v7a, armeabi",
            "ro.product.locale" to "zh-CN",
            "ro.bootloader" to "unknown",
            "ro.boot.container" to "",
            "ro.hardware" to "qcom",
            "ro.build.version.incremental" to "V14.0.18.0.CNMLGB",
            "ro.build.version.release" to "8.0",
            "ro.build.version.sdk" to "26",
            "ro.build.version.codename" to "REL",
            "ro.build.version.all_codenames" to "REL",
            "ro.build.version.base_os" to "",
            "ro.build.version.security_patch" to "2077-2-29",
            "ro.build.version.preview_sdk" to "0",
            "ro.build.expect.bootloader" to "",
            "ro.build.expect.baseband" to "",
            "ro.vendor.build.fingerprint" to "",
            "ro.build.type" to "user",
            "ro.build.tags" to "release-keys",
            "ro.build.user" to "",
            "ro.build.host" to "build",
            "ro.build.date" to "",
            "ro.build.date.utc" to "1673390476",
            "ro.build.description" to "mondrian-user 12 TKQ1.220905.001 release-keys",
            "ro.build.flavor" to "full_miui_64-user",
            "ro.build.characteristics" to "default",
            "ro.treble.enabled" to "true",
            "ro.debuggable" to "0",
            "ro.kernel.qemu" to "0",
            "ro.config.ringtone" to "Ring_Synth_04.ogg",
            "net.bt.name" to "Android",
            "persist.sys.timezone" to "Asia/Shanghai",
            "ro.bluetooth.address" to "",
            "ro.msgproxy.sendmsg" to "",
            "ro.synclogic.SyncLogic.SyncFirstView" to "",
            "ro.boot.hardware" to "qcom",
            "ro.vivo.oem.name" to "",
        )

        val DEFAULT_PROPERTIES_9X_BASE: Map<String, String> = DEFAULT_PROPERTIES + mapOf(
            "ro.build.id" to "UKQ1.230804.001",
            "ro.build.display.id" to "UKQ1.230804.001 test-keys",
            "ro.build.fingerprint" to "Xiaomi/shennong/shennong:14/UKQ1.230804.001/V816.0.9.0.UNBCNXM:user/release-keys",
            "ro.vendor.build.fingerprint" to "Xiaomi/shennong/shennong:14/UKQ1.230804.001/V816.0.9.0.UNBCNXM:user/release-keys",
            "ro.build.product" to "shennong",
            "ro.product.device" to "shennong",
            "ro.product.name" to "shennong",
            "ro.product.board" to "pineapple",
            "ro.board.platform" to "pineapple",
            "ro.hardware" to "qcom",
            "ro.boot.hardware" to "qcom",
            "ro.product.manufacturer" to "Xiaomi",
            "ro.product.brand" to "Xiaomi",
            "ro.product.model" to "23116PN5BC",
            "ro.soc.model" to "SM8650",
            "ro.soc.id" to "506",
            "ro.build.version.incremental" to "V816.0.9.0.UNBCNXM",
            "ro.build.version.release" to "14",
            "ro.build.version.sdk" to "34",
            "ro.build.version.security_patch" to "2023-11-01",
            "ro.build.date.utc" to "1700524800",
            "ro.build.description" to "shennong-user 14 UKQ1.230804.001 V816.0.9.0.UNBCNXM release-keys",
            "ro.build.flavor" to "missi_phone_cn_only64-user",
            "gsm.version.baseband" to "MPSS.DE.5.0-CN-Nov 21 2023-12:56:06,MPSS.DE.5.0-CN-Nov 21 2023-12:56:06",
            "ro.boot.verifiedbootstate" to "green",
            "ro.recovery_id" to "",
        )

        val DEFAULT_PROPERTIES_9X: Map<String, String> = mapOf(
            "ro.build.version.sdk" to "34",
            "ro.product.model" to "23116PN5BC",
            "ro.product.manufacturer" to "Xiaomi",
            "ro.product.brand" to "Xiaomi",
            "ro.product.device" to "shennong",
            "ro.product.board" to "pineapple",
            "ro.board.platform" to "pineapple",
            "ro.hardware" to "qcom",
            "ro.soc.model" to "SM8650",
            "ro.soc.id" to "506",
            "gsm.version.baseband" to "MPSS.DE.5.0-CN-Nov 21 2023-12:56:06,MPSS.DE.5.0-CN-Nov 21 2023-12:56:06",
            "ro.boot.verifiedbootstate" to "green",
            "ro.recovery_id" to "",
        )

        private const val DTC_BLUETOOTH_KEY =
            "com/tencent/mobileqq/dt/app/Dtc->getBluetoothInfo()Ljava/lang/String;"

        private const val DTC_BLUETOOTH_INFO =
            "Bluetooth Status\n" +
            "  enabled: false\n" +
            "  state: OFF\n" +
            "  address: null\n" +
            "  name: Xiaomi 23116PN5BC\n" +
            "  time since enabled: 00:00:00.000\n" +
            "\nEnable log:\n" +
            "\nBluetooth crashed 0 times\n" +
            "\n0 BLE apps registered\n" +
            "\nBluetoothManagerService:\n" +
            "  mEnable:false\n  mQuietEnable:false\n" +
            "  mEnableExternal:false\n  mQuietEnableExternal:false\n" +
            "\nBluetooth Service not connected"

        val DEFAULT_DTC_RESPONSES: Map<String, String> = mapOf(
            "com/tencent/mobileqq/dt/app/Dtc->mmQsecKVValue(Ljava/lang/String;)Ljava/lang/String;" to "1",
            "com/tencent/mobileqq/dt/app/Dtc->getLoginUins(Ljava/lang/String;)Ljava/lang/String;" to "0",
            "com/tencent/mobileqq/dt/app/Dtc->getBatteryCap(Ljava/lang/String;)Ljava/lang/String;" to "5000",
            "com/tencent/mobileqq/dt/app/Dtc->getNetworkInterfaceNames()Ljava/lang/String;" to "wlan0,rmnet_data0",
            DTC_BLUETOOTH_KEY to DTC_BLUETOOTH_INFO,
        )

        val DEFAULT_DTC_RESPONSES_9X: Map<String, String> = mapOf(
            "com/tencent/mobileqq/dt/app/Dtc->getBatteryCap(Ljava/lang/String;)Ljava/lang/String;" to "4880",
            DTC_BLUETOOTH_KEY to DTC_BLUETOOTH_INFO.replace("Xiaomi 23116PN5BC", "Xiaomi 14 Pro"),
        )

        val DEFAULT_SYSTEM_PROPERTIES: Map<String, String> = mapOf(
            "user.locale" to "zh-CN",
            "http.agent" to "Dalvik/2.1.0 (Linux; U; Android 10; 23116PN5BC Build/QKQ1.190825.002)",
            "java.vm.version" to "2.1.0",
            "os.version" to "4.19.157-perf",
            "persist.sys.timezone" to "Asia/Shanghai",
            "java.runtime.version" to "0.9",
            "java.boot.class.path" to "/system/framework/core-oj.jar:/system/framework/core-libart.jar:/system/framework/conscrypt.jar:/system/frameworkhttp.jar:/system/framework/bouncycastle.jar:/system/framework/apache-xml.jar:/system/framework/legacy-test.jar:/system/framework/ext.jar:/system/framework/framework.jar:/system/framework/telephony-common.jar:/system/frameworkoip-common.jar:/system/framework/ims-common.jar:/system/framework/org.apache.http.legacy.boot.jar:/system/framework/android.hidl.base-V1.0-java.jar:/system/framework/android.hidl.manager-V1.0-java.jar:/system/framework/mediatek-common.jar:/system/framework/mediatek-framework.jar:/system/framework/mediatek-telephony-common.jar:/system/framework/mediatek-telephony-base.jar:/system/framework/mediatek-ims-common.jar:/system/framework/mediatek-telecom-common.jar:/system/framework/mediatek-cta.jar",
        )
    }
}

var ENV: EnvConfig = EnvConfig()

fun loadEnv(baseDir: File) {
    val file = listOfNotNull(baseDir.resolve("qsign.json"), baseDir.parentFile?.resolve("qsign.json"))
        .firstOrNull { it.exists() }
    ENV = if (file != null) {
        Json { ignoreUnknownKeys = true; isLenient = true }
            .decodeFromString<EnvConfig>(file.readText())
            .also { envLogger.info("环境配置已加载: {}", file.absolutePath) }
    } else {
        EnvConfig().also { envLogger.info("未找到 qsign.json，使用内置默认环境") }
    }
}
