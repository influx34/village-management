package tr.belediye.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/** Limit a quick sale to 110% of the cheapest production cost at today's local prices. */
final class CraftMargins {
    private CraftMargins() {}
    private record Route(String id, int count, String[][] choices) {}
    private static final List<Route> ROUTES = load();
    private static final Set<String> INPUTS = inputs();

    // Keep exact fractions across multiple recipes and multiple sold items. Only the payout rounds down.
    record Rate(BigInteger numerator, BigInteger denominator) implements Comparable<Rate> {
        Rate {
            if (numerator.signum()<0 || denominator.signum()<=0) throw new IllegalArgumentException("Invalid rate");
            var factor=numerator.gcd(denominator);
            numerator=numerator.divide(factor);
            denominator=denominator.divide(factor);
        }
        static Rate whole(int unit) { return new Rate(BigInteger.valueOf(unit),BigInteger.ONE); }
        Rate plus(Rate other) {
            return new Rate(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                    denominator.multiply(other.denominator));
        }
        Rate scale(int n, int d) {
            return new Rate(numerator.multiply(BigInteger.valueOf(n)), denominator.multiply(BigInteger.valueOf(d)));
        }
        long payout(int count,int remaining,int durability) {
            Rate total=scale(count,1);
            if(durability>0) total=total.scale(Math.max(0,Math.min(durability,remaining)),durability);
            return total.numerator.divide(total.denominator).longValueExact();
        }
        public int compareTo(Rate other) {
            return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
        }
        String token() { return numerator+"/"+denominator; }
    }

    private static List<Route> load() {
        var data=CraftMargins.class.getResourceAsStream("/belediye/production-costs.tsv");
        if(data==null) throw new IllegalStateException("Missing merchant production rules");
        List<Route> rows=new ArrayList<>();
        try(var reader=new BufferedReader(new InputStreamReader(data,StandardCharsets.UTF_8))) {
            for(String line;(line=reader.readLine())!=null;) {
                if(line.isBlank() || line.startsWith("#")) continue;
                String[] fields=line.split("\t",-1);
                if(fields.length<3) throw new IllegalArgumentException("Incomplete recipe");
                int count=Integer.parseInt(fields[1]);
                if(count<1 || count>64) throw new IllegalArgumentException("Bad yield");
                String[][] options=new String[fields.length-2][];
                for(int i=2;i<fields.length;i++) options[i-2]=fields[i].split("\\|");
                rows.add(new Route(fields[0],count,options));
            }
        } catch (IOException ex) {throw new UncheckedIOException(ex);}
        if(rows.isEmpty()) throw new IllegalArgumentException("Empty production rules");
        return List.copyOf(rows);
    }
    private static Set<String> inputs() {
        Set<String> names=new HashSet<>();
        for (Route r : ROUTES) {
            names.add(r.id);
            for(String[] group:r.choices) for(String item:group) names.add(item);
        }
        return Set.copyOf(names);
    }

    static Map<String,Rate> limits(ToIntFunction<String> currentUnit) {
        return limits(currentUnit,INPUTS,ROUTES,null);
    }
    private record Group(Set<String> items,List<Route> routes) {}
    private static final Map<String,Group> GROUPS=new java.util.concurrent.ConcurrentHashMap<>();
    private static Group dependencies(String id) {
        var names=new HashSet<String>();
        var routes=new ArrayList<Route>();
        names.add(id);
        for(boolean changed=true;changed;) {
            changed=false;
            for(Route route:ROUTES) if(names.contains(route.id) && !routes.contains(route)) {
                routes.add(route);
                for(String[] choices:route.choices)for(String item:choices)changed|=names.add(item);
            }
        }
        return new Group(names,routes);
    }
    static Rate limit(String id,ToIntFunction<String> currentUnit) {
        if(!INPUTS.contains(id))return null;
        Group group=GROUPS.computeIfAbsent(id,CraftMargins::dependencies);
        return group.routes.isEmpty()?null:limits(currentUnit,group.items,group.routes,id).get(id);
    }
    private static Map<String,Rate> limits(ToIntFunction<String> currentUnit,Set<String> names,List<Route> routes,String single) {
        Map<String,Rate> buy=new HashMap<>();
        for(String name:names) {
            int price=currentUnit.applyAsInt(name);
            if(price>0) buy.put(name,Rate.whole(price));
        }
        var best=new HashMap<>(buy);
        // Positive inputs and reversible packing cycles converge without revisiting equal costs.
        // The pass guard bounds the work even for a malformed resource.
        for(int pass=0;pass<32;pass++) {
            boolean changed=false;
            routes: for(Route r:routes) {
                Rate old=best.get(r.id);
                if(old==null) continue;
                Rate sum=null;
                for(String[] group:r.choices) {
                    Rate chosen=null;
                    for (String choice:group) {
                        Rate option=best.get(choice);
                        if(option!=null && (chosen==null || option.compareTo(chosen)<0)) chosen=option;
                    }
                    if(chosen==null) continue routes;
                    sum=sum==null?chosen:sum.plus(chosen);
                }
                Rate next=sum.scale(1,r.count);
                if(next.compareTo(old)<0) {
                    best.put(r.id,next);
                    changed=true;
                }
            }
            if(!changed) break;
        }
        if(single!=null) {
            var bestCost=best.get(single);
            return bestCost==null?Map.of():Map.of(single,bestCost.scale(11,10));
        }
        Map<String,Rate> caps=new HashMap<>();
        best.forEach((key,amount)->{
            Rate ceiling=amount.scale(11,10);
            if(ceiling.compareTo(buy.get(key).scale(1,2))<0) caps.put(key,ceiling);
        });
        return Map.copyOf(caps);
    }
}
