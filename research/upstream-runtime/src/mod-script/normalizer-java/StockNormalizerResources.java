import java.util.Collection;
import org.teavm.extension.spi.resources.DefaultResourcesPolicy;

/** Includes the data read by OpenJDK's original Normalizer implementation. */
public final class StockNormalizerResources extends DefaultResourcesPolicy {
    @Override
    public String[] supplyResources(Collection<? extends String> classes) {
        if (classes.contains("port.rhino.StockCollation")) {
            return new String[]{
                "jdk/internal/icu/impl/data/icudt67b/nfc.nrm",
                "jdk/internal/icu/impl/data/icudt67b/nfkc.nrm",
                "stock-collation.bin"
            };
        }
        return new String[]{
            "jdk/internal/icu/impl/data/icudt67b/nfc.nrm",
            "jdk/internal/icu/impl/data/icudt67b/nfkc.nrm"
        };
    }
}
