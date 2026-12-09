package moe.fuqiuluo.unidbg.vm;

import com.github.unidbg.AndroidEmulator;
import com.github.unidbg.linux.android.AndroidEmulatorBuilder;

public class QSignEmulatorBuilder extends AndroidEmulatorBuilder {

    public QSignEmulatorBuilder() {
        super(true);
    }

    @Override
    public AndroidEmulator build() {
        return new QSignEmulator(processName, rootDir, backendFactories);
    }
}
