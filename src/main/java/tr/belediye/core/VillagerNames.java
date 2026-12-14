package tr.belediye.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** A name belongs to the villager, not the viewing player's locale. */
final class VillagerNames {
    private record Pool(String[] given, String[] family) {}
    private static final Pattern LATIN=Pattern.compile("\\p{IsLatin}+(?:['’-]\\p{IsLatin}+)*");
    private static final List<Pool> POOLS=load();
    private VillagerNames() {}
    private static List<Pool> load() {
        var input=VillagerNames.class.getResourceAsStream("/assets/belediye/villager_names.txt");
        var pools=new ArrayList<Pool>();
        try(var reader=new BufferedReader(new InputStreamReader(Objects.requireNonNull(input), StandardCharsets.UTF_8))) {
            for(String line;(line=reader.readLine())!=null;){
                if(line.isBlank()||line.startsWith("#"))continue;
                var fields=line.split("\\|");
                if(fields.length!=3)throw new IllegalStateException("Invalid name pool");
                var pool=new Pool(fields[1].split(" "),fields[2].split(" "));
                for(var values:List.of(pool.given,pool.family))
                    for(String name:values)if(!LATIN.matcher(name).matches())throw new IllegalStateException("Invalid Latin name: "+name);
                pools.add(pool);
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
        if(pools.isEmpty())throw new IllegalStateException("No villager names");
        return List.copyOf(pools);
    }

    private static SplittableRandom random(UUID id){
        return new SplittableRandom(id.getMostSignificantBits()^Long.rotateLeft(id.getLeastSignificantBits(),23));
    }
    static String generate(UUID id) {
        var rng=random(id);
        var pool=POOLS.get(rng.nextInt(POOLS.size()));
        return pool.given[rng.nextInt(pool.given.length)]+" "+pool.family[rng.nextInt(pool.family.length)];
    }
    private static String family(String full) {
        if(full==null)return "";
        full=full.strip();
        int last=full.lastIndexOf(' ');
        if(last<=0)return "";
        String surname=full.substring(last+1);
        return surname.length()<=48 && LATIN.matcher(surname).matches()?surname:"";
    }
    static String child(UUID id,String first,String second) {
        var rng=random(id);
        var a=family(first);
        var b=family(second);
        if(a.isEmpty()&&b.isEmpty())return generate(id);
        String surname=b.isEmpty()||(!a.isEmpty()&&rng.nextBoolean())?a:b;
        var eligible=POOLS.stream().filter(p->Arrays.asList(p.family).contains(surname)).toList();
        var pools=eligible.isEmpty()?POOLS:eligible;
        var given=pools.get(rng.nextInt(pools.size())).given;
        int at=rng.nextInt(given.length);
        for(int i=0;i<given.length;i++){
            String name=given[(at+i)%given.length]+" "+surname;
            if(!name.equalsIgnoreCase(first)&&!name.equalsIgnoreCase(second))return name;
        }
        return given[at]+" "+surname;
    }
}
