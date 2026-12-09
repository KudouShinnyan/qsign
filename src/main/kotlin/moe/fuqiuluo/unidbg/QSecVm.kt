package moe.fuqiuluo.unidbg

import com.github.unidbg.Emulator
import com.github.unidbg.arm.Arm64Hook
import com.github.unidbg.arm.HookStatus
import com.github.unidbg.arm.context.RegisterContext
import com.github.unidbg.hook.HookListener
import com.github.unidbg.linux.android.SystemPropertyHook
import com.github.unidbg.linux.android.SystemPropertyProvider
import com.github.unidbg.linux.android.dvm.DvmObject
import com.github.unidbg.memory.SvcMemory
import com.github.unidbg.spi.Loader
import com.tencent.mobileqq.qsec.qsecurity.DeepSleepDetector
import org.slf4j.LoggerFactory
import moe.fuqiuluo.unidbg.env.FileResolver
import moe.fuqiuluo.unidbg.env.HighVersionHooks
import moe.fuqiuluo.unidbg.env.QSecJni
import moe.fuqiuluo.unidbg.vm.AndroidVM
import moe.fuqiuluo.unidbg.vm.GlobalData
import java.io.File
import javax.security.auth.Destroyable
import moe.fuqiuluo.comm.ENV
import moe.fuqiuluo.comm.Diagnostics
import moe.fuqiuluo.comm.EnvData
import moe.fuqiuluo.comm.VersionProfile

private val logger = LoggerFactory.getLogger(QSecVM::class.java)

