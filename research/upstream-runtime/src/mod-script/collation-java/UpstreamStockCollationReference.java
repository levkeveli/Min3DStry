import java.text.Collator;
import java.util.Locale;
import port.rhino.StockCollation;

/** Verifies stock Java rules and locale fallback under TeaVM C. */
public final class UpstreamStockCollationReference {
    public static void main(String[] args) {
        check(Locale.ENGLISH, "a", "b", -1);
        check(Locale.ENGLISH, "\u00e9", "e\u0301", 0);
        check(new Locale("sv", "SE", "M3DS"), "z", "\u00e5", -1);
        check(new Locale("tr"), "h", "\u0131", -1);
        check(Locale.JAPANESE, "\u3042", "\u3044", -1);
        check(new Locale("th"), "\u0e01", "\u0e02", -1);
        System.out.println("UPSTREAM_STOCK_COLLATION en=ok sv=ok tr=ok ja=ok th=ok canonical=ok fallback=ok");
    }

    private static void check(Locale locale, String left, String right, int expected) {
        Collator col = StockCollation.forLocale(locale);
        col.setStrength(Collator.IDENTICAL);
        col.setDecomposition(Collator.CANONICAL_DECOMPOSITION);
        int order = Integer.signum(col.compare(left, right));
        if (order != expected) throw new AssertionError(locale + ": " + order);
    }
}
