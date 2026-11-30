package port.rhino;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.text.ParseException;
import java.text.RuleBasedCollator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Reuses OpenJDK's original rule-based collator with rules exported by the build JDK. */
public final class StockCollation {
    private static final StockCollation data = load();

    private final String[] rules;
    private final ConcurrentHashMap<Integer, RuleBasedCollator> templates = new ConcurrentHashMap<>();
    private final Map<String, Integer> locales;

    private StockCollation(String[] rules, Map<String, Integer> locales) {
        this.rules = rules;
        this.locales = locales;
    }

    public static Collator forLocale(Locale locale) {
        return data.copyFor(locale);
    }

    private Collator copyFor(Locale locale) {
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        language = switch (language) {
            case "iw" -> "he";
            case "in" -> "id";
            case "ji" -> "yi";
            default -> language;
        };
        String region = locale.getCountry().toUpperCase(Locale.ROOT);
        String variant = locale.getVariant();
        Integer index = locales.get(language + "|" + region + "|" + variant);
        while (index == null && variant.contains("_")) {
            variant = variant.substring(0, variant.lastIndexOf('_'));
            index = locales.get(language + "|" + region + "|" + variant);
        }
        if (index == null) index = locales.get(language + "|" + region + "|");
        if (index == null) index = locales.getOrDefault(language + "||", locales.get("||"));

        var template = templates.get(index);
        if (template == null) {
            try {
                template = new RuleBasedCollator(rules[index]);
            } catch (ParseException error) {
                throw new IllegalStateException("Invalid stock collation rules", error);
            }
            var previous = templates.putIfAbsent(index, template);
            if (previous != null) template = previous;
        }
        return (Collator)template.clone();
    }

    private static StockCollation load() {
        var bytes = StockCollation.class.getResourceAsStream("/stock-collation.bin");
        if (bytes == null) throw new IllegalStateException("Missing stock collation rules");
        try (var input = new DataInputStream(bytes)) {
            var rules = new String[input.readInt()];
            for (int i = 0; i < rules.length; i++) {
                byte[] rule = new byte[input.readInt()];
                input.readFully(rule);
                rules[i] = new String(rule, StandardCharsets.UTF_8);
            }
            int count = input.readInt();
            Map<String, Integer> locales = new HashMap<>();
            for (int i = 0; i < count; i++) locales.put(input.readUTF(), input.readInt());
            return new StockCollation(rules, locales);
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read stock collation rules", error);
        }
    }
}
