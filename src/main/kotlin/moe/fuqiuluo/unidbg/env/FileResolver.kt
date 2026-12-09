package moe.fuqiuluo.unidbg.env

import com.github.unidbg.Emulator
import com.github.unidbg.file.FileResult
import com.github.unidbg.file.linux.AndroidFileIO
import com.github.unidbg.linux.android.AndroidResolver
import com.github.unidbg.linux.file.ByteArrayFileIO
import com.github.unidbg.linux.file.DirectoryFileIO
import com.github.unidbg.linux.file.SimpleFileIO
import com.github.unidbg.unix.UnixEmulator
import moe.fuqiuluo.comm.EnvState
import moe.fuqiuluo.ext.hex2ByteArray
import moe.fuqiuluo.unidbg.QSecVM
import moe.fuqiuluo.unidbg.env.files.fetchCpuInfo
import moe.fuqiuluo.unidbg.env.files.fetchMemInfo
import moe.fuqiuluo.unidbg.env.files.fetchStat
import moe.fuqiuluo.unidbg.env.files.fetchStatus
import org.slf4j.LoggerFactory
import java.io.File
import java.util.UUID
import moe.fuqiuluo.comm.ENV
import moe.fuqiuluo.comm.Diagnostics

private val logger = LoggerFactory.getLogger(FileResolver::class.java)

