import org.teavm.extension.spi.reflection.SimpleReflectionPolicy;

/** Registers the Java field and callback exercised by the standalone Rhino fixture. */
public final class StockRhinoProbeReflection extends SimpleReflectionPolicy {
    @Override
    protected void setup() {
        selectClass("arc.graphics.Color").foundByName().reflectablePublicFields();
        proxyGroup(Runnable.class);
    }
}
