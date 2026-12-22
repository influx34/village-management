package tr.belediye.client;

import java.util.*;

/** Couples stay side-by-side. Only actual parent links connect generations. */
final class FamilyLayout {
    static final int W=104,H=31,GAP=20,STEP=58;
    record Card(String id,int x,int y){}
    record Branch(String parent,String child,int x1,int y1,int x2,int y2,int lane){}
    record Label(String key,int count,int x,int y){}
    final Map<String,Card> cards=new LinkedHashMap<>();
    final List<Branch> links=new ArrayList<>();
    final List<Card> hearts=new ArrayList<>();
    final List<Label> labels=new ArrayList<>();
    final Map<String,Integer> groups=new HashMap<>();
    int width=0,height=0;
    private final FamilyGraph graph;
    private static final class Unit {
        String a,b;
        int x,y,rank;
        final Set<Unit> from=new LinkedHashSet<>(),to=new LinkedHashSet<>();
        int size(){return b.isEmpty()?W:W*2+GAP;}
        int middle(){return x+size()/2;}
        int center(String id){return x+W/2+(id.equals(b)?W+GAP:0);}
        int anchor(){return (int)from.stream().mapToInt(Unit::middle).average().orElse(middle());}
    }
    private final Map<String,Unit> owners=new LinkedHashMap<>();
    FamilyLayout(FamilyGraph graph){
        this.graph=graph;
        var units=new LinkedHashSet<Unit>();
        for(String id:graph.people.keySet())if(!owners.containsKey(id)){
            Unit u=new Unit(); u.a=id;u.b=graph.mate(id);
            owners.put(id,u);if(!u.b.isEmpty())owners.put(u.b,u);units.add(u);
        }
        for(String id:graph.people.keySet()){
            var u=owners.get(id);
            for(String p:graph.parents(id)){
                var parent=owners.get(p);
                if(parent==null||parent==u)continue;
                u.from.add(parent);parent.to.add(u);
            }
        }
        List<Unit> pairs=new ArrayList<>(),singles=new ArrayList<>(),departed=new ArrayList<>();
        var roots=new LinkedHashSet<>(units);
        int group=0;
        for(Unit start:units){
            if(!roots.remove(start))continue;
            if(start.from.isEmpty()&&start.to.isEmpty()){
                if(!start.b.isEmpty())pairs.add(start);
                else (graph.dead(start.a)?departed:singles).add(start);
                continue;
            }
            List<Unit> component=new ArrayList<>();component.add(start);
            for(int i=0;i<component.size();i++){
                var u=component.get(i);
                groups.put(u.a,group);
                if(!u.b.isEmpty())groups.put(u.b,group);
                for(Unit n:u.to)if(roots.remove(n))component.add(n);
                for(Unit n:u.from)if(roots.remove(n))component.add(n);
            }
            group++;
            branch(component);
        }
        grid(pairs,2,"pairs");
        grid(singles,4,"singles");
        grid(departed,4,"departed");
        // The origin is the horizontal midline, so unrelated groups can center independently.
        for(Unit u:units){
            cards.put(u.a,new Card(u.a,u.x,u.y));
            if(!u.b.isEmpty()){
                cards.put(u.b,new Card(u.b,u.x+W+GAP,u.y));
                hearts.add(new Card(u.a,u.middle(),u.y+H/2));
            }
        }
        for(var c:cards.values()){
            Unit kid=owners.get(c.id);
            int lane=0;
            for(Unit u:kid.from){
                if(u.y>=kid.y)continue; // corrupted cycle
                var parents=graph.parents(c.id);
                boolean a=parents.contains(u.a),b=parents.contains(u.b);
                if(!a&&!b)continue;
                int x=a&&b?u.middle():u.center(a?u.a:u.b);
                links.add(new Branch(a?u.a:u.b,c.id,x,u.y+(a&&b?H/2:H),c.x+W/2,c.y,lane++));
            }
        }
    }
    private static int span(List<Unit> row,int gap){
        return row.stream().mapToInt(Unit::size).sum()+gap*Math.max(0,row.size()-1);
    }
    private void grid(List<Unit> units,int columns,String key){
        if(units.isEmpty())return;
        int blockWidth=span(units.subList(0,Math.min(columns,units.size())),18);
        width=Math.max(width,blockWidth+16);
        labels.add(new Label(key,units.size(),0,height+5));height+=20;
        for(int i=0;i<units.size();i+=columns){
            var row=units.subList(i,Math.min(i+columns,units.size()));
            int x=-span(row,18)/2;
            for(var unit:row){
                unit.x=x;unit.y=height;x+=unit.size()+18;
            }
            height+=H+10;
        }
        height+=3;
    }
    private int parentX(String id,int fallback){
        return (int)graph.parents(id).stream().map(owners::get).filter(Objects::nonNull)
                .mapToInt(Unit::middle).average().orElse(fallback);
    }
    private void branch(List<Unit> component){
        var pending=new LinkedHashMap<Unit,Integer>();
        var queue=new ArrayDeque<Unit>();
        for(var u:component){pending.put(u,u.from.size());if(u.from.isEmpty())queue.add(u);}
        var sorted=new ArrayList<Unit>();
        while(!queue.isEmpty()){
            Unit u=queue.removeFirst();sorted.add(u);
            for(Unit child:u.to){
                child.rank=Math.max(child.rank,u.rank+1);
                if(pending.merge(child,-1,Integer::sum)==0)queue.add(child);
            }
        }
        for(int i=sorted.size()-1;i>=0;i--){
            var u=sorted.get(i);
            if(!u.to.isEmpty())u.rank=Math.max(u.rank,u.to.stream().mapToInt(n->n.rank).min().getAsInt()-1);
        }
        var rows=new TreeMap<Integer,List<Unit>>();
        for(Unit u:component)rows.computeIfAbsent(u.rank,k->new ArrayList<>()).add(u);
        int span=rows.values().stream().mapToInt(r->span(r,18)).max().orElse(W);
        // Give distinct founding lines their own space even if only the middle row is wide.
        width=Math.max(width,span+62);
        height+=7;
        for(var entry:rows.entrySet()){
            var row=entry.getValue();
            row.sort(Comparator.comparingInt(Unit::anchor));
            int x=-span/2;
            int spare=span-span(row,18);
            int per=spare/row.size();
            labels.add(new Label("generation",entry.getKey()+1,-span/2-19,height+11));
            for(Unit u:row){
                u.x=x+per/2;u.y=height;
                if(!u.b.isEmpty()&&parentX(u.a,u.anchor())>parentX(u.b,u.anchor())){
                    var swap=u.a;u.a=u.b;u.b=swap;
                }
                x+=u.size()+18+per;
            }
            height+=STEP;
        }
        height-=12;
    }
    boolean connected(String a,String b){return groups.containsKey(a)&&groups.get(a).equals(groups.get(b));}
    String hit(double x,double y){
        for(Card c:cards.values())if(x>=c.x&&x<c.x+W&&y>=c.y&&y<c.y+H)return c.id;
        return "";
    }
}
