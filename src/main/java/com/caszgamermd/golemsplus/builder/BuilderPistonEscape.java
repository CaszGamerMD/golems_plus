package com.caszgamermd.golemsplus.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Live piston occupancy is not ordinary terrain. Avoid hovering in the
 * first extension cell, and recover a body already overlapping a piston
 * by a physical outward move, never by editing the redstone machine. */
final class BuilderPistonEscape {
    private BuilderPistonEscape(){}
    private static boolean piston(BlockState s){
        return s.is(Blocks.PISTON)||s.is(Blocks.STICKY_PISTON);
    }
    private static boolean part(BlockState s){
        return s.is(Blocks.PISTON_HEAD)||s.is(Blocks.MOVING_PISTON);
    }
    private static AABB body(BuilderGolem worker,Vec3 at){
        return worker.getBoundingBox().move(at.subtract(worker.position()));
    }
    static boolean inLane(ServerLevel level,BuilderGolem worker,Vec3 at){
        AABB b=body(worker,at).deflate(1e-6);
        for(int x=(int)Math.floor(b.minX);x<=(int)Math.floor(b.maxX);x++)
            for(int y=(int)Math.floor(b.minY);y<=(int)Math.floor(b.maxY);y++)
                for(int z=(int)Math.floor(b.minZ);z<=(int)Math.floor(b.maxZ);z++){
                    BlockPos p=new BlockPos(x,y,z);
                    if(!level.hasChunkAt(p))return true;
                    if(part(level.getBlockState(p)))return true;
                    for(Direction dir:Direction.values()){
                        BlockPos base=p.relative(dir.getOpposite());
                        if(!level.hasChunkAt(base))continue;
                        BlockState s=level.getBlockState(base);
                        if(piston(s)&&s.getValue(BlockStateProperties.FACING)==dir)return true;
                    }
                }
        return false;
    }
    private static boolean overlapsPart(ServerLevel level,AABB box){
        AABB b=box.deflate(1e-6);
        for(int x=(int)Math.floor(b.minX);x<=(int)Math.floor(b.maxX);x++)
            for(int y=(int)Math.floor(b.minY);y<=(int)Math.floor(b.maxY);y++)
                for(int z=(int)Math.floor(b.minZ);z<=(int)Math.floor(b.maxZ);z++){
                    BlockPos p=new BlockPos(x,y,z);
                    if(level.hasChunkAt(p)&&part(level.getBlockState(p)))return true;
                }
        return false;
    }
    private static double overlap(AABB a,AABB b){
        return Math.max(0,Math.min(a.maxX,b.maxX)-Math.max(a.minX,b.minX))
            *Math.max(0,Math.min(a.maxY,b.maxY)-Math.max(a.minY,b.minY))
            *Math.max(0,Math.min(a.maxZ,b.maxZ)-Math.max(a.minZ,b.minZ));
    }
    private static boolean loadedDry(ServerLevel level,AABB box){
        AABB b=box.deflate(1e-6);
        for(int x=(int)Math.floor(b.minX);x<=(int)Math.floor(b.maxX);x++)
            for(int y=(int)Math.floor(b.minY);y<=(int)Math.floor(b.maxY);y++)
                for(int z=(int)Math.floor(b.minZ);z<=(int)Math.floor(b.maxZ);z++){
                    BlockPos p=new BlockPos(x,y,z);
                    if(y<level.getMinY()||y>=level.getMaxY()||!level.hasChunkAt(p)
                            ||!level.getWorldBorder().isWithinBounds(p)
                            ||!level.getFluidState(p).isEmpty())return false;
                }
        return true;
    }
    /** A normal swept collision check cannot even begin inside a shape.
     * Permit only departure from shapes already intersecting at the start:
     * overlap must never increase, and no new obstacle can be entered. */
    private static boolean outward(ServerLevel level,BuilderGolem worker,AABB start,Vec3 delta){
        AABB end=start.move(delta),swept=start.minmax(end).deflate(1e-6);
        if(!loadedDry(level,swept))return false;
        for(var shape:level.getBlockCollisions(worker,swept)){
            for(AABB obstacle:shape.toAabbs()){
                if(!swept.intersects(obstacle))continue;
                double original=overlap(start,obstacle);
                if(original<=1e-9)return false;
                if(start.getCenter().subtract(obstacle.getCenter()).dot(delta)<-1e-9)return false;
                double previous=original;
                for(int i=1;i<=8;i++){
                    double next=overlap(start.move(delta.scale(i/8.0)),obstacle);
                    if(next>previous+1e-9)return false;
                    previous=next;
                }
            }
        }
        return true;
    }
    static boolean tick(ServerLevel level,BuilderGolem worker){
        if(!BuilderFlight.creative(worker)||!overlapsPart(level,worker.getBoundingBox()))return false;
        Vec3 from=worker.position();
        AABB start=worker.getBoundingBox();
        for(Direction dir:new Direction[]{Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST,Direction.DOWN}){
            for(double distance:new double[]{.25,.5,.75,1,1.25,1.5,2,2.5,3}){
                Vec3 delta=new Vec3(dir.getStepX()*distance,dir.getStepY()*distance,dir.getStepZ()*distance);
                Vec3 end=from.add(delta);
                if(!BuilderFlight.clear(level,worker,end)||inLane(level,worker,end)
                        ||!outward(level,worker,start,delta))continue;
                // Actual movement is bounded, with normal vanilla collision
                // resolution. No setPos, no noPhysics, no block removal.
                BuilderFlight.stop(worker);
                worker.getNavigation().stop();
                worker.setNoGravity(true);
                worker.setDeltaMovement(Vec3.ZERO);
                Vec3 step=delta.scale(Math.min(1,.25/distance));
                worker.move(MoverType.SELF,step);
                worker.setDeltaMovement(Vec3.ZERO);
                if(worker.position().distanceToSqr(from)>1e-8){
                    if(!overlapsPart(level,worker.getBoundingBox()))
                        System.out.println("[HAT PISTON EXIT] worker="+worker.getUUID()+" from="+from+" to="+worker.position());
                    return true;
                }
            }
        }
        return false;
    }
}
