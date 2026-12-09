package moe.fuqiuluo.unidbg.vm;

import com.github.unidbg.arm.backend.BackendFactory;
import com.github.unidbg.linux.android.AndroidARM64Emulator;
import com.github.unidbg.memory.SvcMemory;
import com.github.unidbg.unix.UnixSyscallHandler;

import java.io.File;
import java.util.Collection;

public class QSignEmulator extends AndroidARM64Emulator {

    public QSignEmulator(String processName, File rootDir, Collection<BackendFactory> backendFactories) {
        super(processName, rootDir, backendFactories);
        setTimeout(30L * 1000 * 1000);
    }

    @Override
    protected UnixSyscallHandler createSyscallHandler(SvcMemory svcMemory) {
        return new QSignSyscallHandler(svcMemory);
    }
}
