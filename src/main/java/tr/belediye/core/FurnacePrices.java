package tr.belediye.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Standard furnace inputs. Alternative stations never remove the fuel share from the price. */
final class FurnacePrices {
    record Process(String material, int ticks) {
        int cost(int input, int coal) {
            return Math.addExact(input, Math.toIntExact((coal * (long) ticks + 1599) / 1600));
        }
    }
    private static final Map<String,Process> TABLE = load();
    private FurnacePrices() {}
    static Process process(String id) { return TABLE.get(id); }
    private static Map<String,Process> load() {
        var stream = FurnacePrices.class.getResourceAsStream("/belediye/furnace.tsv");
        if (stream == null) throw new IllegalStateException("Missing furnace data");
        Map<String,Process> rules = new HashMap<>();
        try (var reader = new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))) {
            for (String line; (line=reader.readLine())!=null;) {
                if (line.startsWith("#") || line.isBlank()) continue;
                var f = line.split("\t");
                if (f.length!=3) throw new IllegalArgumentException("Invalid furnace data");
                var rule = new Process(f[1],Integer.parseInt(f[2]));
                if (rule.ticks<=0 || rule.ticks>1600 || rules.putIfAbsent(f[0],rule)!=null)
                    throw new IllegalArgumentException("Invalid furnace entry "+f[0]);
            }
        } catch(IOException ex) {throw new UncheckedIOException(ex);}
        for (String id:rules.keySet()) {
            var seen = new HashSet<String>();
            for(String next=id; rules.containsKey(next); next=rules.get(next).material)
                if(!seen.add(next) || next.equals("coal")) throw new IllegalArgumentException("Cyclic furnace route "+id);
        }
        return Map.copyOf(rules);
    }
}
