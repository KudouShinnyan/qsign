package moe.fuqiuluo.unidbg.vm

import CONFIG
import com.github.unidbg.arm.backend.DynarmicFactory
import com.github.unidbg.arm.backend.KvmFactory
import com.github.unidbg.arm.backend.Unicorn2Factory
import com.github.unidbg.linux.android.dvm.DalvikModule
import com.github.unidbg.linux.android.dvm.DvmClass
import com.github.unidbg.virtualmodule.android.AndroidModule
import org.apache.commons.logging.LogFactory
import org.slf4j.LoggerFactory
import java.io.Closeable
import java.io.File

private val logger = LoggerFactory.getLogger(AndroidVM::class.java)

open class AndroidVM(packageName: String, dynarmic: Boolean, unicorn: Boolean, kvm: Boolean): Closeable {
    internal val emulator = QSignEmulatorBuilder().apply {
        setProcessName(packageName)
        if (dynarmic) addBackendFactory(DynarmicFactory(true))
        if (unicorn) addBackendFactory(Unicorn2Factory(true))
        if (kvm) addBackendFactory(KvmFactory(true))
    }.build()!!
    protected val memory = emulator.memory!!
    internal val vm = emulator.createDalvikVM()!!

    init {
        if (CONFIG.unidbg.debug) {
            System.setProperty("org.apache.commons.logging.Log", "org.apache.commons.logging.impl.SimpleLog")
            System.setProperty("org.apache.commons.logging.simplelog.defaultlog", "debug")
            LogFactory.getFactory()
                .attributeNames.forEach { logger.debug(it.toString()) }
        }
        vm.setVerbose(CONFIG.unidbg.debug)
        val syscall = emulator.syscallHandler
        syscall.isVerbose = CONFIG.unidbg.debug
        syscall.setEnableThreadDispatcher(true)
        AndroidModule(emulator, vm).register(memory)
    }

    fun loadLibrary(soFile: File): DalvikModule {
        val dm = vm.loadLibrary(soFile, false)
        dm.callJNI_OnLoad(emulator)
        return dm
    }

    fun findClass(name: String, vararg interfaces: DvmClass): DvmClass {
        return vm.resolveClass(name, *interfaces)
    }

    override fun close() {
        this.emulator.close()
    }
}
