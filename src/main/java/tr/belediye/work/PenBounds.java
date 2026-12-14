package tr.belediye.work;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/** A shallow pen selection follows local changes in ground height. Explicit volumes keep their marked floors. */
final class PenBounds {
    private static final int TERRAIN_RANGE=4;
    final AABB search;
    private final int lowY,highY;

    PenBounds(BlockPos min,BlockPos max) {
        lowY=min.getY();
        highY=max.getY();
        int margin=highY-lowY<=1?TERRAIN_RANGE:0;
        search=new AABB(min.getX(),lowY-margin,min.getZ(),max.getX()+1,highY+margin+1,max.getZ()+1);
    }

    boolean contains(ServerLevel level,Vec3 feet) {
        if(!search.contains(feet)) return false;
        int footY=Mth.floor(feet.y);
        if(footY>=lowY && footY<=highY) return true;
        int x=Mth.floor(feet.x),z=Mth.floor(feet.z);
        if(footY<lowY) {
            // An open dip is still in the pasture; a floor above the animal separates a lower storey.
            for(int y=footY;y<=lowY;y++)
                if(obstacleTop(level,x,y,z,feet)>feet.y+1.0e-5) return false;
        } else {
            // Solid terrain may rise through the marked height. A new floor after an air gap is another storey.
            boolean gap=false;
            for(int y=highY;y<=footY;y++) {
                double top=obstacleTop(level,x,y,z,feet);
                if(top>y && gap) return false;
                if(top<y+1.0-1.0e-5) gap=true;
            }
        }
        return true;
    }

    private static double obstacleTop(ServerLevel level,int x,int y,int z,Vec3 feet) {
        BlockPos pos=new BlockPos(x,y,z);
        var shape=level.getBlockState(pos).getCollisionShape(level,pos);
        if(shape.isEmpty()) return Double.NEGATIVE_INFINITY;
        if(shape==Shapes.block()) return y+1.0;
        double localX=feet.x-x,localZ=feet.z-z,top=Double.NEGATIVE_INFINITY;
        for(AABB part:shape.toAabbs())
            if(localX>=part.minX && localX<part.maxX && localZ>=part.minZ && localZ<part.maxZ)
                top=Math.max(top,y+part.maxY);
        return top;
    }
}
