package tr.belediye.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** A name belongs to the villager, not the viewing player's locale. */
final class VillagerNames {
    private record Pool(String[] given, String[] family,String sexes) {
        List<String> names(boolean girl) {
            var names=new ArrayList<String>();
            for(int i=0;i<given.length;i++) if(sexes.charAt(i)!=(girl?'M':'F')) names.add(given[i]);
            return names;
        }
    }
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
                if(fields.length!=4)throw new IllegalStateException("Invalid name pool");
                var pool=new Pool(fields[1].split(" "),fields[2].split(" "),fields[3]);
                if(pool.sexes.length()!=pool.given.length || !pool.sexes.matches("[MFU]+") || pool.names(true).isEmpty() || pool.names(false).isEmpty())throw new IllegalStateException("Invalid name classes in "+fields[0]);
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
    static boolean girl(UUID id) { return random(id).nextBoolean(); }
    static boolean infer(UUID id,String existing) {
        String[] parts=existing.strip().split("\\s+");
        if(parts.length==0)return girl(id);
        char sex='?';
        for(var p:POOLS) {
            int i=Arrays.asList(p.given).indexOf(parts[0]);
            if(i<0)continue;
            char g=p.sexes.charAt(i);
            if(parts.length>1 && Arrays.asList(p.family).contains(parts[parts.length-1]))
                return g=='U'?girl(id):g=='F';
            sex=sex=='?'||sex==g?g:'U';
        }
        return switch(parts[0]) {
            case "Ayşe","Elif","Fatma","Selin" -> true;
            case "Mehmet","Hasan","Ahmet" -> false;
            default -> sex=='F'||sex!='M'&&girl(id);
        };
    }
    static String generate(UUID id) {
        var rng=random(id);
        boolean girl=rng.nextBoolean();
        var pool=POOLS.get(rng.nextInt(POOLS.size()));
        var given=pool.names(girl);
        return given.get(rng.nextInt(given.size()))+" "+pool.family[rng.nextInt(pool.family.length)];
    }
    /** Walk all pools from a seeded offset, keeping the chosen name and surname from one pool. */
    static String founder(UUID id,boolean female,Set<String> taken) {
        var rng=random(id);
        rng.nextBoolean(); // preserve the original draw when no correction is needed
        int start=rng.nextInt(POOLS.size());
        for(int i=0;i<POOLS.size();i++) {
            var p=POOLS.get((start+i)%POOLS.size());
            var names=p.names(female);
            String first=names.get(rng.nextInt(names.size()));
            int at=rng.nextInt(p.family.length);
            for(int n=0;n<p.family.length;n++) {
                String surname=p.family[(at+n)%p.family.length];
                if(!taken.contains(surname))return first+" "+surname;
            }
        }
        // Very large populations can exhaust the 490 distinct single surnames.
        var p=POOLS.get(start);var names=p.names(female);
        String first=names.get(rng.nextInt(names.size()));
        for(var left:POOLS)for(String a:left.family)for(var right:POOLS)for(String b:right.family) {
            String pair=a+"-"+b;
            if(!a.equalsIgnoreCase(b)&&!taken.contains(pair))return first+" "+pair;
        }
        return first+" "+p.family[0];
    }
    static String family(String full) {
        if(full==null)return "";
        full=full.strip();
        int last=full.lastIndexOf(' ');
        String surname=full.substring(last+1);
        return surname.length()<=48 && LATIN.matcher(surname).matches()?surname:"";
    }
    static String child(UUID id,String father,String mother,Set<String> used) {
        return child(id,father,mother,used,girl(id));
    }
    static String child(UUID id,String father,String mother,Set<String> used,boolean girl) {
        var rng=random(id);
        String surname=family(father);
        if(surname.isEmpty())surname=family(generate(id));
        final String key=surname;
        var eligible=POOLS.stream().filter(p->Arrays.asList(p.family).contains(key)).toList();
        var pools=eligible.isEmpty()?POOLS:eligible;
        var given=pools.get(rng.nextInt(pools.size())).names(girl);
        int at=rng.nextInt(given.size());
        for(int i=0;i<given.size();i++){
            String name=given.get((at+i)%given.size())+" "+surname;
            if(!name.equalsIgnoreCase(father)&&!name.equalsIgnoreCase(mother)&&!used.contains(name))return name;
        }
        for(int i=0;i<POOLS.size();i++)for(String middle:POOLS.get((i+at)%POOLS.size()).names(girl)){
            String name=given.get(at)+" "+middle+" "+surname;
            if(!used.contains(name))return name;
        }
        return given.get(at)+" "+surname;
    }
}
