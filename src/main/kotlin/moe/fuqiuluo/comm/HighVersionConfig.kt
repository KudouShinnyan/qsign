@file:OptIn(ExperimentalSerializationApi::class)
package moe.fuqiuluo.comm

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class FakeCpu(
    @SerialName("hardware") var hardware: String = "Qualcomm Technologies, Inc SM8650",
    @SerialName("board_platform") var boardPlatform: String = "pineapple",
    @SerialName("cpuinfo_min_freq") var cpuinfoMinFreq: Int = 364000,
    @SerialName("cpuinfo_max_freq") var cpuinfoMaxFreq: Int = 3302400,
    @SerialName("scaling_cur_freq") var scalingCurFreq: Int = 2150400,
    @SerialName("soc0_serial_number") var soc0SerialNumber: String = "0x0000043be8571339",
    @SerialName("uname_release") var unameRelease: String = "6.1.25-android14-11-g92c36beef431-ab11004851",
    @SerialName("uname_version") var unameVersion: String = "#1 SMP PREEMPT Tue Nov 21 12:56:06 CST 2023",
    @SerialName("uname_machine") var unameMachine: String = "aarch64",
)

@Serializable
data class HighVersionConfig(
    var enabled: Boolean = true,
    @SerialName("profile") var profile: String = "auto",
    @SerialName("lock_unicorn") var lockUnicorn: Boolean = true,
    @SerialName("force_count_one") var forceCountOne: Boolean = true,
    @SerialName("fake_cpu") var fakeCpu: FakeCpu = FakeCpu(),
    @SerialName("watch_dlopen") var watchDlopen: Boolean = true,
    @SerialName("fake_maps") var fakeMaps: Boolean = false,
)
