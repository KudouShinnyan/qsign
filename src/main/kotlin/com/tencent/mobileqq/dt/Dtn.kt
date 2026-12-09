package com.tencent.mobileqq.dt

import com.github.unidbg.linux.android.dvm.DvmObject
import moe.fuqiuluo.unidbg.QSecVM
import org.slf4j.LoggerFactory

private val dtnLogger = LoggerFactory.getLogger(Dtn::class.java)

object Dtn {
    fun initContext(vm: QSecVM, context: DvmObject<*>) {
        val dtn = vm.newInstance("com/tencent/mobileqq/dt/Dtn", unique = true)
        val filesDir = "/data/user/0/${vm.envData.packageName}/files/5463306EE50FE3AA"
        val attempts = listOf<() -> Unit>(
            { dtn.callJniMethod(vm.emulator, "initContext(Landroid/content/Context;)V", context) },
            { dtn.callJniMethod(vm.emulator, "initContext(Landroid/content/Context;Ljava/lang/String;)V", context, filesDir) },
            { dtn.callJniMethod(vm.emulator, "initNativeContext(Landroid/content/Context;Ljava/lang/String;)V", context, filesDir) },
        )
        for (attempt in attempts) {
            if (runCatching(attempt).isSuccess) return
        }
        dtnLogger.debug("initContext 无可用入口")
    }

    fun initLog(vm: QSecVM, context: DvmObject<*>, logger: DvmObject<*>) {
        val dtn = vm.newInstance("com/tencent/mobileqq/dt/Dtn", unique = true)
        val attempts = listOf<() -> Unit>(
            { dtn.callJniMethod(vm.emulator, "initLog(Lcom/tencent/mobileqq/fe/IFEKitLog;)V", logger) },
            { dtn.callJniMethod(vm.emulator, "initNativeLog(Landroid/content/Context;Lcom/tencent/mobileqq/fe/IFEKitLog;)V", context, logger) },
        )
        for (attempt in attempts) {
            if (runCatching(attempt).isSuccess) return
        }
        dtnLogger.debug("initLog 无可用入口")
    }

    fun initUin(vm: QSecVM, uin: String) {
        vm.newInstance("com/tencent/mobileqq/dt/Dtn", unique = true)
            .callJniMethod(vm.emulator, "initUin(Ljava/lang/String;)V", uin)
    }
}
