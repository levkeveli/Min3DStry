package port;

import org.teavm.extension.introspect.IntrospectMethod;
import org.teavm.extension.spi.reflection.SimpleReflectionPolicy;

/** Keeps the stock constructors and model fields read by the declarative content parser. */
public final class ModContentReflectionPolicy extends SimpleReflectionPolicy {
    @Override
    protected void setup() {
        for (String name : new String[] {
            "mindustry.type.Item",
            "mindustry.type.Liquid",
            "mindustry.world.Block",
            "mindustry.world.blocks.production.GenericCrafter"
        }) {
            selectClass(name).foundByName()
                .reflectableMethods(withParameterCount(1).and(IntrospectMethod::isConstructor))
                .reflectableFields(field -> INSTANCE.test(field) && !TRANSIENT.test(field));
        }

        // Arc Json collects inherited fields when it binds a stock content definition.
        for (String name : new String[] {
            "mindustry.ctype.Content",
            "mindustry.ctype.MappableContent",
            "mindustry.ctype.UnlockableContent"
        }) {
            selectClass(name).reflectableFields(field -> INSTANCE.test(field) && !TRANSIENT.test(field));
        }
    }
}
