package tr.belediye.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Bake the outside of a single rigid voxel part. A joint must never clip its moving neighbour. */
final class FamilyMesh {
    private FamilyMesh() {}
    record Box(int color,float dye,float x,float y,float z,float w,float d,float h,int band) {}
    record Face(int color,float dye,int side,float left,float right,float front,float back,float bottom,float top) {}
    private record Surface(int plane,int side,int color,float dye) {}

    // Coordinates in the source have three decimals. The belly curve needs a fourth.
    // Shared edges are computed once in integer space so 4.1-.2 and 3.9 match exactly.
    private static final int UNIT=10000;
    private static final int[] CURVE={18,54,80,97,100,90,68,35};
    private static final int[][] SIDES={{2,3},{0,1},{5,4}}; // x, depth, height -> renderer normals
    private static int fixed(float x){return Math.round(x*UNIT);}
    private static float unit(int n){return n/(float)UNIT;}

    private record Solid(int[] lo,int[] hi) {
        Solid(Box b,int stage){
            this(new int[]{fixed(b.x),fixed(b.y),fixed(b.z)},
                 new int[]{fixed(b.x)+fixed(b.w),fixed(b.y)+fixed(b.d),fixed(b.z)+fixed(b.h)});
            if(b.band>=0)lo[1]-=stage*39*CURVE[b.band];
        }
    }
    private record Rect(int left,int bottom,int right,int top) {
        // Keep only the four disjoint strips around the covered rectangle.
        void cut(ArrayList<Rect> out,int index,Solid other,int u,int v){
            int x=Math.max(left,other.lo[u]),y=Math.max(bottom,other.lo[v]);
            int r=Math.min(right,other.hi[u]),t=Math.min(top,other.hi[v]);
            if(x>=r || y>=t)return;
            out.remove(index);
            if(left<x)out.add(new Rect(left,bottom,x,top));
            if(r<right)out.add(new Rect(r,bottom,right,top));
            if(bottom<y)out.add(new Rect(x,bottom,r,y));
            if(t<top)out.add(new Rect(x,t,r,top));
        }
        Rect join(Rect b){
            if(bottom==b.bottom && top==b.top && (right==b.left || left==b.right))
                return new Rect(Math.min(left,b.left),bottom,Math.max(right,b.right),top);
            if(left==b.left && right==b.right && (top==b.bottom || bottom==b.top))
                return new Rect(left,Math.min(bottom,b.bottom),right,Math.max(top,b.top));
            return null;
        }
    }
    // Clipping can leave many small strips. Rejoin like-coloured neighbours before caching.
    private static void append(ArrayList<Rect> same,Rect patch){
        for(int i=same.size()-1;i>=0;i--){
            Rect merged=patch.join(same.get(i));
            if(merged==null)continue;
            same.remove(i);
            patch=merged;
            i=same.size();
        }
        same.add(patch);
    }
    static Face[] bake(List<Box> boxes,int stage){
        var solids=new Solid[boxes.size()];
        for(int i=0;i<solids.length;i++)solids[i]=new Solid(boxes.get(i),stage);
        var result=new ArrayList<Face>();
        var pieces=new ArrayList<Rect>();
        int[] lo=new int[3],hi=new int[3];
        for(int axis=0;axis<3;axis++){
            int u=(axis+1)%3,v=(axis+2)%3;
            var surfaces=new LinkedHashMap<Surface,ArrayList<Rect>>();
            for(int i=0;i<solids.length;i++)for(int side=0;side<2;side++){
                Solid a=solids[i];
                int plane=side==0?a.lo[axis]:a.hi[axis];
                pieces.clear();
                pieces.add(new Rect(a.lo[u],a.lo[v],a.hi[u],a.hi[v]));
                for(int j=0;j<solids.length && !pieces.isEmpty();j++){
                    if(i==j)continue;
                    Solid b=solids[j];
                    if(plane<b.lo[axis] || plane>b.hi[axis])continue;
                    // At a tie the later detail owns the patch. A solid extending beyond
                    // this plane hides it regardless of order, including touching boxes.
                    if(j<i && plane==(side==0?b.lo[axis]:b.hi[axis]))continue;
                    for(int k=pieces.size()-1;k>=0;k--)pieces.get(k).cut(pieces,k,b,u,v);
                }
                if(pieces.isEmpty())continue;
                var b=boxes.get(i);
                var surface=new Surface(plane,SIDES[axis][side],b.color,b.dye);
                var tiles=surfaces.computeIfAbsent(surface,key->new ArrayList<>());
                for(Rect patch:pieces)append(tiles,patch);
            }
            for(var entry:surfaces.entrySet()){
                var s=entry.getKey();
                lo[axis]=hi[axis]=s.plane;
                for(Rect patch:entry.getValue()){
                    lo[u]=patch.left;hi[u]=patch.right;
                    lo[v]=patch.bottom;hi[v]=patch.top;
                    result.add(new Face(s.color,s.dye,s.side,
                            unit(lo[0]),unit(hi[0]),unit(lo[1]),unit(hi[1]),unit(lo[2]),unit(hi[2])));
                }
            }
        }
        return result.toArray(Face[]::new);
    }
}