class QSecVM(
    val coreLibPath: File,
    val envData: EnvData,
    dynarmic: Boolean,
    unicorn: Boolean,
    kvm: Boolean
): Destroyable, AndroidVM(envData.packageName, dynarmic, unicorn, kvm) {
    private var destroy: Boolean = false
    private var isInit: Boolean = false
    internal val global = GlobalData()

    init {
        runCatching {
            val resolver = FileResolver(ENV.resolverSdk, this@QSecVM)
            memory.setLibraryResolver(resolver)

            val loader = memory as? Loader
            if (loader == null) logger.warn("memory 不是 Loader，memcmp 与属性 hook 均未挂载")

            // 高位地址 memcmp：指针超出 4GB 时直接判不相等，避免读未映射内存
            loader?.addHookListener(object : HookListener {
                override fun hook(svcMemory: SvcMemory, p1: String?, p2: String?, p3: Long): Long {
                    if (p2 == "memcmp") {
                        return svcMemory.registerSvc(object : Arm64Hook() {
                            override fun hook(emulator: Emulator<*>): HookStatus {
                                return try {
                                    val context = emulator.getContext<RegisterContext>()
                                    val arg1 = context.getLongArg(0)
                                    val arg2 = context.getLongArg(1)
                                    if (arg1 > 0x100000000L || arg2 > 0x100000000L) {
                                        HookStatus.LR(emulator, -1)
                                    } else {
                                        HookStatus.RET(emulator, p3)
                                    }
                                } catch (ignored: Exception) {
                                    HookStatus.RET(emulator, p3)
                                }
                            }
                        }).peer
                    }
                    return 0L
                }
            })

            // 在 libc 层 hook 属性读取，同时覆盖 JNI 与 popen(getprop) 两条路径
            val propertyHook = SystemPropertyHook(emulator)
            propertyHook.setPropertyProvider(object : SystemPropertyProvider {
                override fun getProperty(key: String): String =
                    ENV.prop(key, envData.version, quiet = true)
            })
            loader?.addHookListener(propertyHook)
            logger.info("环境钩子已挂载: SystemPropertyHook + memcmp (9.x画像={})", ENV.is9x(envData.version))

            emulator.syscallHandler.addIOResolver(resolver)

            val hv = ENV.highVersion
            val active = Diagnostics.versionInfo?.profile ?: VersionProfile.LEGACY
            if (hv.enabled && active.isHigh) {
                loader?.addHookListener(HighVersionHooks(hv).asHookListener())
                logger.info("高版本适配层已挂载 (profile={}, lock_unicorn={})",
                    active, hv.lockUnicorn)
                if (active == VersionProfile.QVMP) {
                    Diagnostics.note("QVMP 档解释器符号: " +
                        (Diagnostics.versionInfo?.qvmpSymbols?.joinToString(",") ?: "?"))
                }
            } else {
                logger.info("高版本适配层未挂载 (profile={})", active)
            }

            vm.setJni(QSecJni(envData, this, global))

            if (envData.packageName == "com.tencent.mobileqq") {
                val deviceSdk = if (ENV.is9x(envData.version))
                    ENV.prop("ro.build.version.sdk", envData.version, quiet = true) else ENV.sdkInt.toString()
                logger.info("QSign-Unidbg 白名单模式 (resolverSdk={}, deviceSdk={})", ENV.resolverSdk, deviceSdk)
                vm.setWhiteMode(true)
                arrayOf(
                    "android/os/Build\$VERSION",
                    "android/content/pm/ApplicationInfo",
                    "com/tencent/mobileqq/fe/IFEKitLog",
                    "com/tencent/mobileqq/channel/ChannelProxy",
                    "com/tencent/mobileqq/fe/FEKit",
                    "com/tencent/mobileqq/qsec/qsecurity/QSec",
                    "com/tencent/mobileqq/qsec/qsecurity/QSecConfig",
                    "com/tencent/mobileqq/sign/QQSecuritySign\$SignResult",
                    "java/lang/String",
                    "com/tencent/mobileqq/qsec/qsecest/QsecEst",
                    "com/tencent/qqprotect/qsec/QSecFramework",
                    "com/tencent/mobileqq/dt/app/Dtc",
                    "android/provider/Settings\$System",
                    "com/tencent/mobileqq/fe/utils/DeepSleepDetector",
                    "com/tencent/mobileqq/dt/model/FEBound",
                    "java/lang/ClassLoader",
                    "java/lang/Thread",
                    "android/content/Context",
                    "android/content/ContentResolver",
                    "java/io/File",
                    "java/lang/Integer",
                    "java/lang/Object",
                    "com/tencent/mobileqq/sign/QQSecuritySign",
                    "com/tencent/mobileqq/channel/ChannelManager",
                    "com/tencent/mobileqq/dt/Dtn",
                    "com/tencent/mobileqq/qsec/qsecdandelionsdk/Dandelion",
                    "com/tencent/mobileqq/qsec/qsecprotocol/ByteData",
                    "com/tencent/mobileqq/qsec/qseccodec/SecCipher",
                    "java/util/ArrayList",
                    "android/os/Process",
                    "dalvik/system/BaseDexClassLoader",
                    "android/content/pm/IPackageManager\$Stub",
                    "android/os/ServiceManager",
                    "android/os/IBinder",
                ).forEach {
                    vm.addFilterClass(it)
                }
            } else {
                vm.addFilterClass("com/tencent/mobileqq/dt/Dc")
                vm.addFilterClass("com/tencent/mobileqq/dt/Dte")
            }
        }.onFailure {
            logger.error("VM 初始化失败", it)
        }
    }

    fun init() {
        if (isInit) return
        runCatching {
            coreLibPath.resolve("libpoxy.so").let {
                if (it.exists()) {
                    loadLibrary(it)
                }
            }
            loadLibrary(coreLibPath.resolve("libfekit.so"))
            global["DeepSleepDetector"] = DeepSleepDetector()
            this.isInit = true
        }.onFailure {
            logger.error("加载 libfekit.so 失败", it)
            Diagnostics.record(it)
            throw it
        }
    }

    fun newInstance(name: String, value: Any? = null, unique: Boolean = false): DvmObject<*> {
        if (unique && name in global) {
            return global[name] as DvmObject<*>
        }
        val obj = findClass(name).newObject(value)
        if (unique) {
            global[name] = obj
        }
        return obj
    }

    override fun isDestroyed(): Boolean = destroy

    override fun destroy() {
        if (isDestroyed) return
        this.destroy = true
        this.close()
    }
}
