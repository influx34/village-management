package tr.belediye.client;

import com.google.gson.JsonObject;
import java.util.*;

/** A read-only index. Only recorded IDs can establish a family relationship. */
final class FamilyGraph {
    final Map<String,JsonObject> people=new LinkedHashMap<>();
    final Map<String,List<String>> children=new HashMap<>();
    private final Map<String,Map<String,Step>> paths=new HashMap<>();
    private final Map<String,String> partners=new HashMap<>();
    private record Step(int distance,String via,String first) {}

    FamilyGraph(JsonObject data) {
        for(String group:List.of("family","memorial"))if(data.has(group)){
            for(var value:data.getAsJsonArray(group)){
                var row=value.getAsJsonObject();
                String id=str(row,"uuid");
                if(!id.isEmpty())people.putIfAbsent(id,row);
            }
        }
        if(people.isEmpty()&&data.has("id")&&data.has("trait")){
            var row=data.deepCopy();
            row.addProperty("uuid",str(data,"id"));
            people.put(str(data,"id"),row);
        }
        // Old journal entries have no identifier. Show them as events, never join on a name.
        JsonObject stats=data.getAsJsonObject("stats");
        if(stats!=null&&stats.has("history")){
            int n=0;
            for(var v:stats.getAsJsonArray("history")){
                var e=v.getAsJsonObject();
                if(!"death".equals(str(e,"type"))||e.has("uuid"))continue;
                var row=new JsonObject();
                row.addProperty("uuid","event:"+(n++));
                row.addProperty("name",str(e,"name"));
                row.add("death",e.get("date"));
                row.addProperty("legacy",true);
                people.put(str(row,"uuid"),row);
            }
        }
        for(var id:people.keySet()){
            String spouse=str(people.get(id),"spouse");
            if(people.containsKey(spouse)&&!id.equals(spouse)&&!partners.containsKey(id)&&!partners.containsKey(spouse)){
                String reverse=str(people.get(spouse),"spouse");
                if(reverse.isEmpty()||reverse.equals(id)){
                    partners.put(id,spouse);
                    partners.put(spouse,id);
                }
            }
            for(String p:parents(id))children.computeIfAbsent(p,k->new ArrayList<>()).add(id);
        }
    }
    static String str(JsonObject row,String key){
        return row!=null&&row.has(key)&&!row.get(key).isJsonNull()?row.get(key).getAsString():"";
    }
    static boolean flag(JsonObject row,String key){return row!=null&&row.has(key)&&row.get(key).getAsBoolean();}
    boolean female(String id){return flag(people.get(id),"female");}
    boolean dead(String id){return people.containsKey(id)&&people.get(id).has("death");}
    String mate(String id){return partners.getOrDefault(id,"");}
    List<String> parents(String id){
        var result=new ArrayList<String>(2);
        for(String key:List.of("first","second")){
            String p=str(people.get(id),key);
            if(!p.isEmpty()&&!p.equals(id)&&!result.contains(p))result.add(p);
        }
        return result;
    }
    List<String> kids(String id){return children.getOrDefault(id,List.of());}
    private Map<String,Step> ancestry(String id){
        return paths.computeIfAbsent(id,start->{
            var up=new LinkedHashMap<String,Step>();
            var todo=new ArrayDeque<String>();
            todo.add(start);
            up.put(start,new Step(0,"",""));
            while(!todo.isEmpty()){
                String child=todo.removeFirst();
                var old=up.get(child);
                for(String p:parents(child)){
                    if(up.containsKey(p))continue;
                    up.put(p,new Step(old.distance+1,child,old.distance==0?p:old.first));
                    todo.add(p);
                }
            }
            return up;
        });
    }
    boolean lineage(String a,String b){
        return ancestry(a).containsKey(b)||ancestry(b).containsKey(a);
    }
    private String direct(String source,String target){
        if(source.isEmpty()||target.isEmpty())return "";
        var up=ancestry(source);
        var other=ancestry(target);
        Step l=null,r=null;
        for(var entry:up.entrySet()){
            var right=other.get(entry.getKey());var left=entry.getValue();
            if(right!=null&&(l==null||left.distance+right.distance<l.distance+r.distance)){
                l=left;r=right;
            }
        }
        if(l==null)return "";
        int a=l.distance,b=r.distance;
        boolean f=female(target),m=female(l.first);
        if(a==0&&b==0)return "self";
        if(b==0){
            if(a==1)return f?"mother":"father";
            if(a==2)return f?(m?"mother_mother":"father_mother"):"grandpa";
            if(a==3)return f?"great_grandma":"great_grandpa";
            if(a==4)return f?"great2_grandma":"great2_grandpa";
            return "ancestor";
        }
        if(a==0)return switch(b){
            case 1 -> f?"daughter":"son";
            case 2 -> "grandchild";
            case 3 -> "great_grandchild";
            case 4 -> "great2_grandchild";
            default -> "descendant";
        };
        if(a==1&&b==1)return f?"sister":"brother";
        if(a>=2&&b==1){
            String kin=female(l.via)?(f?"teyze":"dayi"):(f?"hala":"amca");
            if(a==2)return kin;
            return a==3?(m?"mom_":"dad_")+kin:"great_"+kin;
        }
        if(a==1)return b==2?"nibling":b==3?"great_nibling":"great2_nibling";
        if(a==b)return a==2?"cousin":"cousin_"+(a-1);
        if(a==2&&b==3)return "cousin_child";
        if(a==3&&b==2)return m?"mom_cousin":"dad_cousin";
        return "distant";
    }
    String relation(String source,String target){
        if(source.isEmpty()||target.isEmpty())return "";
        if(mate(source).equals(target))return "spouse";
        String blood=direct(source,target);
        if(!blood.isEmpty())return blood;
        String via=switch(direct(source,mate(target))){
            case "amca","dayi" -> "yenge";
            case "hala","teyze" -> "eniste";
            case "brother" -> "brother_wife";
            case "sister" -> "sister_husband";
            case "son" -> "bride";
            case "daughter" -> "groom";
            case "grandchild" -> "grandchild_spouse";
            case "cousin" -> "cousin_spouse";
            case "nibling" -> "nibling_spouse";
            default -> "";
        };
        if(!via.isEmpty())return via;
        via=switch(direct(mate(source),target)){
            case "father" -> "father_law";
            case "mother" -> "mother_law";
            case "brother" -> "brother_law";
            case "sister" -> female(source)?"gorumce":"baldiz";
            case "grandpa" -> "spouse_grandpa";
            case "mother_mother","father_mother" -> "spouse_grandma";
            case "nibling" -> "spouse_nibling";
            default -> "";
        };
        if(!via.isEmpty())return via;
        via=direct(mate(source),mate(target));
        if(via.equals("sister"))return "bacanak";
        if(via.equals("brother"))return "elti";
        for(String kid:kids(source))if(parents(mate(kid)).contains(target))return "dunur";
        return "";
    }
}
