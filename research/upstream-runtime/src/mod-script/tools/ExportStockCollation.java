import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Collator;
import java.text.RuleBasedCollator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public final class ExportStockCollation {
    public static void main(String[] args) throws Exception {
        if (Runtime.version().feature() != 17) throw new IllegalStateException("Expected Java 17");
        var locales = new TreeMap<String, Locale>();
        add(locales, Locale.ROOT);
        for (Locale locale : Locale.getAvailableLocales()) add(locales, locale);
        for (Locale locale : Collator.getAvailableLocales()) add(locales, locale);

        var rules = new LinkedHashMap<String, Integer>();
        var indices = new TreeMap<String, Integer>();
        for (var entry : locales.entrySet()) {
            var collator = (RuleBasedCollator)Collator.getInstance(entry.getValue());
            int index = rules.computeIfAbsent(collator.getRules(), ignored -> rules.size());
            indices.put(entry.getKey(), index);
        }
        try (var output = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[0]))))) {
            output.writeInt(rules.size());
            for (String rule : rules.keySet()) {
                byte[] bytes = rule.getBytes(StandardCharsets.UTF_8);
                output.writeInt(bytes.length);
                output.write(bytes);
            }
            output.writeInt(indices.size());
            for (var entry : indices.entrySet()) {
                output.writeUTF(entry.getKey());
                output.writeInt(entry.getValue());
            }
        }
        System.out.println("UPSTREAM_STOCK_COLLATION_DATA locales=" + indices.size() + " rules=" + rules.size());
    }

    private static void add(Map<String, Locale> locales, Locale source) {
        var locale = new Locale(source.getLanguage(), source.getCountry(), source.getVariant());
        String key = locale.getLanguage() + "|" + locale.getCountry() + "|" + locale.getVariant();
        locales.put(key, locale);
    }
}
