package moe.fuqiuluo.unidbg.env.files

import moe.fuqiuluo.comm.FakeCpu

fun fetchCpuInfo(fakeCpu: FakeCpu? = null, dynamic: Boolean = false): ByteArray {
    return """
        processor	: 0
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x0
        CPU part	: 0xd46
        CPU revision	: 3

        processor	: 1
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x0
        CPU part	: 0xd46
        CPU revision	: 3

        processor	: 2
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x0
        CPU part	: 0xd46
        CPU revision	: 3

        processor	: 3
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x0
        CPU part	: 0xd46
        CPU revision	: 3

        processor	: 4
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x2
        CPU part	: 0xd47
        CPU revision	: 0

        processor	: 5
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x2
        CPU part	: 0xd47
        CPU revision	: 0

        processor	: 6
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x2
        CPU part	: 0xd47
        CPU revision	: 0

        processor	: 7
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bti
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x2
        CPU part	: 0xd48
        CPU revision	: 0

    """.trimIndent().let { text ->
        val varied = if (!dynamic) text else {
            var i = 0
            Regex("BogoMIPS\t: 38\\.40").replace(text) {
                val v = "%.2f".format(38.40 + i * 0.02); i++
                "BogoMIPS\t: $v"
            }
        }
        varied.toByteArray()
    }.let { base ->
        if (fakeCpu == null) base else base + buildString {
            append("\nHardware\t: ${fakeCpu.hardware}\n")
            append("Revision\t: 0000\n")
            append("Serial\t\t: ${fakeCpu.soc0SerialNumber}\n")
            append("board_platform\t: ${fakeCpu.boardPlatform}\n")
        }.toByteArray()
    }
}
