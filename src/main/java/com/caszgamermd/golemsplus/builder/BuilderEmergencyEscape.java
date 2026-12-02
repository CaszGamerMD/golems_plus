package com.caszgamermd.golemsplus.builder;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Last resort: borrow exactly one paid inert block, prove a full-body
 * route before editing, and restore the exact state without item drops. */
final class BuilderEmergencyEscape {
    private BuilderEmergencyEscape(){}
    private record Debt(BlockPos cell,BlockState state,Vec3 exit){}
    private record Failure(Vec3 position,long nextProbe){}
    private static final Map<BuilderGolem,Debt> debts=new WeakHashMap<>();
    private static final Map<BuilderGolem,Failure> failures=new WeakHashMap<>();

    static boolean active(BuilderGolem worker){return debts.containsKey(worker);}
    static boolean crewHolding(ServerLevel level,BuilderGolem worker){
        for(var other:debts.keySet())
            if(other!=null&&other!=worker&&other.level()==level&&other.home().equals(worker.home()))return true;
        return false;
    }

    // Only explicitly inert full blocks. Unknown blocks, waterlogged
    // blocks, redstone, logs, gravity blocks and block entities fail closed.
    private static boolean inert(BlockState s){
        return s.is(Blocks.STONE)||s.is(Blocks.COBBLESTONE)||s.is(Blocks.SMOOTH_STONE)
            ||s.is(Blocks.STONE_BRICKS)||s.is(Blocks.DEEPSLATE)||s.is(Blocks.COBBLED_DEEPSLATE)
            ||s.is(Blocks.DEEPSLATE_BRICKS)||s.is(Blocks.DEEPSLATE_TILES)
            ||s.is(Blocks.BRICKS)||s.is(Blocks.ANDESITE)||s.is(Blocks.DIORITE)||s.is(Blocks.GRANITE)
            ||s.is(Blocks.POLISHED_ANDESITE)||s.is(Blocks.POLISHED_DIORITE)||s.is(Blocks.POLISHED_GRANITE)
            ||isVanillaConcrete(s);
    }
    private static boolean isVanillaConcrete(BlockState state){
        String id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        return id.equals("minecraft:white_concrete")||id.equals("minecraft:orange_concrete")
            ||id.equals("minecraft:magenta_concrete")||id.equals("minecraft:light_blue_concrete")
            ||id.equals("minecraft:yellow_concrete")||id.equals("minecraft:lime_concrete")
            ||id.equals("minecraft:pink_concrete")||id.equals("minecraft:gray_concrete")
            ||id.equals("minecraft:light_gray_concrete")||id.equals("minecraft:cyan_concrete")
            ||id.equals("minecraft:purple_concrete")||id.equals("minecraft:blue_concrete")
            ||id.equals("minecraft:brown_concrete")||id.equals("minecraft:green_concrete")
            ||id.equals("minecraft:red_concrete")||id.equals("minecraft:black_concrete");
    }
    static boolean safeToBorrow(ServerLevel level,BlockPos cell){
        if(!level.hasChunkAt(cell)||!inert(level.getBlockState(cell)))return false;
        // A complete two-block halo must be dry air or inert full blocks.
        for(int dx=-2;dx<=2;dx++)for(int dy=-2;dy<=2;dy++)for(int dz=-2;dz<=2;dz++){
            BlockPos p=cell.offset(dx,dy,dz);
            if(p.getY()<level.getMinY()||p.getY()>=level.getMaxY()
                    ||!level.hasChunkAt(p)||!level.getWorldBorder().isWithinBounds(p))return false;
            BlockState s=level.getBlockState(p);
            if(!s.getFluidState().isEmpty()||(!s.isAir()&&!inert(s))
                    ||level.getBlockEntity(p)!=null)return false;
        }
        return true;
    }
    private static AABB body(BuilderGolem worker,Vec3 at){
        return worker.getBoundingBox().move(at.subtract(worker.position()));
    }
    // Require literal air throughout the swept body, except the one
    // hypothetical removed cube. Never assume a partial block is safe.
    private static boolean air(ServerLevel level,AABB box,BlockPos ignore){
        AABB b=box.deflate(1e-6);
        for(int x=(int)Math.floor(b.minX);x<=(int)Math.floor(b.maxX);x++)
            for(int y=(int)Math.floor(b.minY);y<=(int)Math.floor(b.maxY);y++)
                for(int z=(int)Math.floor(b.minZ);z<=(int)Math.floor(b.maxZ);z++){
                    BlockPos p=new BlockPos(x,y,z);
                    if(y<level.getMinY()||y>=level.getMaxY()||!level.hasChunkAt(p)
                            ||!level.getWorldBorder().isWithinBounds(p))return false;
                    if(!p.equals(ignore)&&!level.getBlockState(p).isAir())return false;
                }
        return true;
    }
    private static boolean noOtherBody(ServerLevel level,BuilderGolem worker,AABB box){
        return level.getEntitiesOfClass(LivingEntity.class,box,e->e!=worker&&e.isAlive()).isEmpty();
    }
    static boolean afterFailedRoute(ServerLevel level,BuilderGolem worker){
        if(!BuilderFlight.creative(worker)||BuilderFlight.moving(worker)||active(worker))return false;
        long now=level.getGameTime();
        var f=failures.get(worker);
        if(f==null||f.position().distanceToSqr(worker.position())>.25){
            failures.put(worker,new Failure(worker.position(),now+100));return false;
        }
        if(now<f.nextProbe())return false;
        failures.put(worker,new Failure(f.position(),now+100));
        if(worker.owner()==null||crewHolding(level,worker))return false;
        ServerPlayer owner=level.getServer().getPlayerList().getPlayer(worker.owner());
        if(owner==null||owner.level()!=level)return false;
        return tryBorrow(level,worker,owner,BuilderBuildService.flightActiveY(level,worker),
                p->BuilderBuildService.mayBorrowCompletedCell(level,worker,p));
    }
    static boolean tryBorrow(ServerLevel level,BuilderGolem worker,ServerPlayer owner,
            int frontier,Predicate<BlockPos> approved){
        if(!BuilderFlight.creative(worker)||BuilderFlight.moving(worker)||active(worker)
                ||crewHolding(level,worker))return false;
        Vec3 from=worker.position();
        AABB start=body(worker,from);
        // Do not edit around a body already intersecting a moving piston.
        if(!air(level,start,null))return false;
        for(Direction dir:new Direction[]{Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST}){
            for(double distance:new double[]{1,1.5,2,2.5,3,3.25,3.5}){
                Vec3 exit=from.add(dir.getStepX()*distance,dir.getStepY()*distance,dir.getStepZ()*distance);
                AABB end=body(worker,exit),swept=start.minmax(end);
                if(!air(level,end,null)||!noOtherBody(level,worker,swept))continue;
                double skyY=Math.max(exit.y+3,frontier+2);
                if(skyY-exit.y>12||!air(level,end.minmax(body(worker,new Vec3(exit.x,skyY,exit.z))),null))continue;
                if(air(level,swept,null))continue;
                for(int x=(int)Math.floor(swept.minX);x<=(int)Math.floor(swept.maxX);x++)
                    for(int y=(int)Math.floor(swept.minY);y<=(int)Math.floor(swept.maxY);y++)
                        for(int z=(int)Math.floor(swept.minZ);z<=(int)Math.floor(swept.maxZ);z++){
                            BlockPos cell=new BlockPos(x,y,z);
                            if(!swept.intersects(new AABB(cell))||end.intersects(new AABB(cell).inflate(.10))
                                    ||from.distanceToSqr(Vec3.atCenterOf(cell))>9
                                    ||exit.distanceToSqr(Vec3.atCenterOf(cell))>9
                                    ||!safeToBorrow(level,cell)||!level.mayInteract(owner,cell)
                                    ||!air(level,swept,cell)||!approved.test(cell))continue;
                            BlockState state=level.getBlockState(cell);
                            debts.put(worker,new Debt(cell,state,exit));
                            if(!level.setBlock(cell,Blocks.AIR.defaultBlockState(),3)){
                                if(level.getBlockState(cell).equals(state))debts.remove(worker);
                                return active(worker);
                            }
                            // Preserve a placement yield across the loan; after
                            // restoration the worker must still clear that cell.
                            System.out.println("[HAT BORROW] worker="+worker.getUUID()+" cell="+cell+" state="+state+" exit="+exit);
                            BuilderFlight.stop(worker);
                            // Movement is exclusively owned by this debt
                            // on the worker's next actual entity tick.
                            return true;
                        }
            }
        }
        return false;
    }
    static boolean tick(ServerLevel level,BuilderGolem worker){
        Debt d=debts.get(worker);
        if(d==null)return false;
        if(!level.hasChunkAt(d.cell()))return true;
        BlockState live=level.getBlockState(d.cell());
        if(live.equals(d.state())){
            debts.remove(worker);failures.remove(worker);return true;
        }
        if(!live.isAir())return true;
        if(BuilderFlight.moving(worker))BuilderFlight.stop(worker);
        boolean atExit=worker.position().distanceToSqr(d.exit())<.0004;
        if(!atExit){
            Vec3 from=worker.position(),delta=d.exit().subtract(from);
            double distance=delta.length();
            Vec3 next=from.add(delta.scale(Math.min(1,.35/distance)));
            AABB swept=body(worker,from).minmax(body(worker,next));
            if(air(level,swept,null)&&noOtherBody(level,worker,swept)
                    &&BuilderFlight.emergencyStep(level,worker,d.exit()))return true;
        }
        // Restore from the present safe pose if an external edit blocked
        // the flight; never overwrite a different block or another body.
        AABB cell=new AABB(d.cell()).inflate(.10);
        if(worker.getBoundingBox().intersects(cell)
                ||worker.position().distanceToSqr(Vec3.atCenterOf(d.cell()))>9
                ||!noOtherBody(level,worker,cell))return true;
        if(level.setBlock(d.cell(),d.state(),3)&&level.getBlockState(d.cell()).equals(d.state())){
            debts.remove(worker);failures.remove(worker);
            System.out.println("[HAT RESTORE] worker="+worker.getUUID()+" cell="+d.cell()+" escaped="+atExit);
        }
        return true;
    }
    static void save(BuilderGolem worker,ValueOutput out){
        Debt d=debts.get(worker);if(d==null)return;
        out.store("escape_borrow_cell",BlockPos.CODEC,d.cell());
        out.store("escape_borrow_state",BlockState.CODEC,d.state());
        out.putDouble("escape_exit_x",d.exit().x);
        out.putDouble("escape_exit_y",d.exit().y);
        out.putDouble("escape_exit_z",d.exit().z);
    }
    static void load(BuilderGolem worker,ValueInput in){
        debts.remove(worker);failures.remove(worker);
        var cell=in.read("escape_borrow_cell",BlockPos.CODEC);
        var state=in.read("escape_borrow_state",BlockState.CODEC);
        if(cell.isPresent()&&state.isPresent()&&inert(state.get())){
            Vec3 exit=new Vec3(in.getDoubleOr("escape_exit_x",worker.getX()),
                in.getDoubleOr("escape_exit_y",worker.getY()),in.getDoubleOr("escape_exit_z",worker.getZ()));
            debts.put(worker,new Debt(cell.get(),state.get(),exit));
        }
    }
}