class FileResolver(
    sdk: Int,
    val vm: QSecVM
): AndroidResolver(sdk) {
    private val tmpFilePath = vm.coreLibPath
    private val uuid = UUID.randomUUID()

    init {
        for (s in arrayOf("stdin", "stdout", "stderr")) {
            tmpFilePath.resolve(s).also {
                if (it.exists()) it.delete()
            }
        }
    }

    override fun resolve(emulator: Emulator<AndroidFileIO>, path: String, oflags: Int): FileResult<AndroidFileIO>? {
        Diagnostics.read("file", path)
        val result = super.resolve(emulator, path, oflags)
        if (result == null || !result.isSuccess) {
            return this.resolve(emulator, path, oflags, result)
        }
        return result
    }

    private fun ok(path: String, oflags: Int, text: String): FileResult<AndroidFileIO> =
        FileResult.success(ByteArrayFileIO(oflags, path, text.toByteArray()))

    private fun resolve(emulator: Emulator<AndroidFileIO>, path: String, oflags: Int, def: FileResult<AndroidFileIO>?): FileResult<AndroidFileIO>? {
        if (ENV.virtualRoot.isNotEmpty()) {
            val real = File(ENV.virtualRoot, path.removePrefix("/"))
            if (real.exists() && real.isFile) {
                return FileResult.success(SimpleFileIO(oflags, real, path))
            }
        }

        val high = ENV.highVersion.enabled && Diagnostics.versionInfo?.profile?.isHigh == true
        if (high) {
            resolveHigh(emulator, path, oflags)?.let { return it }
        }

        if (path == "stdin" || path == "stdout" || path == "stderr") {
            return FileResult.success(SimpleFileIO(oflags, tmpFilePath.resolve(path).also {
                if (!it.exists()) it.createNewFile()
            }, path))
        }

        if (path == "/data/data/com.tencent.tim/lib/libwtecdh.so") {
            return FileResult.failed(UnixEmulator.ENOENT)
        }

        if (path == "/proc/sys/kernel/random/boot_id") {
            return FileResult.success(ByteArrayFileIO(oflags, path, uuid.toString().toByteArray()))
        }
        if (path == "/proc/self/status" || path == "/proc/${emulator.pid}/status") {
            val status = fetchStatus(emulator.pid, ENV.uidFor(vm.envData.version), high)
            return FileResult.success(ByteArrayFileIO(oflags, path, status.toByteArray()))
        }
        if (path == "/proc/stat") {
            return FileResult.success(ByteArrayFileIO(oflags, path, fetchStat(high)))
        }
        if (path == "/proc/meminfo") {
            return FileResult.success(ByteArrayFileIO(oflags, path, fetchMemInfo(high)))
        }
        if (path == "/proc/cpuinfo") {
            val fakeCpu = if (high) ENV.highVersion.fakeCpu else null
            return FileResult.success(ByteArrayFileIO(oflags, path, fetchCpuInfo(fakeCpu, high)))
        }
        if (path == "/dev/__properties__") {
            return FileResult.success(DirectoryFileIO(oflags, path,
                DirectoryFileIO.DirectoryEntry(true, "properties_serial"),
            ))
        }

        if (path == "/proc/self/maps" || path == "/proc/${emulator.pid}/maps") {
            return FileResult.success(ByteArrayFileIO(oflags, path, byteArrayOf()))
        }

        if (path == "/system/lib") {
            return FileResult.success(DirectoryFileIO(oflags, path,
                DirectoryFileIO.DirectoryEntry(true, "libhwui.so"),
            ))
        }

        if (path == "/data/data/${vm.envData.packageName}") {
            return FileResult.success(DirectoryFileIO(oflags, path,
                DirectoryFileIO.DirectoryEntry(false, "files"),
                DirectoryFileIO.DirectoryEntry(false, "shared_prefs"),
                DirectoryFileIO.DirectoryEntry(false, "cache"),
                DirectoryFileIO.DirectoryEntry(false, "code_cache"),
            ))
        }

        if (path == "/dev/urandom" ||
            path == "/data/local/su" ||
            path == "/data/local/bin/su" ||
            path == "/data/local/xbin/su" ||
            path == "/sbin/su" ||
            path == "/su/bin/su" ||
            path == "/system/bin/su" ||
            path == "/system/bin/.ext/su" ||
            path == "/system/bin/failsafe/su" ||
            path == "/system/sd/xbin/su" ||
            path == "/system/usr/we-need-root/su" ||
            path == "/system/xbin/su" ||
            path == "/cache/su" ||
            path == "/data/su" ||
            path == "/dev/su" || path.contains("busybox") || path.contains("magisk")
        ) {
            return FileResult.failed(UnixEmulator.ENOENT)
        }

        if (path == "/sdcard/Android/") {
            return FileResult.success(DirectoryFileIO(oflags, path,
                DirectoryFileIO.DirectoryEntry(false, "data"),
                DirectoryFileIO.DirectoryEntry(false, "obb"),
            ))
        }

        if (path == "/system/lib64/libhoudini.so" || path == "/system/lib/libhoudini.so") {
            return FileResult.failed(UnixEmulator.ENOENT)
        }

        if (path == "/proc/self/cmdline"
            || path == "/proc/${emulator.pid}/cmdline"
            || path == "/proc/stat/cmdline"
        ) {
            if (vm.envData.packageName == "com.tencent.tim") {
                return FileResult.success(ByteArrayFileIO(oflags, path, vm.envData.packageName.toByteArray()))
            } else {
                return FileResult.success(ByteArrayFileIO(oflags, path, "${vm.envData.packageName}:MSF".toByteArray()))
            }
        }

        if (path == "/data/data") {
            return FileResult.failed(UnixEmulator.EACCES)
        }

        if (path.contains("star_est.xml")) {
            val id = if (high) {
                val seed = EnvState.deviceSeed(vm.envData.uin, vm.envData.androidId, vm.envData.guid)
                EnvState.stableHex(seed, "star_est", 16)
            } else "NS23gm77vjYiyYK554L4aY0SYG5Xgjje"
            return FileResult.success(ByteArrayFileIO(oflags, path, """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <string name="id">$id</string>
            </map>
            """.trimIndent().toByteArray()))
        }

        val cpu = ENV.highVersion.fakeCpu
        if (path == "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq") {
            return FileResult.success(ByteArrayFileIO(oflags, path, "${cpu.cpuinfoMaxFreq}".toByteArray()))
        }
        if (path == "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_min_freq") {
            return FileResult.success(ByteArrayFileIO(oflags, path, "${cpu.cpuinfoMinFreq}".toByteArray()))
        }
        if (path == "/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq") {
            return FileResult.success(ByteArrayFileIO(oflags, path, "${cpu.scalingCurFreq}".toByteArray()))
        }
        if (path == "/sys/devices/soc0/serial_number") {
            return FileResult.success(ByteArrayFileIO(oflags, path, cpu.soc0SerialNumber.toByteArray()))
        }
        if (path == "/sys/devices/system/cpu") {
            return FileResult.success(DirectoryFileIO(oflags, path,
                DirectoryFileIO.DirectoryEntry(false, "cpu0"),
                DirectoryFileIO.DirectoryEntry(false, "cpuidle"),
                DirectoryFileIO.DirectoryEntry(true, "online"),
                DirectoryFileIO.DirectoryEntry(true, "possible"),
                DirectoryFileIO.DirectoryEntry(true, "present"),
            ))
        }

        if (path == "/proc") {
            return FileResult.success(DirectoryFileIO(oflags, path,
                DirectoryFileIO.DirectoryEntry(false, emulator.pid.toString()),
            ))
        }

        if (path == "${ENV.installFolder(vm.envData.packageName)}/base.apk") {
            val f = tmpFilePath.resolve("QQ.apk")
            if (f.exists()) {
                return FileResult.success(SimpleFileIO(oflags, f, path))
            }
            return FileResult.failed(UnixEmulator.ENOENT)
        }

        if (path == "${ENV.installFolder(vm.envData.packageName)}/lib/arm64/libfekit.so") {
            return FileResult.success(SimpleFileIO(oflags, tmpFilePath.resolve("libfekit.so"), path))
        }

        if (path == "${ENV.installFolder(vm.envData.packageName)}/lib/arm64/libwtecdh.so") {
            tmpFilePath.resolve("libwtecdh.so").let {
                if (it.exists()) {
                    return FileResult.success(SimpleFileIO(oflags, it, path))
                }
            }
        }

        if (path == "/system/bin/sh" || path == "/system/bin/ls" || path == "/system/lib/libc.so") {
            val head = if (high) {
                val h = ByteArray(64)
                byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 0x02, 0x01, 0x01, 0x00).copyInto(h)
                h[16] = 3.toByte(); h[17] = 0.toByte(); h[18] = 0xb7.toByte()
                h
            } else byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 0x02, 0x01, 0x01, 0x00)
            return FileResult.success(ByteArrayFileIO(oflags, path, head))
        }

        if (path.startsWith("/data/user/")) {
            return if (path != "/data/user/0" && path != "/data/user/999") {
                FileResult.failed(UnixEmulator.ENOENT)
            } else {
                FileResult.failed(UnixEmulator.EACCES)
            }
        }

        if (path.contains("system_android_l2") || path.contains("android_lq")) {
            val newPath = if (path.startsWith("C:")) path.substring(2) else path
            val file = if (high) {
                val seed = EnvState.deviceSeed(vm.envData.uin, vm.envData.androidId, vm.envData.guid)
                tmpFilePath.resolve(".system_android_l2_" + EnvState.stableHex(seed, "l2file", 8))
            } else tmpFilePath.resolve(".system_android_l2")
            if (!file.exists()) {
                val bytes = if (high) {
                    val seed = EnvState.deviceSeed(vm.envData.uin, vm.envData.androidId, vm.envData.guid)
                    EnvState.stableBytes(seed, "system_android_l2", 64)
                } else "619F9042CA821CF91DFAF172D464FFC7A6CB8E024CC053F7438429FA38E86854471D6B0A9DE4C39BF02DC18C0CC54A715C9210E8A32B284366849CBB7F88C634AA".hex2ByteArray()
                file.writeBytes(bytes)
            }
            return FileResult.success(SimpleFileIO(oflags, file, newPath))
        }

        logger.debug("Couldn't find file: {}", path)
        return def
    }

    private fun resolveHigh(emulator: Emulator<AndroidFileIO>, path: String, oflags: Int): FileResult<AndroidFileIO>? {
        val pid = emulator.pid
        val norm = path.replace("/proc/self/", "/proc/$pid/")
        val cpu = ENV.highVersion.fakeCpu
        val seed = EnvState.deviceSeed(vm.envData.uin, vm.envData.androidId, vm.envData.guid)

        // 进程视图随真实状态推进，不再是一份写死的静态快照
        if (norm == "/proc/$pid/task" || path == "/proc/self/task") {
            val n = EnvState.threadCount()
            val entries = (0 until n).map { DirectoryFileIO.DirectoryEntry(false, (pid + it).toString()) }.toTypedArray()
            return FileResult.success(DirectoryFileIO(oflags, path, *entries))
        }
        if (norm == "/proc/$pid/fd" || path == "/proc/self/fd") {
            val n = EnvState.fdCount()
            val entries = (0 until n).map { DirectoryFileIO.DirectoryEntry(true, it.toString()) }.toTypedArray()
            return FileResult.success(DirectoryFileIO(oflags, path, *entries))
        }
        if (path == "/proc/version") {
            return ok(path, oflags, "Linux version ${cpu.unameRelease} (${cpu.unameVersion}) (gcc version 4.9.x) #1 SMP PREEMPT\n")
        }
        if (path == "/proc/uptime") {
            val up = EnvState.uptimeMs() / 1000.0
            return ok(path, oflags, "$up ${up * 0.72}\n")
        }
        if (path == "/sys/class/net/wlan0/address") {
            return ok(path, oflags, EnvState.stableHex(seed, "wlan0mac", 6).chunked(2).joinToString(":") + "\n")
        }
        if (ENV.highVersion.fakeMaps && (path == "/proc/self/maps" || path == "/proc/$pid/maps")) {
            val base = ENV.installFolder(vm.envData.packageName)
            return ok(path, oflags, buildString {
                append("12c00000-12c9f000 r--p 00000000 fd:01 241  /system/lib64/libc.so\n")
                append("12c9f000-12d3a000 r-xp 0009f000 fd:01 241  /system/lib64/libc.so\n")
                append("5a000000-5a800000 r--p 00000000 fd:01 312  $base/base.apk\n")
                append("7a000000-7a400000 r-xp 00000000 fd:01 318  $base/lib/arm64/libfekit.so\n")
                append("7a400000-7a410000 rw-p 00400000 fd:01 318  $base/lib/arm64/libfekit.so\n")
                append("7f000000-7f001000 rw-p 00000000 00:00 0  [anon:dalvik-main space]\n")
                append("7ff0000000-7ff0008000 rw-p 00000000 00:00 0  [stack]\n")
            })
        }

        if (path == "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_cur_freq") {
            return ok(path, oflags, "${cpu.scalingCurFreq}\n")
        }
        if (path == "/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_frequencies") {
            return ok(path, oflags,
                listOf(300000, 614400, 864000, 1209600, 1555200, cpu.cpuinfoMaxFreq)
                    .joinToString(" ") + "\n")
        }
        if (norm == "/proc/mounts" || norm == "/proc/$pid/mountinfo" || norm == "/proc/$pid/mountstats") {
            return ok(path, oflags, buildString {
                append("/dev/block/dm-6 / ext4 ro,seclabel,relatime 0 0\n")
                append("tmpfs /dev tmpfs rw,seclabel,nosuid,relatime,size=2147483648 0 0\n")
                append("devpts /dev/pts devpts rw,seclabel,relatime 0 0\n")
                append("none /proc proc rw,relatime,gid=3009,hidepid=2 0 0\n")
                append("sysfs /sys sysfs rw,seclabel,relatime 0 0\n")
                append("tmpfs /mnt/androidwritable tmpfs rw,seclabel,relatime 0 0\n")
            })
        }
        if (norm == "/proc/$pid/stat") {
            return ok(path, oflags,
                "$pid (com.tencent.mobileqq:MSF) S 1180 0 0 0 -1 4194560 0 0 0 0 0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n")
        }
        if (norm.startsWith("/proc/net/")) {
            val table = when (norm.substringAfterLast('/')) {
                "tcp", "tcp6", "udp", "udp6" ->
                    "  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid timeout inode\n"
                "route" -> "Iface\tDestination\tGateway\tFlags\tRefCnt\tUse\tMetric\tMask\n"
                else -> ""
            }
            return ok(path, oflags, table)
        }
        if (path == "/system/bin/sh" || path == "/system/bin/ls" ||
            path.contains("busybox") || path.contains("magisk") ||
            path.endsWith("/su") || path == "/system/bin/su") {
            Diagnostics.hit("resolver:deny_exec:$path")
            return FileResult.failed(UnixEmulator.ENOENT)
        }
        if (ENV.highVersion.watchDlopen && path.endsWith(".so") && path.contains("/lib/")) {
            val name = path.substringAfterLast('/')
            if (name != "libfekit.so" && name != "libwtecdh.so") {
                Diagnostics.hit("resolver:extra_so:$name")
            }
        }
        return null
    }
}
