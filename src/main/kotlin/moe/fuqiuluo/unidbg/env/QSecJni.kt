@file:Suppress("UNCHECKED_CAST")

package moe.fuqiuluo.unidbg.env

import CONFIG
import com.github.unidbg.linux.android.dvm.*
import com.github.unidbg.linux.android.dvm.array.ArrayObject
import com.tencent.mobileqq.channel.SsoPacket
import com.tencent.mobileqq.dt.model.FEBound
import com.tencent.mobileqq.qsec.qsecurity.DeepSleepDetector
import com.tencent.mobileqq.sign.QQSecuritySign
import kotlinx.coroutines.sync.Mutex
import moe.fuqiuluo.comm.EnvState
import moe.fuqiuluo.ext.toHexString
import moe.fuqiuluo.unidbg.QSecVM
import moe.fuqiuluo.unidbg.vm.GlobalData
import moe.fuqiuluo.utils.md5
import org.slf4j.LoggerFactory
import java.io.File
import java.security.SecureRandom
import java.util.*
import kotlin.collections.ArrayList
import kotlin.random.Random
import kotlin.random.nextInt
import moe.fuqiuluo.comm.ENV
import moe.fuqiuluo.comm.Diagnostics
import moe.fuqiuluo.comm.EnvData
import moe.fuqiuluo.utils.qBase64

private val logger = LoggerFactory.getLogger(QSecJni::class.java)

typealias BytesObject = com.github.unidbg.linux.android.dvm.array.ByteArray

