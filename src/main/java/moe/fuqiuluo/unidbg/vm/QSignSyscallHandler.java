package moe.fuqiuluo.unidbg.vm;

import com.github.unidbg.Emulator;
import com.github.unidbg.arm.context.RegisterContext;
import com.github.unidbg.linux.ARM64SyscallHandler;
import com.github.unidbg.memory.SvcMemory;
import com.github.unidbg.pointer.UnidbgPointer;

public class QSignSyscallHandler extends ARM64SyscallHandler {

    private static final long START_NANO = System.nanoTime();
    public static volatile boolean MONOTONIC_CPUTIME = false;

    public QSignSyscallHandler(SvcMemory svcMemory) {
        super(svcMemory);
    }

    @Override
    protected int clock_gettime(Emulator<?> emulator) {
        RegisterContext context = emulator.getContext();
        int clkId = context.getIntArg(0);
        if (clkId == 2 || clkId == 3) {
            long timespec = context.getLongArg(1);
            if (timespec != 0) {
                UnidbgPointer pointer = emulator.getMemory().pointer(timespec);
                if (MONOTONIC_CPUTIME) {
                    long ns = System.nanoTime() - START_NANO;
                    pointer.setLong(0L, ns / 1_000_000_000L);
                    pointer.setLong(8L, ns % 1_000_000_000L);
                } else {
                    pointer.setLong(0L, 0L);
                    pointer.setLong(8L, 1_000_000L);
                }
            }
            return 0;
        }
        return super.clock_gettime(emulator);
    }
}
