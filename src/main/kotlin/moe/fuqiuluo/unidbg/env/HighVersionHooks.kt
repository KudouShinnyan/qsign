package moe.fuqiuluo.unidbg.env

import com.github.unidbg.Emulator
import com.github.unidbg.arm.Arm64Hook
import com.github.unidbg.arm.HookStatus
import com.github.unidbg.arm.context.RegisterContext
import com.github.unidbg.hook.HookListener
import com.github.unidbg.memory.SvcMemory
import moe.fuqiuluo.comm.HighVersionConfig
import org.slf4j.LoggerFactory
import java.security.SecureRandom
import moe.fuqiuluo.comm.Diagnostics

private val hookLogger = LoggerFactory.getLogger("HighVersionHooks")

class HighVersionHooks(private val cfg: HighVersionConfig) {

    private val random = SecureRandom()

    fun asHookListener(): HookListener = object : HookListener {
        override fun hook(svcMemory: SvcMemory, p1: String?, p2: String?, p3: Long): Long {
            val sym = p2 ?: return 0L
            if (!cfg.enabled) return 0L
            val cpu = cfg.fakeCpu

            return when (sym) {
                "uname" -> svcMemory.registerSvc(object : Arm64Hook() {
                    override fun hook(emulator: Emulator<*>): HookStatus {
                        Diagnostics.hit("libc:uname")
                        return try {
                            val addr = emulator.getContext<RegisterContext>().getLongArg(0)
                            val p = emulator.memory.pointer(addr)
                            // struct utsname：6 个字段，每个 __NEW_UTS_LEN+1 = 65 字节
                            listOf(
                                "Linux", "localhost", cpu.unameRelease,
                                cpu.unameVersion, cpu.unameMachine, ""
                            ).forEachIndexed { i, s -> p.setString((i * 65).toLong(), s) }
                            HookStatus.LR(emulator, 0)
                        } catch (e: Exception) {
                            hookLogger.warn("uname 写回失败: {}", e.toString())
                            HookStatus.LR(emulator, -1)
                        }
                    }
                }).peer

                "getcpu" -> svcMemory.registerSvc(object : Arm64Hook() {
                    override fun hook(emulator: Emulator<*>): HookStatus {
                        Diagnostics.hit("libc:getcpu")
                        return try {
                            val c = emulator.getContext<RegisterContext>()
                            val m = emulator.memory
                            val cpuPtr = c.getLongArg(0); val nodePtr = c.getLongArg(1)
                            if (cpuPtr != 0L) m.pointer(cpuPtr).setInt(0L, 0)
                            if (nodePtr != 0L) m.pointer(nodePtr).setInt(0L, 0)
                            HookStatus.LR(emulator, 0)
                        } catch (e: Exception) {
                            HookStatus.LR(emulator, -1)
                        }
                    }
                }).peer

                "getrusage" -> svcMemory.registerSvc(object : Arm64Hook() {
                    override fun hook(emulator: Emulator<*>): HookStatus {
                        Diagnostics.hit("libc:getrusage")
                        return try {
                            val usage = emulator.getContext<RegisterContext>().getLongArg(1)
                            if (usage != 0L) {
                                // struct rusage: timeval x2 + 14 个 long，共 144 字节
                                emulator.memory.pointer(usage).write(0L, ByteArray(144), 0, 144)
                            }
                            HookStatus.LR(emulator, 0)
                        } catch (e: Exception) {
                            HookStatus.LR(emulator, -1)
                        }
                    }
                }).peer

                "getrandom" -> svcMemory.registerSvc(object : Arm64Hook() {
                    override fun hook(emulator: Emulator<*>): HookStatus {
                        Diagnostics.hit("libc:getrandom")
                        return try {
                            val c = emulator.getContext<RegisterContext>()
                            val buf = c.getLongArg(0); val len = c.getIntArg(1)
                            // happy path 仍返回完整 len：so 依赖一次拿满，短读会破坏其状态机。
                            if (buf == 0L || len <= 0 || len > 4096) return HookStatus.LR(emulator, -1)
                            val flags = runCatching { c.getIntArg(2) }.getOrDefault(0)
                            // GRND_NONBLOCK(1) 在熵池充足时与阻塞调用等价，不做 EAGAIN 模拟
                            if (flags and 1 != 0) Diagnostics.hit("libc:getrandom:nonblock")
                            val bytes = ByteArray(len).also { random.nextBytes(it) }
                            emulator.memory.pointer(buf).write(0L, bytes, 0, len)
                            HookStatus.LR(emulator, len.toLong())
                        } catch (e: Exception) {
                            HookStatus.LR(emulator, -1)
                        }
                    }
                }).peer

                "arc4random" -> svcMemory.registerSvc(object : Arm64Hook() {
                    override fun hook(emulator: Emulator<*>): HookStatus {
                        Diagnostics.hit("libc:arc4random")
                        return HookStatus.LR(emulator, random.nextInt().toLong() and 0xffffffffL)
                    }
                }).peer

                "sysconf" -> svcMemory.registerSvc(object : Arm64Hook() {
                    override fun hook(emulator: Emulator<*>): HookStatus {
                        Diagnostics.hit("libc:sysconf")
                        val name = emulator.getContext<RegisterContext>().getIntArg(0)
                        return when (name) {
                            83, 84 -> HookStatus.LR(emulator, 8L)
                            30 -> HookStatus.LR(emulator, 4096L)
                            2 -> HookStatus.LR(emulator, 100L)
                            85 -> HookStatus.LR(emulator, 2855525L)
                            86 -> HookStatus.LR(emulator, 765020L)
                            else -> HookStatus.RET(emulator, p3)
                        }
                    }
                }).peer

                "gethostname" -> svcMemory.registerSvc(object : Arm64Hook() {
                    override fun hook(emulator: Emulator<*>): HookStatus {
                        Diagnostics.hit("libc:gethostname")
                        return try {
                            val c = emulator.getContext<RegisterContext>()
                            emulator.memory.pointer(c.getLongArg(0)).setString(0L, "localhost")
                            HookStatus.LR(emulator, 0)
                        } catch (e: Exception) {
                            HookStatus.LR(emulator, -1)
                        }
                    }
                }).peer

                else -> 0L
            }
        }
    }
}
