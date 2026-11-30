import org.teavm.extension.introspect.IntrospectMethod;
import org.teavm.extension.spi.reflection.SimpleReflectionPolicy;

import rhino.Scriptable;

/** Preserves Rhino built-in accessors and the standalone fixture's Java bindings. */
public final class StockRhinoProbeReflection extends SimpleReflectionPolicy {
    @Override
    protected void setup() {
        selectClass("arc.graphics.Color").foundByName().reflectablePublicFields();
        // The pinned Rhino implementation resolves these accessors in class initializers.
        selectClass("rhino.ScriptableObject").reflectableMethods(namedEither("getExternalArrayLength"));
        selectClass("rhino.NativeError").reflectableMethods(namedEither("getStackDelegated", "setStackDelegated"));
        selectClass("rhino.NativeError$ProtoProps").reflectableMethods(namedEither(
            "getStackTraceLimit", "setStackTraceLimit", "getPrepareStackTrace", "setPrepareStackTrace"));
        selectClass("rhino.Interpreter").foundByName()
            .reflectableMethods(withParameterCount(0).and(IntrospectMethod::isConstructor));
        proxyGroup(Scriptable.class);
        proxyGroup(Runnable.class);
    }
}
