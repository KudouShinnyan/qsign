package com.tencent.mobileqq.fe

import com.github.unidbg.linux.android.dvm.BaseVM
import com.tencent.mobileqq.channel.ChannelManager
import com.tencent.mobileqq.dt.Dtn
import com.tencent.mobileqq.qsec.qsecurity.DeepSleepDetector
import com.tencent.mobileqq.qsec.qsecurity.QSec
import com.tencent.mobileqq.sign.QQSecuritySign
import moe.fuqiuluo.unidbg.QSecVM
import org.slf4j.LoggerFactory
import moe.fuqiuluo.comm.ENV

private val logger = LoggerFactory.getLogger(FEKit::class.java)

object FEKit {
    fun init(vm: QSecVM, uin: String = "0") {
        if ("fekit" in vm.global) return
        vm.global["uin"] = uin

        if ("DeepSleepDetector" !in vm.global) {
            vm.global["DeepSleepDetector"] = DeepSleepDetector()
        }

        vm.tryInit { QQSecuritySign.initSafeMode(vm, false) }
        vm.tryInit { QQSecuritySign.dispatchEvent(vm, "Kicked", uin) }

        val context = (vm.vm as BaseVM)
            .resolveClass("android/content/Context", vm.vm.resolveClass("java/io/File"))
            .newObject(null)

        vm.tryInit { Dtn.initContext(vm, context) }
        vm.tryInit { Dtn.initLog(vm, context, vm.newInstance("com/tencent/mobileqq/fe/IFEKitLog")) }
        vm.tryInit { Dtn.initUin(vm, uin) }
        vm.tryInit { QSec.doSomething(vm, context) }

        vm.tryInit { ChannelManager.setChannelProxy(vm, vm.newInstance("com/tencent/mobileqq/channel/ChannelProxy")) }
        vm.tryInit { ChannelManager.initReport(vm, vm.envData.qua, "6.100.248") }
    }

    private inline fun QSecVM.tryInit(block: () -> Unit) {
        if (!ENV.is9x(envData.version)) {
            block()
        } else {
            runCatching(block).onFailure { logger.debug("初始化入口不可用: {}", it.message) }
        }
    }
}
