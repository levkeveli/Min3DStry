import java.text.Normalizer;
import java.text.Normalizer.Form;

/** Runs the same normalization cases on stock Java and generated native C. */
public final class UpstreamStockNormalizerReference {
    public static void main(String[] args) {
        check("e\u0301", Form.NFC, "\u00e9");
        check("\u00e9", Form.NFD, "e\u0301");
        check("\ufb03", Form.NFKC, "ffi");
        check("\ufb03\u00e9", Form.NFKD, "ffie\u0301");
        check("\u1100\u1161", Form.NFC, "\uac00");
        check("\ud87e\udc68", Form.NFD, "\u36fc");
        check("a\u0301\u0323", Form.NFD, "a\u0323\u0301");
        System.out.println("UPSTREAM_STOCK_NORMALIZER nfc=ok nfd=ok nfkc=ok nfkd=ok hangul=ok supplementary=ok ordering=ok");
    }

    private static void check(String value, Form form, String expected) {
        String normalized = Normalizer.normalize(value, form);
        if (!normalized.equals(expected) || !Normalizer.isNormalized(normalized, form)) {
            throw new AssertionError(form + ": " + normalized);
        }
    }
}
