package tr.belediye.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/** Per-release vanilla prices, in whole coins. The original Fabric catalog has no override file. */
final class VersionPrices {
    private static final Map<String, Integer> PRICES = load();
    private VersionPrices() {}

    private static Map<String, Integer> load() {
        try (var in = VersionPrices.class.getResourceAsStream("/belediye/version-prices.properties")) {
            return in == null ? Map.of() : read(in);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static Map<String, Integer> read(InputStream input) throws IOException {
        Properties data = new Properties();
        data.load(input);
        Map<String, Integer> result = new HashMap<>();
        for (String id : data.stringPropertyNames()) {
            int unit = Integer.parseInt(data.getProperty(id));
            if (!id.matches("[a-z0-9_]+") || unit < 1 || 64L * ((unit * 120L + 50) / 100) > Integer.MAX_VALUE)
                throw new IllegalStateException("Invalid vanilla quote for " + id);
            result.put(id, unit);
        }
        if (result.getOrDefault("copper_ingot", 0) != 100)
            throw new IllegalStateException("The copper mint and merchant exchange rates must match");
        return Map.copyOf(result);
    }

    static boolean active() { return !PRICES.isEmpty(); }
    static int coins(String id) { return PRICES.getOrDefault(id, 0); }
}
