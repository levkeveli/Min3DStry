package port;

import org.teavm.extension.Autoregistered;
import org.teavm.extension.introspect.IntrospectMethod;
import org.teavm.extension.spi.reflection.SimpleReflectionPolicy;

/** Retains the upstream content fields that DataPatcher visits through Arc Json. */
@Autoregistered
public final class ContentPatchReflectionPolicy extends SimpleReflectionPolicy {
    @Override
    protected void setup() {
        // ContentParser constructs named definitions using the stock String constructor.
        var namedConstructor = withSignature(String.class).and(IntrospectMethod::isConstructor);
        for (String type : new String[] {
            "mindustry.world.Block", "mindustry.type.Item", "mindustry.type.Liquid",
            "mindustry.type.StatusEffect", "mindustry.type.UnitType", "mindustry.type.Weather"
        }) {
            selectClass(type).reflectableMethods(namedConstructor);
            selectClasses(extending(type)).reflectableMethods(namedConstructor);
        }
        selectClass("mindustry.ctype.Content")
            .reflectableFields(field -> INSTANCE.test(field) && !TRANSIENT.test(field));
        selectClasses(extending("mindustry.ctype.Content")
            .or(inPackage("mindustry.type", true))
            .or(inPackage("mindustry.entities.abilities", true))
            .or(inPackage("mindustry.entities.part", true))
            .or(inPackage("mindustry.entities.pattern", true))
            .or(inPackage("mindustry.world.consumers", true))
            .or(inPackage("mindustry.world.draw", true)))
            .reflectableFields(field -> INSTANCE.test(field) && !TRANSIENT.test(field));
    }
}