class QSecJni(
    val envData: EnvData,
    val vm: QSecVM,
    val global: GlobalData
) : AbstractJni() {
    /** 所有「设备固定项」都从这个种子派生：跨请求、跨重启稳定，不同账号不同 */
    private val deviceSeed = EnvState.deviceSeed(envData.uin, envData.androidId, envData.guid)
    private val is9x = ENV.is9x(envData.version)

    private fun trace(signature: String?) {
        if (signature != null) Diagnostics.read("jni", signature)
    }
    override fun getStaticIntField(vm: BaseVM, dvmClass: DvmClass, signature: String): Int {
        trace(signature)
        if (signature == "android/os/Build\$VERSION->SDK_INT:I") {
            if (is9x) {
                val sdk = ENV.prop("ro.build.version.sdk", envData.version, quiet = true).toIntOrNull()
                if (sdk != null) return sdk
            }
            return ENV.sdkInt
        }
        return super.getStaticIntField(vm, dvmClass, signature)
    }

    override fun getIntField(vm: BaseVM, dvmObject: DvmObject<*>, signature: String): Int {
        trace(signature)
        if (signature == "android/content/pm/ApplicationInfo->targetSdkVersion:I") {
            return ENV.targetSdkVersion
        }
        return super.getIntField(vm, dvmObject, signature)
    }

    override fun callVoidMethodV(vm: BaseVM, dvmObject: DvmObject<*>, signature: String, vaList: VaList) {
        trace(signature)
        if (signature == "com/tencent/mobileqq/fe/IFEKitLog->i(Ljava/lang/String;ILjava/lang/String;)V") {
            val tag = vaList.getObjectArg<StringObject>(0)
            val msg = vaList.getObjectArg<StringObject>(2)
            logger.info("{} info: {}", tag.value, msg.value)
            return
        }
        if (signature == "com/tencent/mobileqq/fe/IFEKitLog->e(Ljava/lang/String;ILjava/lang/String;)V") {
            val tag = vaList.getObjectArg<StringObject>(0)
            val msg = vaList.getObjectArg<StringObject>(2)
            logger.error("{} error: {}", tag.value, msg.value)
            return
        }
        if (signature == "com/tencent/mobileqq/fe/IFEKitLog->d(Ljava/lang/String;ILjava/lang/String;)V") {
            logger.debug("{} debug: {}", vaList.getObjectArg<StringObject>(0).value, vaList.getObjectArg<StringObject>(2).value)
            return
        }
        if (signature == "com/tencent/mobileqq/channel/ChannelProxy->sendMessage(Ljava/lang/String;[BJ)V"
            || signature == "com/tencent/mobileqq/channel/ChannelProxy->sendMessageInner(Ljava/lang/String;[BJ)V") {
            val cmd = vaList.getObjectArg<StringObject>(0).value
            val data = vaList.getObjectArg<BytesObject>(1).value
            val callbackId = vaList.getLongArg(2)
            val hex = data.toHexString()

            if (callbackId == -1L) return

            logger.debug("uin = {}, id = {}, sendPacket(cmd = {}, data = {})", global["uin"], callbackId, cmd, hex)
            (global["PACKET"] as ArrayList<SsoPacket>).add(SsoPacket(cmd, hex, callbackId))
            (global["mutex"] as Mutex).also { if (it.isLocked) it.unlock() }
            return
        }

        if (signature == "com/tencent/mobileqq/qsec/qsecurity/QSec->updateO3DID(Ljava/lang/String;)V") {
            val o3did = vaList.getObjectArg<StringObject>(0).value
            global["o3did"] = o3did
            return
        }

        if (signature == "com/tencent/secprotocol/ByteData->putUping(IIILjava/lang/Object;)V") {
            return
        }

        super.callVoidMethodV(vm, dvmObject, signature, vaList)
    }

    override fun getStaticObjectField(vm: BaseVM, dvmClass: DvmClass, signature: String): DvmObject<*> {
        trace(signature)
        if (signature == "com/tencent/mobileqq/qsec/qsecurity/QSecConfig->business_uin:Ljava/lang/String;") {
            return StringObject(vm, global["uin"] as String)
        }
        if (signature == "com/tencent/mobileqq/qsec/qsecurity/QSecConfig->business_seed:Ljava/lang/String;") {
            return StringObject(vm, global["seed"] as? String ?: "")
        }
        if (signature == "com/tencent/mobileqq/qsec/qsecurity/QSecConfig->business_guid:Ljava/lang/String;") {
            return StringObject(vm, global["guid"] as? String ?: "")
        }
        if (signature == "com/tencent/mobileqq/qsec/qsecurity/QSecConfig->business_o3did:Ljava/lang/String;") {
            return StringObject(vm, global["o3did"] as? String ?: "")
        }
        if (signature == "com/tencent/mobileqq/qsec/qsecurity/QSecConfig->business_q36:Ljava/lang/String;") {
            return StringObject(vm, global["qimei36"] as? String ?: "")
        }
        if (signature == "com/tencent/mobileqq/qsec/qsecurity/QSecConfig->business_qua:Ljava/lang/String;") {
            return StringObject(vm, this.vm.envData.qua)
        }
        return super.getStaticObjectField(vm, dvmClass, signature)
    }

    override fun getObjectField(vm: BaseVM, dvmObject: DvmObject<*>, signature: String): DvmObject<*> {
        trace(signature)
        if (signature == "android/content/pm/ApplicationInfo->nativeLibraryDir:Ljava/lang/String;") {
            return StringObject(
                vm,
                ENV.installFolder(envData.packageName) + "/lib/arm64"
            )
        }
        return super.getObjectField(vm, dvmObject, signature)
    }

    override fun setObjectField(vm: BaseVM, dvmObject: DvmObject<*>, signature: String, value: DvmObject<*>) {
        trace(signature)
        if (signature == "com/tencent/mobileqq/sign/QQSecuritySign\$SignResult->token:[B") {
            val data = value.value as ByteArray
            (dvmObject as QQSecuritySign.SignResultObject).setToken(data)
            return
        }
        if (signature == "com/tencent/mobileqq/sign/QQSecuritySign\$SignResult->extra:[B") {
            val data = value.value as ByteArray
            (dvmObject as QQSecuritySign.SignResultObject).setExtra(data)
            return
        }
        if (signature == "com/tencent/mobileqq/sign/QQSecuritySign\$SignResult->sign:[B") {
            val data = value.value as ByteArray
            (dvmObject as QQSecuritySign.SignResultObject).setSign(data)
            return
        }
        super.setObjectField(vm, dvmObject, signature, value)
    }

    override fun callIntMethodV(vm: BaseVM, dvmObject: DvmObject<*>, signature: String, vaList: VaList): Int {
        trace(signature)
        if ("java/lang/String->hashCode()I" == signature) {
            return (dvmObject.value as String).hashCode()
        }
        return super.callIntMethodV(vm, dvmObject, signature, vaList)
    }

    override fun callStaticObjectMethodV(
        vm: BaseVM,
        dvmClass: DvmClass,
        signature: String,
        vaList: VaList
    ): DvmObject<*> {
        trace(signature)
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->mmKVValue(Ljava/lang/String;)Ljava/lang/String;") {
            return StringObject(
                vm, when (val key = vaList.getObjectArg<StringObject>(0).value) {
                    "TuringRiskID-TuringCache-20230511" -> ""
                    "o3_switch_Xwid", "o3_xwid_switch" -> global["o3_switch_Xwid"] as? String ?: "1"
                    "MQQ_SP_DEVICETOKEN_DID_DEVICEIDUUID_202207072241" ->
                        if (is9x) EnvState.stableUuid(deviceSeed, "deviceTokenUuid") + "|" + this.vm.envData.version
                        else UUID.randomUUID().toString() + "|" + this.vm.envData.version

                    "DeviceToken-oaid-V001", "DeviceToken-MODEL-XX-V001",
                    "DeviceToken-ANDROID-ID-V001" ->
                        if (is9x) EnvState.stableHex(deviceSeed, "deviceToken", 16) else ""
                    "DeviceToken-qimei36-V001" ->
                        if (is9x) EnvState.stableHex(deviceSeed, "deviceToken", 16) else global["qimei36"] as? String ?: ""
                    "DeviceToken-APN-V001", "DeviceToken-TuringCache-V001",
                    "DeviceToken-MAC-ADR-V001", "DeviceToken-wifissid-V001" -> "-1"

                    "SensorList-20231221" -> if (is9x) EnvState.stableHex(deviceSeed, "SensorList", 16)
                        else md5(System.currentTimeMillis().toString() + "NI MAMA BAOZHA").toHexString()
                    "FONT-LIST-20231221" -> if (is9x) EnvState.stableHex(deviceSeed, "FONT-LIST", 16)
                        else md5(System.currentTimeMillis().toString() + "NI MAMA BAOZHA2").toHexString()
                    "kO3WhiteCmdListKey" -> ""
                    "USB-ST-20231221" -> if (is9x) "none" else "mtp,adb"
                    "SIM-ST-20231221" -> if (is9x) "1" else "0"
                    "SDCRAD-INFO-20231221" -> if (is9x) "1" else "-1"
                    "LOCKGUARD-INFO-20231221" -> if (is9x) "0" else "1"
                    "ASSIST-LIST-20231221", "ASSIST-OPENED-20231221" -> "[]"
                    "ASSIST-ST-20231221" -> if (is9x) "0" else "1"
                    "SYSTEM_STARTTIME-20240104" -> if (is9x) (EnvState.bootWallMs() - 86_400_000L).toString()
                        else (System.currentTimeMillis() - 123456).toString()

                    "o3_sign_duration_20251016" -> "10"
                    "o3_sign_enable_20251016" -> "1"
                    "o3_sign_sample_20251016" -> "1"
                    "v_c_d_t_t_202521291719" -> "1"
                    else -> { logger.warn("未知 mmKVValue 键: {}", key); "" }
                }
            )
        }
        if (signature == "android/provider/Settings\$System->getString(Landroid/content/ContentResolver;Ljava/lang/String;)Ljava/lang/String;") {
            val key = vaList.getObjectArg<StringObject>(1).value
            if (key == "android_id") {
                return StringObject(vm, envData.androidId.lowercase())
            }
        }
        if (signature == "com/tencent/mobileqq/fe/utils/DeepSleepDetector->getCheckResult()Ljava/lang/String;") {
            val result = (global["DeepSleepDetector"] as DeepSleepDetector).getCheckResult()
            return StringObject(vm, result.toString())
        }
        if (signature == "com/tencent/mobileqq/dt/model/FEBound->transform(I[B)[B") {
            val mode = vaList.getIntArg(0)
            val data = vaList.getObjectArg<DvmObject<*>>(1).value as ByteArray
            val result = FEBound.transform(mode, data)
            if (mode == 1)
                logger.debug("FEBound.transform({}) => {}", data.toHexString(), result?.toHexString())
            return BytesObject(vm, result)
        }
        if (signature == "java/lang/ClassLoader->getSystemClassLoader()Ljava/lang/ClassLoader;") {
            return vm.resolveClass("java/lang/ClassLoader")
                .newObject(ClassLoader.getSystemClassLoader())
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->getPropSafe(Ljava/lang/String;)Ljava/lang/String;") {
            val key = vaList.getObjectArg<StringObject>(0).value
            return StringObject(vm, ENV.prop(key, envData.version))
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->getAppVersionName(Ljava/lang/String;)Ljava/lang/String;") {
            return StringObject(
                vm, when (val key = vaList.getObjectArg<StringObject>(0).value) {
                    "empty" -> this.vm.envData.version
                    else -> { logger.warn("未知 getAppVersionName 键: {}", key); CONFIG.protocol.version }
                }
            )
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->getAppVersionCode(Ljava/lang/String;)Ljava/lang/String;") {
            return StringObject(
                vm, when (val key = vaList.getObjectArg<StringObject>(0).value) {
                    "empty" -> this.vm.envData.code
                    else -> { logger.warn("未知 getAppVersionCode 键: {}", key); CONFIG.protocol.code }
                }
            )
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->getAppInstallTime(Ljava/lang/String;)Ljava/lang/String;") {
            return StringObject(
                vm, when (val key = vaList.getObjectArg<StringObject>(0).value) {
                    "empty" -> if (is9x) (EnvState.bootWallMs() - 86_400_000L * 21).toString()
                        else (System.currentTimeMillis() - 10000).toString()
                    else -> { logger.warn("未知 getAppInstallTime 键: {}", key); if (is9x) (EnvState.bootWallMs() - 86_400_000L * 21).toString() else "0" }
                }
            )
        }
        if (
            signature == "com/tencent/mobileqq/dt/app/Dtc->getDensity(Ljava/lang/String;)Ljava/lang/String;" ||
            signature == "com/tencent/mobileqq/dt/app/Dtc->getFontDpi(Ljava/lang/String;)Ljava/lang/String;"
        ) {
            return StringObject(
                vm, when (val key = vaList.getObjectArg<StringObject>(0).value) {
                    "empty" -> ENV.densityFor(envData.version)
                    else -> { logger.warn("未知 getDensity 键: {}", key); ENV.densityFor(envData.version) }
                }
            )
        }
        if ("com/tencent/mobileqq/dt/app/Dtc->getScreenSize(Ljava/lang/String;)Ljava/lang/String;" == signature) {
            return StringObject(vm, ENV.screenSizeFor(envData.version))
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->getStorage(Ljava/lang/String;)Ljava/lang/String;") {
            return StringObject(vm, ENV.storageFor(envData.version))
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->systemGetSafe(Ljava/lang/String;)Ljava/lang/String;"
            || signature == "com/tencent/mobileqq/dt/app/Dtc->systemGetsafe(Ljava/lang/String;)Ljava/lang/String;") {
            val key = vaList.getObjectArg<StringObject>(0).value
            return StringObject(vm, ENV.sysProp(key, envData.version))
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->getIME(Ljava/lang/String;)Ljava/lang/String;") {
            return StringObject(vm, ENV.imeFor(envData.version))
        }

        if (signature == "java/lang/Thread->currentThread()Ljava/lang/Thread;") {
            return vm.resolveClass("java/lang/Thread").newObject(null)
        }

        if (signature == "com/tencent/mobileqq/qsec/qsecest/QsecEst->p(Landroid/content/Context;I)Ljava/lang/String;") {
            val id = vaList.getIntArg(1)
            return StringObject(vm, when (id) {
                0 -> if (is9x) ENV.prop("ro.build.version.sdk", envData.version, quiet = true).ifEmpty { "26" } else "26"
                1 -> "k1"
                23 -> "8"
                25 -> "0.0.12"
                26 -> "90721e0b3a587f77503b6abedd960c2e".uppercase()
                27 -> "0"
                28 -> envData.packageName
                31 -> "0"
                41 -> if (is9x) ENV.highVersion.fakeCpu.hardware else ""
                42 -> "WiFi"
                43 -> envData.packageName
                44 -> if (is9x) "765020" else "1919810"
                45 -> if (is9x) ENV.storageFor(envData.version) else "114514"
                46 -> "0"
                47 -> "0"
                48 -> "0"
                49 -> "0"
                50 -> if (is9x) EnvState.stableHex(deviceSeed, "est50", 8) else "1145141919"
                51 -> envData.version
                52 -> envData.code
                68 -> "0"
                70 -> "java.agent"
                80, 71 -> "Asia/Shanghai"
                72 -> if (is9x) ENV.screenSizeFor(envData.version).removeSurrounding("[", "]") else "800,1217"
                73 -> if (is9x) ENV.prop("ro.build.version.release", envData.version) else "8.0"
                74 -> "200"
                75 -> if (is9x) (EnvState.stableHex(deviceSeed, "est75", 4).toLong(16) % 500000L).toString() else Random.nextInt(0 .. 500000).toString()
                76 -> "1,20,50"
                77 -> if (is9x) ENV.storageFor(envData.version) else "107407736832"
                78 -> "0"
                79 -> "1.1.2"
                81 -> "zh"
                82 -> if (is9x) "90721E0B3A587F77503B6ABEDD960C2E" else "90721e0b3aaa7f77503b6abedd960c2e".uppercase()
                83 -> "0"
                86 -> if (is9x) EnvState.stableHex(deviceSeed, "est86", 16) else fun(): String {
                    val data = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray()
                    val secureRandom = SecureRandom()
                    val sb = StringBuilder(32)
                    for (i2 in 0 until 32) sb.append(data[secureRandom.nextInt(data.size)])
                    return sb.toString()
                }()
                87 -> "0"
                88 -> "0"
                89 -> System.currentTimeMillis().toString()
                in 90 .. 105 -> "0"
                else -> { logger.warn("未知 QSecEstInfo ID: {}", id); "0" }
            })
        }

        if ("com/tencent/secprotocol/t/s->c(Landroid/content/Context;)Ljava/lang/String;" == signature) {
            return StringObject(vm, envData.packageName)
        }

        if ("com/tencent/secprotocol/t/s->d(Landroid/content/Context;)Ljava/lang/String;" == signature) {
            return StringObject(vm, "90721e0b3a587f77503b6abedd960c2e".uppercase())
        }

        if (signature == "com/tencent/mobileqq/dt/app/Dtc->getAndroidID(Ljava/lang/String;)Ljava/lang/String;") {
            return StringObject(vm, envData.androidId.lowercase())
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->mmQsecKVValueBytes(Ljava/lang/String;)[B") {
            return BytesObject(vm, byteArrayOf())
        }

        val dtcValue = ENV.dtc(signature, envData.version)
        if (dtcValue != null) return StringObject(vm, dtcValue)

        if ("com/tencent/mobileqq/dt/app/Dtc->getUid(Ljava/lang/String;)Ljava/lang/String;" == signature) {
            return StringObject(vm, ENV.uidFor(envData.version).toString())
        }
        if ("com/tencent/mobileqq/dt/app/Dtc->getApkPath(Ljava/lang/String;)Ljava/lang/String;" == signature) {
            val pkg = vaList.getObjectArg<StringObject>(0)?.value ?: ""
            return StringObject(vm, if (pkg == envData.packageName || pkg == "com.tencent.mobileqq") {
                "${ENV.installFolder(envData.packageName)}/base.apk"
            } else "")
        }
        if ("com/tencent/mobileqq/dt/app/Dtc->getDisplayInfo(Ljava/lang/String;)Ljava/lang/String;" == signature) {
            val parts = ENV.screenSizeFor(envData.version).removeSurrounding("[", "]").split(",")
            return StringObject(vm, when (vaList.getObjectArg<StringObject>(0)?.value ?: "") {
                "width" -> if (is9x) parts.getOrElse(0) { "1080" } else "1080"
                "height" -> if (is9x) parts.getOrElse(1) { "2160" } else "2160"
                "density", "scaledDensity" -> if (is9x) ENV.densityFor(envData.version) else "3.0"
                "densityDpi" -> if (is9x) (ENV.densityFor(envData.version).toDoubleOrNull()?.times(160)?.toInt() ?: 480).toString() else "480"
                "xdpi", "ydpi" -> "403.0"
                else -> ""
            })
        }

        if (!ENV.strictMethod && (signature.startsWith("com/tencent/mobileqq/fe/FEKit->")
                || signature.startsWith("com/tencent/mobileqq/channel/ChannelProxy->")
                || signature.startsWith("com/tencent/mobileqq/dt/app/Dtc->"))) {
            logger.debug("未补环境的新版方法 {}，暂返回空值；可在 qsign.json 打开 strictMethod 复现原始报错", signature)
            return if (signature.endsWith(")[B")) BytesObject(vm, byteArrayOf()) else StringObject(vm, "")
        }
        return super.callStaticObjectMethodV(vm, dvmClass, signature, vaList)
    }

    override fun callStaticIntMethodV(vm: BaseVM?, dvmClass: DvmClass?, signature: String?, vaList: VaList?): Int {
        trace(signature)
        if ("android/os/Process->myUid()I" == signature) {
            return ENV.uidFor(envData.version)
        }
        return super.callStaticIntMethodV(vm, dvmClass, signature, vaList)
    }

    override fun callStaticBooleanMethodV(
        vm: BaseVM,
        dvmClass: DvmClass,
        signature: String,
        vaList: VaList
    ): Boolean {
        trace(signature)
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->checkAppInstalled(Ljava/lang/String;)Z") {
            return when (vaList.getObjectArg<StringObject>(0)?.value ?: "") {
                "com.kugou.android", "com.tencent.mm", "com.tencent.androidqqmail", "com.qqgame.hlddz" -> true
                "com.android.chrome", "com.android.vending", "com.google.android.gms",
                "com.xiaomi.market", "com.miui.home", "com.android.settings",
                "com.tencent.mobileqq", "com.tencent.mtt", "com.baidu.BaiduMap",
                "com.taobao.taobao", "com.jingdong.app.mall", "com.sina.weibo",
                "com.netease.cloudmusic", "com.bilibili.app.in", "com.zhihu.android" -> is9x
                "com.tencent.map", "com.riotgames.league.wildrift" -> false
                else -> false
            }
        }
        if (signature.endsWith("->isRooted()Z") || signature.endsWith("->isDebug()Z")) {
            return false
        }
        return super.callStaticBooleanMethodV(vm, dvmClass, signature, vaList)
    }

    override fun callStaticVoidMethodV(vm: BaseVM, dvmClass: DvmClass, signature: String, vaList: VaList) {
        trace(signature)
        if (signature == "com/tencent/mobileqq/fe/utils/DeepSleepDetector->stopCheck()V") {
            if ("DeepSleepDetector" in global) {
                (global["DeepSleepDetector"] as DeepSleepDetector).stopped = true
            }
            return
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->mmKVSaveValue(Ljava/lang/String;Ljava/lang/String;)V"
            || signature == "com/tencent/mobileqq/dt/app/Dtc->mmKVQsecSaveValue(Ljava/lang/String;Ljava/lang/String;)V") {
            val key = vaList.getObjectArg<StringObject>(0).value
            val value = vaList.getObjectArg<StringObject>(1).value
            global[key] = value
            return
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->mmKVSaveValue(Ljava/lang/String;[B)V"
            || signature == "com/tencent/mobileqq/dt/app/Dtc->mmKVQsecSaveValue(Ljava/lang/String;[B)V") {
            val key = vaList.getObjectArg<StringObject>(0).value
            global[key] = vaList.getObjectArg<BytesObject>(1).value
            return
        }
        if (signature == "com/tencent/mobileqq/dt/app/Dtc->saveList(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V") {
            return
        }
        super.callStaticVoidMethodV(vm, dvmClass, signature, vaList)
    }

    override fun callObjectMethodV(
        vm: BaseVM,
        dvmObject: DvmObject<*>,
        signature: String,
        vaList: VaList
    ): DvmObject<*>? {
        trace(signature)
        if (signature == "android/content/Context->getApplicationInfo()Landroid/content/pm/ApplicationInfo;") {
            return vm.resolveClass("android/content/pm/ApplicationInfo").newObject(null)
        }
        if (signature == "android/content/Context->getFilesDir()Ljava/io/File;") {
            return vm.resolveClass("android/content/Context")
                .also {
                    it.superClass = vm.resolveClass("java/io/File").apply {
                        this.superClass = it
                    }
                }
                .newObject(File("/data/user/0/${envData.packageName}/files"))
        }
        if (signature == "android/content/Context->getContentResolver()Landroid/content/ContentResolver;") {
            return vm.resolveClass("android/content/ContentResolver")
                .newObject(null)
        }
        if (signature == "android/content/pm/PackageManager->queryIntentServices(Landroid/content/Intent;I)Ljava/util/List;") {
            return vm.resolveClass("java/util/List").newObject(ArrayList<Nothing>())
        }
        if (signature == "android/content/Intent->addCategory(Ljava/lang/String;)Landroid/content/Intent;") {
            return dvmObject
        }
        if (signature == "java/io/File->getPackageResourcePath()Ljava/lang/String;") {
            return StringObject(vm, "${ENV.installFolder(envData.packageName)}/base.apk")
        }
        if (signature == "android/content/Context->getPackageResourcePath()Ljava/lang/String;") {
            return StringObject(vm, "${ENV.installFolder(envData.packageName)}/base.apk")
        }
        if (signature == "android/content/Context->getPackageName()Ljava/lang/String;") {
            return StringObject(vm, envData.packageName)
        }
        if (signature == "java/lang/ClassLoader->loadClass(Ljava/lang/String;)Ljava/lang/Class;") {
            val name = vaList.getObjectArg<StringObject>(0).value
            val loader = dvmObject.value as ClassLoader
            try {
                return vm
                    .resolveClass("java/lang/Class")
                    .newObject(loader.loadClass(name))
            } catch (e: ClassNotFoundException) {
                vm.throwException(
                    vm
                        .resolveClass("java.lang.ClassNotFoundException")
                        .newObject(e)
                )
            }
            return vm
                .resolveClass("java/lang/Class")
                .newObject(null)
        }
        if ("java/lang/Thread->getStackTrace()[Ljava/lang/StackTraceElement;" == signature) {
            return ArrayObject()
        }
        if ("com/tencent/mobileqq/qsec/qsecurity/QSec->getEstInfo()Ljava/lang/String;" == signature) {
            val est = global["est_data"] as? com.github.unidbg.linux.android.dvm.array.ByteArray
            return if (est == null || est.value == null) {
                StringObject(vm, "e_null")
            } else {
                val byteArray = est.value
                val b64 = qBase64(byteArray)
                StringObject(vm, b64)
            }
        }
        if ("android/content/Context->getExternalFilesDir(Ljava/lang/String;)Ljava/io/File;" == signature) {
            return vm.resolveClass("java/io/File")
                .newObject(File("/mnt/sdcard"))
        }
        if ("android/content/Context->toString()Ljava/lang/String;" == signature) {
            return StringObject(vm, dvmObject.value.toString())
        }
        // 取不到值时返回 null，交由 so 走 fallback
        if ("android/content/ContentResolver->acquireContentProviderClient(Ljava/lang/String;)Landroid/content/ContentProviderClient;" == signature
            || "android/content/pm/PackageManager->getPackageGids(Ljava/lang/String;)[I" == signature
            || "android/content/pm/IPackageManager->getPackageGids(Ljava/lang/String;II)[I" == signature
            || "java/lang/VMClassLoader->findLoadedClass(Ljava/lang/ClassLoader;Ljava/lang/String;)Ljava/lang/Class;" == signature) {
            logger.debug("补环境：{} 返回 null", signature)
            return null
        }
        return super.callObjectMethodV(vm, dvmObject, signature, vaList)
    }

    override fun acceptMethod(dvmClass: DvmClass, signature: String, isStatic: Boolean): Boolean {
        trace(signature)
        if (signature == "com/tencent/mobileqq/qsec/qsecest/QsecEst->p(Landroid/content/Context;I)Ljava/lang/String;"
            && envData.packageName == "com.tencent.mobileqq") {
            return false
        }
        if (signature == "com/tencent/qqprotect/qsec/QSecFramework->goingUp(JJJJLjava/lang/Object;Ljava/lang/Object;[Ljava/lang/Object;[Ljava/lang/Object;)I"
            && envData.packageName == "com.tencent.mobileqq") {
            return false
        }
        if (CONFIG.unidbg.debug) {
            logger.debug("Accept {} {}", if (isStatic) "static" else "", signature)
        }
        return super.acceptMethod(dvmClass, signature, isStatic)
    }

    override fun newObjectV(vm: BaseVM, dvmClass: DvmClass, signature: String, vaList: VaList): DvmObject<*> {
        trace(signature)
        if (signature == "java/io/File-><init>(Ljava/lang/String;)V") {
            val path = vaList.getObjectArg<StringObject>(0).value
            return vm
                .resolveClass("java/io/File")
                .newObject(File(path))
        }
        if (signature == "com/tencent/mobileqq/sign/QQSecuritySign\$SignResult-><init>()V") {
            return QQSecuritySign.SignResultObject(vm)
        }
        if (signature == "android/content/Intent-><init>(Ljava/lang/String;)V") {
            return vm
                .resolveClass("android/content/Intent")
                .newObject(hashMapOf("action" to (vaList.getObjectArg(0) as StringObject).value))
        }
        return super.newObjectV(vm, dvmClass, signature, vaList)
    }

    override fun callBooleanMethodV(
        vm: BaseVM,
        dvmObject: DvmObject<*>,
        signature: String,
        vaList: VaList
    ): Boolean {
        trace(signature)
        if (signature == "java/io/File->canRead()Z") {
            val file = dvmObject.value as File
            if (
                file.toString() == "\\data\\data\\${envData.packageName}\\.." ||
                file.toString() == "/data/data/${envData.packageName}/.." ||
                file.toString() == "/data/data/" ||
                file.toString() == "/data/data"
            ) {
                return false
            }
        }
        return super.callBooleanMethodV(vm, dvmObject, signature, vaList)
    }

}
