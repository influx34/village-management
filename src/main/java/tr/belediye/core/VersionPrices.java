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
    private static final Map<String, Integer> CORRECTIONS = corrections();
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

    private static Map<String,Integer> corrections() {
        Properties data = new Properties();
        try (var in = VersionPrices.class.getResourceAsStream("/belediye/market-corrections.properties")) {
            if (in == null) return Map.of();
            data.load(in);
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
        Map<String,Integer> values = new HashMap<>();
        for (String key:data.stringPropertyNames()) {
            int value = Integer.parseInt(data.getProperty(key));
            if(value<=0 || value*80L>Integer.MAX_VALUE) throw new IllegalArgumentException(key);
            values.put(key,value);
        }
        return Map.copyOf(values);
    }
    static boolean active() { return !PRICES.isEmpty(); }
    static int coins(String id) {
        return active() && !id.contains(":") ? PRICES.getOrDefault(id,0) : CORRECTIONS.getOrDefault(id,0);
    }
}
