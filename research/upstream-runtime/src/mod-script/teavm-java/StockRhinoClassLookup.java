import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodReference;
import org.teavm.model.instructions.InvocationType;
import org.teavm.model.instructions.InvokeInstruction;
import org.teavm.vm.spi.TeaVMHost;
import org.teavm.vm.spi.TeaVMPlugin;

/** Resolves Java classes through TeaVM's registered names in the native probe. */
public final class StockRhinoClassLookup implements TeaVMPlugin {
    @Override
    public void install(TeaVMHost host) {
        host.add((type, context) -> {
            if (!type.getName().equals("rhino.Kit")) return;
            var lookup = type.getMethod(new MethodDescriptor(
                "classOrNull", ClassLoader.class, String.class, Class.class));
            var loadClass = new MethodReference(ClassLoader.class, "loadClass", String.class, Class.class);
            var program = lookup.getProgram();
            for (int i = 0; i < program.basicBlockCount(); i++) {
                for (var instruction : program.basicBlockAt(i)) {
                    if (instruction instanceof InvokeInstruction call && call.getMethod().equals(loadClass)) {
                        // Use the statically linked runtime's class table on native builds.
                        call.setMethod(new MethodReference(Class.class, "forName", String.class, Class.class));
                        call.setType(InvocationType.SPECIAL);
                        call.setInstance(null);
                        return;
                    }
                }
            }
            throw new IllegalStateException("Pinned Rhino Kit class lookup changed");
        });
    }
}
