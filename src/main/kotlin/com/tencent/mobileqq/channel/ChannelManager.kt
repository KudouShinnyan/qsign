package com.tencent.mobileqq.channel

import com.github.unidbg.linux.android.dvm.DvmObject
import moe.fuqiuluo.unidbg.QSecVM
import org.slf4j.LoggerFactory
import moe.fuqiuluo.comm.Diagnostics
import moe.fuqiuluo.comm.ENV
import moe.fuqiuluo.comm.VersionProfile

object ChannelManager {
    private val logger = LoggerFactory.getLogger(ChannelManager::class.java)

    fun setChannelProxy(vm: QSecVM, proxy: DvmObject<*>) {
        if (!ENV.is9x(vm.envData.version)) return
        runCatching {
            vm.newInstance("com/tencent/mobileqq/channel/ChannelManager", unique = true)
                .callJniMethod(vm.emulator, "setChannelProxy(Lcom/tencent/mobileqq/channel/ChannelProxy;)V", proxy)
        }.onFailure {
            logger.debug("setChannelProxy 不可用: {}", it.message)
        }
    }

    fun initReport(vm: QSecVM, qua: String, version: String, androidOs: String = "12", brand: String = "Redmi", model: String = "23013RK75C",
                   qimei36: String = vm.global["qimei36"] as? String ?: "", guid: String = vm.global["guid"] as? String ?: "") {
        runCatching {
            vm.newInstance("com/tencent/mobileqq/channel/ChannelManager", unique = true)
                .callJniMethod(vm.emulator, "initReport(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V",
                    qua, version, androidOs, brand + model, qimei36, guid
                )
        }.onFailure {
            vm.newInstance("com/tencent/mobileqq/channel/ChannelManager", unique = true)
                .callJniMethod(vm.emulator, "initReport(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V",
                    qua, version, androidOs, brand + model
                )
        }
    }

    fun onNativeReceive(vm: QSecVM, cmd: String, data: ByteArray, callbackId: Long) {
        if (Diagnostics.versionInfo?.profile == VersionProfile.QVMP) return
        runCatching {
            vm.newInstance("com/tencent/mobileqq/channel/ChannelManager", unique = true)
                .callJniMethod(vm.emulator, "onNativeReceive(Ljava/lang/String;[BZJ)V",
                    cmd, data, true, callbackId)
        }.onFailure {
            logger.debug("onNativeReceive 不可用: {}", it.message)
        }
    }
}
