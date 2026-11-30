package port;

import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodReference;
import org.teavm.model.ValueType;
import org.teavm.model.instructions.InvokeInstruction;
import org.teavm.vm.spi.TeaVMHost;
import org.teavm.vm.spi.TeaVMPlugin;

public final class ModClassLoaderSupport implements TeaVMPlugin {
    @Override
    public void install(TeaVMHost host) {
        host.add((type, context) -> {
            if (!type.getName().equals("mindustry.mod.ModClassLoader")) return;
            // The TeaVM runtime cannot register a JVM class loader as parallel capable.
            var initializer = type.getMethod(new MethodDescriptor("<clinit>", ValueType.VOID));
            var registration = new MethodReference(type.getName(), "registerAsParallelCapable", ValueType.BOOLEAN);
            var program = initializer.getProgram();
            for (int i = 0; i < program.basicBlockCount(); i++) {
                for (var instruction : program.basicBlockAt(i)) {
                    if (instruction instanceof InvokeInstruction invoke && invoke.getMethod().equals(registration)) {
                        invoke.delete();
                        return;
                    }
                }
            }
            throw new IllegalStateException("Pinned ModClassLoader initializer changed");
        });
    }
}
