package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorksiteContent;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

/** Isolated world/flight cost, deliberately NO active Planner or construction plan.
 * Direct paste is test setup only, never an in-game Builder placement shortcut. */
public final class BuilderHandFlightStressGameTest {
    private static final int W=113,D=142,H=273,CREW=8,ROUNDS=12;
    private static final BlockPos ORIGIN=new BlockPos(2048,-59,2048);
    private static long used(){return Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();}
    private static long mib(long n){return n/1048576;}
    private static long gcCount(){return ManagementFactory.getGarbageCollectorMXBeans().stream()
            .mapToLong(b->Math.max(0,b.getCollectionCount())).sum();}
    private static long gcMs(){return ManagementFactory.getGarbageCollectorMXBeans().stream()
            .mapToLong(b->Math.max(0,b.getCollectionTime())).sum();}
    private static void sample(String phase){
        System.out.println("[HAND FLIGHT HEAP] phase="+phase+" usedMiB="+mib(used())
                +" committedMiB="+mib(Runtime.getRuntime().totalMemory())
                +" maxMiB="+mib(Runtime.getRuntime().maxMemory())
                +" gcCount="+gcCount()+" gcMs="+gcMs());
    }
    private static <T extends Comparable<T>> BlockState property(BlockState s,Property<T> p,String v){
        return p.getValue(v).map(value->s.setValue(p,value)).orElse(null);
    }
    // Parse actual palette directly: the paid construction resolver intentionally
    // excludes crops, spawners and some block entities; a test paste must not.
    private static BlockState parse(String raw){
        int bracket=raw.indexOf('[');
        String name=bracket<0?raw:raw.substring(0,bracket);
        var id=Identifier.tryParse(name);
        if(id==null||!BuiltInRegistries.BLOCK.containsKey(id))return null;
        var block=BuiltInRegistries.BLOCK.getValue(id);
        BlockState state=block.defaultBlockState();
        if(bracket>=0){
            if(!raw.endsWith("]"))return null;
            for(String pair:raw.substring(bracket+1,raw.length()-1).split(",")){
                if(pair.isEmpty())continue;
                String[] parts=pair.split("=",2);
                if(parts.length!=2)return null;
                var p=block.getStateDefinition().getProperty(parts[0]);
                if(p==null)return null;
                state=property(state,p,parts[1]);
                if(state==null)return null;
            }
        }
        return state;
    }
    private static void paste(ServerLevel level) throws Exception{
        var input=System.getenv("HAND_SCHEMATIC");
        if(input==null||input.isBlank())throw new IllegalStateException("HAND_SCHEMATIC absent");
        var source=LitematicFileReader.readSolids(Path.of(input));
        if(source.blocks().size()!=327441)throw new IllegalStateException("Unexpected HAND source count");
        var palette=new HashMap<String,BlockState>();
        var unknown=new TreeMap<String,Integer>();
        int written=0,rejected=0;
        for(var cell:source.blocks()){
            int x=cell.x()-1,y=cell.y()+122,z=cell.z()+79;
            if(x<0||x>=W||y<0||y>=H||z<0||z>=D)throw new IllegalStateException("Out of HAND bounds");
            if(!palette.containsKey(cell.state()))palette.put(cell.state(),parse(cell.state()));
            BlockState state=palette.get(cell.state());
            if(state==null){unknown.merge(cell.state(),1,Integer::sum);continue;}
            BlockPos at=ORIGIN.offset(x,y,z);
            // Bulk paste with client updates and suppressed neighbor shape cascades.
            // Normal world ticks resume immediately afterward; no block-entity NBT.
            level.setBlock(at,state,18);
            if(level.getBlockState(at).equals(state))written++;else rejected++;
        }
        System.out.println("[HAND FLIGHT PASTE] source=327441 written="+written+" immediateMismatch="+rejected
                +" unknown="+unknown.values().stream().mapToInt(Integer::intValue).sum()+" unknownTypes="+unknown
                +" blockEntityNbt=false height="+H+" basementIncluded=true");
        if(written<300000)throw new IllegalStateException("Too few source cells pasted: "+written);
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=50000,skyAccess=true)
    public void pastedHandRoundTrips(GameTestHelper h){
        ServerLevel level=h.getLevel();
        boolean pasted=!"empty".equals(System.getenv("HAND_FLIGHT_SCENARIO"));
        try{
            sample("before_chunks");
            level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                    new ChunkPos((ORIGIN.getX()+W/2)>>4,(ORIGIN.getZ()+D/2)>>4),7);
            for(int cx=(ORIGIN.getX()-12)>>4;cx<=(ORIGIN.getX()+W+12)>>4;cx++)
                for(int cz=(ORIGIN.getZ()-12)>>4;cz<=(ORIGIN.getZ()+D+12)>>4;cz++)level.getChunk(cx,cz);
            sample("chunks_loaded");
            if(pasted)paste(level);
            sample("after_paste");
            var crew=new ArrayList<BuilderGolem>();
            var bottom=new ArrayList<BlockPos>();
            var top=new ArrayList<BlockPos>();
            for(int i=0;i<CREW;i++){
                // Four exterior vertical lanes on either side; same routes
                // in the empty control. Full 273-block schematic plus clearance.
                BlockPos low=ORIGIN.offset(i<4?-4:W+3,0,18+(i%4)*32);
                BlockPos high=low.above(H+2);
                level.setBlock(low.below(),Blocks.STONE.defaultBlockState(),2);
                var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
                worker.setPos(low.getX()+.5,low.getY(),low.getZ()+.5);
                worker.setPropellerEnabled(true);worker.setCreativeFlightEnabled(true);
                level.addFreshEntity(worker);
                crew.add(worker);bottom.add(low);top.add(high);
            }
            level.getServer().tickRateManager().setTickRate(1000.0F);
            long[] started={0},lastSample={0},lastSampleTick={0},legStart={0},peak={used()};
            int[] leg={0},retries={0};
            boolean[] running={false};
            System.out.println("[HAND FLIGHT START] scenario="+(pasted?"pasted":"empty")
                    +" crew="+CREW+" rounds="+ROUNDS+" verticalDistance="+(H+2));
            h.onEachTick(()->{
                long tick=h.getTick(),now=System.nanoTime();
                if(!running[0]){
                    if(tick<600)return; // allow ordinary world ticks after paste
                    sample("settled");
                    running[0]=true;started[0]=now;lastSample[0]=now;lastSampleTick[0]=tick;legStart[0]=tick;
                }
                peak[0]=Math.max(peak[0],used());
                if(tick-lastSampleTick[0]>=250){
                    double tps=(tick-lastSampleTick[0])*1e9/Math.max(1,now-lastSample[0]);
                    System.out.println("[HAND FLIGHT PROGRESS] tick="+tick+" legs="+leg[0]
                            +" windowTPS="+tps+" heapMiB="+mib(used())+" peakMiB="+mib(peak[0])
                            +" gcCount="+gcCount()+" gcMs="+gcMs()+" retries="+retries[0]);
                    lastSample[0]=now;lastSampleTick[0]=tick;
                }
                boolean arrived=true;
                for(int i=0;i<CREW;i++){
                    var worker=crew.get(i);
                    if(!worker.isAlive()){h.fail("Worker lost during flight "+i);return;}
                    BlockPos goal=(leg[0]%2==0?top:bottom).get(i);
                    if(worker.position().distanceToSqr(Vec3.atBottomCenterOf(goal))<.09
                            &&!BuilderFlight.moving(worker))continue;
                    arrived=false;
                    if(!BuilderFlight.moving(worker)&&tick%20==0){
                        if(!BuilderFlight.request(level,worker,goal))retries[0]++;
                    }
                }
                if(arrived){
                    leg[0]++;
                    System.out.println("[HAND FLIGHT LEG] leg="+leg[0]+" tick="+tick
                            +" elapsedMs="+(now-started[0])/1000000+" heapMiB="+mib(used()));
                    legStart[0]=tick;
                    if(leg[0]==ROUNDS*2){
                        sample("finished");
                        System.out.println("[HAND FLIGHT RESULT] outcome=PASS scenario="+(pasted?"pasted":"empty")
                                +" roundTripsPerWorker="+ROUNDS+" crew="+CREW+" elapsedMs="+(now-started[0])/1000000
                                +" peakMiB="+mib(peak[0])+" retries="+retries[0]);
                        h.succeed();
                    }
                }else if(tick-legStart[0]>3000){
                    System.out.println("[HAND FLIGHT RESULT] outcome=STALL scenario="+(pasted?"pasted":"empty")
                            +" legs="+leg[0]+" peakMiB="+mib(peak[0])+" retries="+retries[0]);
                    h.fail("Flight leg stalled "+leg[0]);
                }
            });
        }catch(Exception e){h.fail("HAND flight setup failed: "+e);}
    }
}
