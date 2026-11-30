package port;

import org.teavm.extension.introspect.IntrospectMethod;
import org.teavm.extension.spi.reflection.SimpleReflectionPolicy;

/** Retains the stock ModMeta fields and constructor for Arc Json on ARM11. */
public final class ModMetaReflectionPolicy extends SimpleReflectionPolicy {
    @Override
    protected void setup() {
        selectClass("mindustry.mod.Mods$ModMeta")
            .reflectableMethods(withParameterCount(0).and(IntrospectMethod::isConstructor))
            .reflectableFields(field -> INSTANCE.test(field) && !TRANSIENT.test(field));
    }
}
