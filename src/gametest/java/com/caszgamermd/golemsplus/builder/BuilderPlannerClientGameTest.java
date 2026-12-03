package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

/** Real client UI, integrated server, simulated pointer and keyboard.
 * Only the fixture world and captured hologram are injected; the planner
 * itself is opened via a normal block interaction and all subsequent
 * configuration is performed by clicking rendered widgets.
 */
@SuppressWarnings("UnstableApiUsage")
public final class BuilderPlannerClientGameTest implements FabricClientGameTest {
    private static final BlockPos TABLE=new BlockPos(0,200,2);
    private static final BlockPos CRATE=new BlockPos(2,200,1);
    private static final BlockPos ORIGIN=new BlockPos(5,200,5);
    private static void require(boolean value,String message){
        if(!value)throw new AssertionError(message);
    }
    private static WorkerStationBlockEntity table(net.minecraft.server.MinecraftServer server){
        return (WorkerStationBlockEntity)server.overworld().getBlockEntity(TABLE);
    }
    private static void click(ClientGameTestContext context,String label){click(context,label,()->{});}
    private static void click(ClientGameTestContext context,String label,Runnable beforePress){
        double[] xy=context.computeOnClient(mc->{
            var screen=mc.gui.screen();
            require(screen instanceof BuilderPlannerScreen,"Planner not open: "+screen);
            var button=screen.children().stream().filter(Button.class::isInstance)
                    .map(Button.class::cast)
                    .filter(b->b.getMessage().getString().equals(label)).findFirst()
                    .orElseThrow(()->new AssertionError("Missing button "+label));
            require(button.active&&button.visible,"Disabled button: "+label);
            var window=mc.getWindow();
            require(button.getX()>=0&&button.getY()>=0
                    &&button.getX()+button.getWidth()<=window.getGuiScaledWidth()
                    &&button.getY()+button.getHeight()<=window.getGuiScaledHeight(),
                    "Button clipped: "+label);
            return new double[]{
                (button.getX()+button.getWidth()/2.0)*window.getScreenWidth()/window.getGuiScaledWidth(),
                (button.getY()+button.getHeight()/2.0)*window.getScreenHeight()/window.getGuiScaledHeight()};
        });
        context.getInput().setCursorPos(xy[0],xy[1]);
        beforePress.run();
        context.getInput().pressMouse(0);
        context.waitTicks(8);
        System.out.println("[PLANNER UI CLICK] "+label);
    }
    private static void open(ClientGameTestContext context){
        context.getInput().lookAt(TABLE);
        context.waitTicks(3);
        context.getInput().pressMouse(1);
        context.waitForScreen(BuilderPlannerScreen.class);
        context.waitTicks(8);
    }
    private static void upload(ClientGameTestContext context,byte[] data){
        context.runOnClient(mc->{
            UUID token=UUID.randomUUID();
            int count=(data.length+BuilderUploadNetworking.PART_SIZE-1)/BuilderUploadNetworking.PART_SIZE;
            for(int i=0;i<count;i++){
                int start=i*BuilderUploadNetworking.PART_SIZE;
                ClientPlayNetworking.send(new BuilderUploadNetworking.Piece(TABLE,token,i,count,data.length,
                        ORIGIN,0,0,"Client planner fixture",true,java.util.Arrays.copyOfRange(data,start,
                        Math.min(data.length,start+BuilderUploadNetworking.PART_SIZE))));
            }
        });
        context.waitTicks(15);
    }
    private static final String LITE_NAME="Client planner fixture";
    private static boolean largeBuild(){
        return "true".equals(System.getenv("GOLEMS_CLIENT_LARGE_BUILD"));
    }
    private static int width(){return largeBuild()?10:3;}
    private static int depth(){return largeBuild()?10:2;}
    private static int height(){return largeBuild()?4:1;}
    private static BlockPos sourceOrigin(){return largeBuild()?new BlockPos(9,200,-10):new BlockPos(9,200,1);}
    private static boolean included(int x,int y,int z){
        return y==0||x==0||z==0||x==width()-1||z==depth()-1;
    }
    private static List<BlockPos> expectedBlocks(){
        var cells=new ArrayList<BlockPos>();
        for(int y=0;y<height();y++)for(int x=0;x<width();x++)for(int z=0;z<depth();z++)
            if(included(x,y,z))cells.add(ORIGIN.offset(x,y,z));
        return List.copyOf(cells);
    }
    private static boolean litematica(){
        return "true".equals(System.getenv("GOLEMS_LITEMATICA_CLIENT"));
    }
    /** Build a tiny real file through Litematica's own save API, reload it
     * through SchematicHolder, and register an actual hologram. The planner
     * must discover and capture that hologram via its ordinary UI.
     * Reflection keeps the baseline tests independent of optional mods. */
    private static void prepareLitematica(ClientGameTestContext context){
        context.runOnClient(mc->{
            try{
                require(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("litematica")
                        &&net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("malilib"),
                        "Pinned Litematica/MaLiLib dependencies missing");
                var selectionClass=Class.forName("fi.dy.masa.litematica.selection.AreaSelection");
                var boxClass=Class.forName("fi.dy.masa.litematica.selection.Box");
                var schematicClass=Class.forName("fi.dy.masa.litematica.schematic.LitematicaSchematic");
                var infoClass=Class.forName(schematicClass.getName()+"$SchematicSaveInfo");
                var consumer=Class.forName("fi.dy.masa.malilib.interfaces.IStringConsumer");
                var selection=selectionClass.getConstructor().newInstance();
                selectionClass.getMethod("setName",String.class).invoke(selection,LITE_NAME);
                var box=boxClass.getConstructor(BlockPos.class,BlockPos.class,String.class)
                        .newInstance(sourceOrigin().below(),sourceOrigin().offset(width()-1,height()-1,depth()-1),"Fixture");
                selectionClass.getMethod("addSubRegionBox",boxClass,boolean.class).invoke(selection,box,true);
                selectionClass.getMethod("setExplicitOrigin",BlockPos.class)
                        .invoke(selection,sourceOrigin());
                var saveInfo=infoClass.getConstructor(boolean.class,boolean.class,boolean.class,boolean.class)
                        .newInstance(false,false,true,false);
                Object log=java.lang.reflect.Proxy.newProxyInstance(consumer.getClassLoader(),
                        new Class<?>[]{consumer},(proxy,method,args)->{
                            System.out.println("[LITEMATICA SAVE] "+java.util.Arrays.toString(args));return null;});
                var schematic=schematicClass.getMethod("createFromWorld",
                        net.minecraft.world.level.Level.class,selectionClass,infoClass,String.class,consumer)
                        .invoke(null,mc.level,selection,saveInfo,"Fabric client test",log);
                require(schematic!=null,"Litematica could not capture fixture world");
                var data=Class.forName("fi.dy.masa.litematica.data.DataManager");
                var folder=(java.nio.file.Path)data.getMethod("getSchematicsBaseDirectory").invoke(null);
                java.nio.file.Files.createDirectories(folder);
                String filename="golems-client-fixture";
                require(Boolean.TRUE.equals(schematicClass.getMethod("writeToFile",
                        java.nio.file.Path.class,String.class,boolean.class)
                        .invoke(schematic,folder,filename,true)),"Litematica save failed");
                var file=folder.resolve(filename+".litematic");
                require(java.nio.file.Files.isRegularFile(file),"Fixture file missing");
                var holderClass=Class.forName("fi.dy.masa.litematica.data.SchematicHolder");
                var holder=holderClass.getMethod("getInstance").invoke(null);
                var loaded=holderClass.getMethod("getOrLoad",java.nio.file.Path.class).invoke(holder,file);
                require(loaded!=null,"Litematica file reload failed");
                var placementClass=Class.forName("fi.dy.masa.litematica.schematic.placement.SchematicPlacement");
                var placement=placementClass.getMethod("createFor",schematicClass,BlockPos.class,
                        String.class,boolean.class,boolean.class)
                        .invoke(null,loaded,ORIGIN,LITE_NAME,true,true);
                var manager=data.getMethod("getSchematicPlacementManager").invoke(null);
                manager.getClass().getMethod("addSchematicPlacement",placementClass,boolean.class)
                        .invoke(manager,placement,false);
                manager.getClass().getMethod("setSelectedSchematicPlacement",placementClass)
                        .invoke(manager,placement);
                System.out.println("[LITEMATICA PLACEMENT CREATED] "+file);
            }catch(Exception e){throw new IllegalStateException("Real Litematica fixture failed",e);}
        });
        context.waitFor(mc->{
            try{
                var ghost=Class.forName("fi.dy.masa.litematica.world.SchematicWorldHandler")
                        .getMethod("getSchematicWorld").invoke(null);
                if(!(ghost instanceof net.minecraft.world.level.BlockGetter g))return false;
                if(!g.getBlockState(new BlockPos(5,199,5)).is(Blocks.GOLD_BLOCK))return false;
                for(BlockPos p:expectedBlocks())
                    if(!g.getBlockState(p).is(Blocks.SMOOTH_STONE))return false;
                return true;
            }catch(Exception ex){throw new IllegalStateException(ex);}
        });
        context.takeScreenshot("00-real-litematica-hologram");
    }
    private static void importPlacement(ClientGameTestContext context,byte[] data){
        if(!litematica()){upload(context,data);return;}
        click(context,"+ NEW JOB");
        context.takeScreenshot("placement-picker");
        click(context,LITE_NAME+" @ "+ORIGIN.toShortString());
        context.waitTicks(20);
        System.out.println("[LITEMATICA IMPORT CLICK] real placement list and capture");
    }
    private static boolean domeBuild(){
        return "true".equals(System.getenv("GOLEMS_CLIENT_DOME_BUILD"));
    }
    private record DomeCell(BlockPos pos,net.minecraft.world.level.block.state.BlockState state){}
    private static List<DomeCell> domeCells(List<BuilderConstructionPlan.Step> steps){
        var cells=new ArrayList<DomeCell>();
        for(var step:steps){
            if(step.ignorePlant())continue;
            var expected=BuilderBlockResolver.resolve(step.encodedState(),BuildSite.Rotation.NONE,BuildSite.Mirror.NONE);
            require(expected!=null,"Unresolved dome block: "+step.encodedState());
            cells.add(new DomeCell(new BlockPos(step.x(),step.y(),step.z()),expected.state()));
            if(step.companion()!=null){
                var part=step.companion();
                var state=BuilderBlockResolver.resolve(part.encodedState(),BuildSite.Rotation.NONE,BuildSite.Mirror.NONE);
                require(state!=null,"Unresolved dome companion: "+part.encodedState());
                cells.add(new DomeCell(BuilderMultiblock.position(part),state.state()));
            }
        }
        return List.copyOf(cells);
    }
    private static int physicalDomeCount(net.minecraft.server.level.ServerLevel level,List<DomeCell> cells){
        int count=0;
        for(var cell:cells)
            if(BuilderPlacementState.matches(level.getBlockState(cell.pos()),cell.state()))count++;
        return count;
    }
    private record DomeSample(long tick,int done,int cleared,int unresolved,boolean complete,
            String problem,List<net.minecraft.world.phys.Vec3> positions){}
    private static DomeSample domeSample(net.minecraft.server.MinecraftServer s,List<BuilderGolem> workers){
        var t=table(s);
        return new DomeSample(s.overworld().getGameTime(),t.builderWorkDone(),t.builderClearCursor(),
                t.builderUnresolved(),t.phase()==com.caszgamermd.golemsplus.worker.WorkerPhase.COMPLETE,
                t.problem(),workers.stream().map(BuilderGolem::position).toList());
    }
    private static boolean crewMoved(DomeSample a,DomeSample b){
        for(int i=0;i<a.positions().size();i++)
            if(a.positions().get(i).distanceToSqr(b.positions().get(i))>=.0625)return true;
        return false;
    }
    /** The original user's Dome, checksum-verified by BuilderDomeFixture.
     * Never prefill the destination with its blocks; only the ground and
     * the external workstation are fixture setup. All construction starts
     * through the actual client GUI and is audited independently of the ledger. */
    private static void runDome(ClientGameTestContext context){
        try(var game=context.worldBuilder().create()){
            var server=game.getServer();
            var file=BuilderDomeFixture.unpack();
            var schematic=LitematicFileReader.read(file);
            require(schematic.blocks().size()==3537,"Unexpected source dome size");
            var all=new ArrayList<LitematicFileReader.Block>(schematic.blocks());
            all.addAll(schematic.airBlocks());
            int minX=all.stream().mapToInt(LitematicFileReader.Block::x).min().orElseThrow();
            int minY=all.stream().mapToInt(LitematicFileReader.Block::y).min().orElseThrow();
            int minZ=all.stream().mapToInt(LitematicFileReader.Block::z).min().orElseThrow();
            int maxX=all.stream().mapToInt(LitematicFileReader.Block::x).max().orElseThrow();
            int maxY=all.stream().mapToInt(LitematicFileReader.Block::y).max().orElseThrow();
            int maxZ=all.stream().mapToInt(LitematicFileReader.Block::z).max().orElseThrow();
            BlockPos anchor=new BlockPos(8-minX,200-minY,8-minZ);
            int east=8+maxX-minX,south=8+maxZ-minZ,top=200+maxY-minY;
            BlockPos center=new BlockPos((8+east)/2,200+(top-200)/2,(8+south)/2);
            var plan=server.computeOnServer(s->BuilderConstructionPlan.create(schematic,
                    new BuildSite(anchor.getX(),anchor.getY(),anchor.getZ(),
                            BuildSite.Rotation.NONE,BuildSite.Mirror.NONE),true));
            int required=plan.steps().stream().filter(step->!step.ignorePlant())
                    .mapToInt(step->step.companion()==null?1:2).sum();
            require(required==3493,"Dome required count changed: "+required);
            require(plan.unsupported().isEmpty(),"Unsupported dome states: "+plan.unsupported());
            var cells=server.computeOnServer(s->domeCells(plan.steps()));
            require(cells.size()==required,"Dome audit size mismatch");
            System.out.println("[DOME CLIENT FIXTURE] occupied=3537 required="+required
                    +" bounds=8,200,8 through "+east+","+top+","+south+" anchor="+anchor);
            server.runCommand("gamemode creative @a");
            server.runCommand("tp @a 0.5 200 0.5");
            server.runCommand("fill -5 199 -5 "+(east+4)+" 199 "+(south+4)+" minecraft:stone");
            for(int y=200;y<=top+2;y++)
                server.runCommand("fill -5 "+y+" -5 "+(east+4)+" "+y+" "+(south+4)+" minecraft:air");
            server.runOnServer(s->{
                var level=s.overworld();
                level.setBlock(TABLE,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
                level.setBlock(CRATE,WorksiteContent.CREATIVE_CRATE.defaultBlockState(),3);
            });
            context.runOnClient(mc->mc.options.guiScale().set(2));
            context.getInput().resizeWindow(1600,1000);
            context.waitFor(mc->mc.level!=null
                    &&mc.level.getBlockState(TABLE).is(WorksiteContent.BUILDER_TABLE));
            context.runOnClient(mc->{
                try{
                    require(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("litematica"),
                            "Dome scenario requires Litematica");
                    var data=Class.forName("fi.dy.masa.litematica.data.DataManager");
                    var folder=(java.nio.file.Path)data.getMethod("getSchematicsBaseDirectory").invoke(null);
                    java.nio.file.Files.createDirectories(folder);
                    var copied=folder.resolve("golems-client-original-dome.litematic");
                    java.nio.file.Files.copy(file,copied,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    var holderClass=Class.forName("fi.dy.masa.litematica.data.SchematicHolder");
                    var holder=holderClass.getMethod("getInstance").invoke(null);
                    var loaded=holderClass.getMethod("getOrLoad",java.nio.file.Path.class).invoke(holder,copied);
                    require(loaded!=null,"Litematica could not load original dome");
                    var schematicClass=Class.forName("fi.dy.masa.litematica.schematic.LitematicaSchematic");
                    var placementClass=Class.forName("fi.dy.masa.litematica.schematic.placement.SchematicPlacement");
                    var placement=placementClass.getMethod("createFor",schematicClass,BlockPos.class,
                            String.class,boolean.class,boolean.class)
                            .invoke(null,loaded,anchor,"Original Dome",true,true);
                    var manager=data.getMethod("getSchematicPlacementManager").invoke(null);
                    manager.getClass().getMethod("addSchematicPlacement",placementClass,boolean.class)
                            .invoke(manager,placement,false);
                    manager.getClass().getMethod("setSelectedSchematicPlacement",placementClass)
                            .invoke(manager,placement);
                }catch(Exception ex){throw new IllegalStateException("Original dome placement failed",ex);}
            });
            long hologramBegan=System.nanoTime();
            int loaded=0;
            System.out.println("[DOME STAGE] waiting for hologram");
            for(int attempt=0;attempt<240;attempt++){
                loaded=context.computeOnClient(mc->{
                    try{
                        var ghost=Class.forName("fi.dy.masa.litematica.world.SchematicWorldHandler")
                                .getMethod("getSchematicWorld").invoke(null);
                        if(!(ghost instanceof net.minecraft.world.level.BlockGetter g))return 0;
                        int count=0;
                        for(var b:schematic.blocks())
                            if(!g.getBlockState(anchor.offset(b.x(),b.y(),b.z())).isAir())count++;
                        return count;
                    }catch(Exception ex){throw new IllegalStateException(ex);}
                });
                if(loaded==schematic.blocks().size())break;
                if(attempt%10==0)System.out.println("[DOME HOLOGRAM] loaded="+loaded+"/"+schematic.blocks().size());
                if(System.nanoTime()-hologramBegan>=120_000_000_000L)break;
                context.waitTicks(20);
            }
            require(loaded==schematic.blocks().size(),"Dome hologram incomplete: "+loaded+"/"+schematic.blocks().size());
            System.out.println("[DOME STAGE] hologram ready; configuring Planner");
            context.getInput().lookAt(center);
            context.takeScreenshot("dome-01-hologram");
            open(context);
            click(context,"+ NEW JOB");
            context.takeScreenshot("dome-02-picker");
            click(context,"Original Dome @ "+anchor.toShortString());
            context.waitTicks(20);
            require(server.computeOnServer(s->table(s).builderJobs().size()==1),"Dome import failed");
            click(context,"IGNORE CROPS/PLANTS: OFF");
            require(server.computeOnServer(s->table(s).builderIgnorePlants()),"Dome vegetation filter failed");
            click(context,"PREVIEW");
            for(int i=1;i<4;i++)click(context,"CREW +");
            require(server.computeOnServer(s->table(s).crewTarget()==4),"Dome crew configuration failed");
            context.takeScreenshot("dome-03-configured");
            click(context,"STORAGE");
            context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            context.waitForScreen(null);
            context.getInput().lookAt(CRATE);
            context.waitTicks(3);
            context.getInput().pressMouse(1);
            context.waitTicks(8);
            require(server.computeOnServer(s->CRATE.equals(table(s).builderMaterialStorage())),"Dome crate link failed");
            open(context);
            var workers=new ArrayList<BuilderGolem>();
            server.runOnServer(s->{
                var player=s.getPlayerList().getPlayers().getFirst();
                for(int i=0;i<4;i++){
                    var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,s.overworld());
                    worker.assign(TABLE,player.getUUID());
                    worker.setPos(3.5+i%2,200,3.5+i/2);
                    s.overworld().addFreshEntity(worker);
                    require(table(s).registerBuilderWorker(worker.getUUID()),"Dome worker registration failed");
                    workers.add(worker);
                }
            });
            context.waitTicks(8);
            require(server.computeOnServer(s->physicalDomeCount(s.overworld(),cells))==0,
                    "Dome destination was not empty before Start");
            click(context,"START");
            require(server.computeOnServer(s->table(s).activeOrder()!=null),"Dome Start UI failed");
            context.takeScreenshot("dome-04-start");
            context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            context.waitForScreen(null);
            context.getInput().lookAt(center);
            int best=0,built=0,nextMilestone=25;
            long began=System.nanoTime(),lastSampleAt=began,lowTpsSince=-1;
            var previous=server.computeOnServer(s->domeSample(s,workers));
            long initialTick=previous.tick(),lastWorkTick=initialTick,lastActiveTick=initialTick;
            int bestDone=previous.done(),bestClear=previous.cleared();
            boolean complete=false;
            String stop="wall/tick construction limit";
            System.out.println("[DOME STAGE] construction monitoring started");
            for(int sample=1;sample<=1200;sample++){
                context.waitTicks(20);
                var now=server.computeOnServer(s->domeSample(s,workers));
                long clock=System.nanoTime(),tick=now.tick()-initialTick;
                double tps=(now.tick()-previous.tick())*1_000_000_000.0/Math.max(1,clock-lastSampleAt);
                if(tps<15){if(lowTpsSince<0)lowTpsSince=lastSampleAt;}else lowTpsSince=-1;
                if(now.done()>bestDone||now.cleared()>bestClear){
                    lastWorkTick=now.tick();lastActiveTick=now.tick();
                    bestDone=Math.max(bestDone,now.done());bestClear=Math.max(bestClear,now.cleared());
                }
                if(crewMoved(previous,now))lastActiveTick=now.tick();
                if(sample%10==0||now.complete()){
                    built=server.computeOnServer(s->physicalDomeCount(s.overworld(),cells));
                    if(built>best){best=built;lastWorkTick=now.tick();lastActiveTick=now.tick();}
                    System.out.println("[DOME CLIENT PROGRESS] "+built+"/"+required+" ledger="+now.done()
                            +" clear="+now.cleared()+" unresolved="+now.unresolved()+" tick="+tick
                            +" tps="+String.format(java.util.Locale.ROOT,"%.1f",tps)+" problem="+now.problem());
                    if(built*100>=required*nextMilestone&&nextMilestone<=75){
                        context.takeScreenshot("dome-progress-"+nextMilestone);nextMilestone+=25;
                    }
                }
                if(now.complete()){complete=true;stop="planner complete";break;}
                if(lowTpsSince>=0&&clock-lowTpsSince>=300_000_000_000L){stop="TPS below 15 for five minutes";break;}
                if(now.tick()-lastActiveTick>=300){
                    built=server.computeOnServer(s->physicalDomeCount(s.overworld(),cells));
                    if(built>best){best=built;lastWorkTick=now.tick();lastActiveTick=now.tick();}
                    else {stop="all crew stationary and no work progress for 300 ticks";break;}
                }
                if(now.tick()-lastWorkTick>=2400){stop="no net work progress for 2400 ticks despite crew motion";break;}
                if(tick>=24000||clock-began>=1_200_000_000_000L)break;
                previous=now;lastSampleAt=clock;
            }
            built=server.computeOnServer(s->physicalDomeCount(s.overworld(),cells));
            var finalSample=server.computeOnServer(s->domeSample(s,workers));
            System.out.println("[DOME CLIENT RESULT] reason="+stop+" physical="+built+"/"+required
                    +" complete="+complete+" best="+Math.max(best,built)+" ledger="+finalSample.done()
                    +" clear="+finalSample.cleared()+" unresolved="+finalSample.unresolved()
                    +" ticks="+(finalSample.tick()-initialTick)+" elapsedMs="+((System.nanoTime()-began)/1_000_000)
                    +" problem="+finalSample.problem());
            for(String trace:server.computeOnServer(s->workers.stream().map(worker->
                    worker.getName().getString()+" alive="+worker.isAlive()+" pos="+worker.position()
                    +" claim="+table(s).claimedStep(worker.getUUID())+" clearClaim="+table(s).builderClearClaim(worker.getUUID())
                    +" trace="+table(s).builderClaimDebug(worker.getUUID())).toList()))
                System.out.println("[DOME CREW] "+trace);
            try{
                context.takeScreenshot("dome-05-final-world");
                open(context);
                context.takeScreenshot("dome-06-final-planner");
                click(context,"DEBUG");
                context.takeScreenshot("dome-07-final-debug");
            }catch(Exception|AssertionError evidenceError){
                System.out.println("[DOME EVIDENCE ERROR] "+evidenceError);
                if(complete&&built==required)throw evidenceError;
            }
            require(complete&&built==required,"Dome stopped: "+stop+" physical="+built+"/"+required
                    +" complete="+complete+" problem="+finalSample.problem());
            System.out.println("[PLANNER DOME BUILD PASS] actual="+built+"/"+required+" crew=4 elapsedMs="
                    +((System.nanoTime()-began)/1_000_000));
            System.out.println("[LITEMATICA CLIENT PASS] original Dome imported and built");
            System.out.println("[PLANNER CLIENT PASS] rendered UI, mouse clicks, real network and physical build");
        }catch(Exception e){throw new RuntimeException("Original Dome client scenario failed",e);}
    }
    /** Full original HAND snapshot through normal client upload, followed by
     * real UI start at 20 TPS. Never truncate the job to its first layer:
     * doing so would remove the very planning overhead being measured. */
    private static void runHandStartup(ClientGameTestContext context){
        // Preserve the old valid-palette classification exactly.
        for(String encoded:List.of("minecraft:stone","minecraft:oak_slab[waterlogged=true]",
                "minecraft:oak_slab[type=top,waterlogged=true,foo=bar]",
                "minecraft:oak_slab[waterlogged=false]","minecraft:oak_slab[not_waterlogged=true]",
                "minecraft:oak_slab[waterlogged=trueish]","golems_plus:waterlog|minecraft:oak_slab[waterlogged=true]",
                "minecraft:brain_coral_fan[waterlogged=true]","minecraft:dead_brain_coral_fan[waterlogged=true]")){
            boolean expected=encoded.matches(".*(?:\\[|,)waterlogged=true(?:,|\\]).*");
            require(BuilderWaterPass.isWaterlogged(encoded)==expected,"Waterlogged classifier mismatch: "+encoded);
        }
        require(BuilderWaterPass.livingWetCoral("minecraft:brain_coral_fan[waterlogged=true]")
                &&!BuilderWaterPass.livingWetCoral("minecraft:dead_brain_coral_fan[waterlogged=true]")
                &&!BuilderWaterPass.livingWetCoral("golems_plus:waterlog|minecraft:brain_coral_fan[waterlogged=true]"),
                "Coral classification changed");
        final int floor=80;
        final BlockPos station=new BlockPos(0,floor,2),crate=new BlockPos(2,floor,1);
        final BlockPos anchor=new BlockPos(7,floor+65,87);
        var armed=new java.util.concurrent.atomic.AtomicBoolean(false);
        var clicked=new java.util.concurrent.atomic.AtomicLong(0);
        var accepted=new java.util.concurrent.atomic.AtomicLong(0);
        var first=new java.util.concurrent.atomic.AtomicLong(0);
        var firstPhysical=new java.util.concurrent.atomic.AtomicLong(0);
        var firstTick=new java.util.concurrent.atomic.AtomicLong(-1);
        var startTick=new java.util.concurrent.atomic.AtomicLong(-1);
        var placed=new java.util.concurrent.atomic.AtomicInteger(0);
        var result=new java.util.concurrent.atomic.AtomicReference<String>("");
        try(var game=context.worldBuilder().create()){
            var server=game.getServer();
            var path=java.nio.file.Path.of(System.getenv("HAND_SCHEMATIC"));
            var digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(java.nio.file.Files.readAllBytes(path)));
            require(digest.equals("97638393d33ae4ba8c80ed3b59d2f9be2eabc8e79050ec01ad65771cabb54487"),"HAND checksum mismatch");
            var original=LitematicFileReader.readSolids(path);
            require(original.blocks().size()==327441,"HAND occupied count mismatch");
            var cells=new ArrayList<LitematicFileReader.Block>();
            int basement=0,farmland=0;
            for(var b:original.blocks()){
                var at=anchor.offset(b.x(),b.y(),b.z());
                if(at.getY()<floor)basement++;
                if(at.getY()==floor&&BuilderFarmSoil.farmland(b))farmland++;
                cells.add(new LitematicFileReader.Block(at.getX(),at.getY(),at.getZ(),b.state()));
            }
            require(basement==70857&&farmland==5064,"Wrong HAND floor");
            // Independent audit only: no construction plan cache or worker assignments
            // created by the test before pressing Start.
            var floorCells=server.computeOnServer(s->{
                var out=new ArrayList<DomeCell>();
                var marked=BuilderHopperMarkers.replace(cells);
                for(var b:marked){
                    if(b.y()!=floor||BuilderVegetation.ignoreSchematicState(b.state()))continue;
                    var want=BuilderBlockResolver.expectedState(b.state(),BuildSite.Rotation.NONE,BuildSite.Mirror.NONE);
                    if(want!=null&&!BuilderPlacementState.optionalWaterFlow(want))
                        out.add(new DomeCell(new BlockPos(b.x(),b.y(),b.z()),want));
                }
                return List.copyOf(out);
            });
            require(floorCells.size()==10216,"HAND floor audit target count differs from endurance reference: "+floorCells.size());
            System.out.println("[HAND STARTUP FIXTURE] occupied="+cells.size()+" basement="+basement
                    +" floorY="+floor+" farmland="+farmland+" scoredFloor="+floorCells.size());
            byte[] data=BuilderPlacementSnapshot.encode("Original HAND",cells,List.of());
            require(data.length<=BuilderUploadNetworking.MAX_BYTES,"Full HAND upload too large");
            server.runCommand("gamemode creative @a");
            server.runCommand("tp @a 0.5 "+floor+" 0.5");
            server.runOnServer(s->{
                s.tickRateManager().setTickRate(20.0F);
                var level=s.overworld();
                for(int cx=-1;cx<=8;cx++)for(int cz=-1;cz<=9;cz++)level.getChunk(cx,cz);
            });
            server.runCommand("forceload add -16 -16 143 159");
            server.runCommand("fill -10 "+(floor-1)+" -10 130 "+(floor-1)+" 155 minecraft:stone");
            server.runCommand("fill -10 "+floor+" -10 130 "+floor+" 155 minecraft:air");
            server.runOnServer(s->{
                s.overworld().setBlock(station,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
                s.overworld().setBlock(crate,WorksiteContent.CREATIVE_CRATE.defaultBlockState(),3);
            });
            context.runOnClient(mc->mc.options.guiScale().set(2));
            context.getInput().resizeWindow(1600,1000);
            context.waitFor(mc->mc.level!=null&&mc.level.getBlockState(station).is(WorksiteContent.BUILDER_TABLE));
            Runnable openHand=()->{
                context.getInput().lookAt(station);
                context.waitTicks(3);
                context.getInput().pressMouse(1);
                context.waitForScreen(BuilderPlannerScreen.class);
                context.waitTicks(8);
            };
            openHand.run();
            long uploadStart=System.nanoTime();
            context.runOnClient(mc->{
                UUID token=UUID.randomUUID();
                int count=(data.length+BuilderUploadNetworking.PART_SIZE-1)/BuilderUploadNetworking.PART_SIZE;
                for(int i=0;i<count;i++){
                    int from=i*BuilderUploadNetworking.PART_SIZE;
                    ClientPlayNetworking.send(new BuilderUploadNetworking.Piece(station,token,i,count,data.length,
                            anchor,0,0,"Original HAND",true,java.util.Arrays.copyOfRange(data,from,
                            Math.min(data.length,from+BuilderUploadNetworking.PART_SIZE))));
                }
            });
            boolean imported=false;
            for(int i=0;i<180;i++){
                imported=server.computeOnServer(s->((WorkerStationBlockEntity)s.overworld().getBlockEntity(station)).builderJobs().size()==1);
                if(imported)break;
                context.waitTicks(20);
            }
            require(imported,"Full HAND upload not accepted");
            System.out.println("[HAND STARTUP IMPORT] elapsedMs="+((System.nanoTime()-uploadStart)/1_000_000)+" bytes="+data.length);
            context.waitTicks(20);
            click(context,"IGNORE CROPS/PLANTS: OFF");
            context.runOnClient(mc->{
                var field=mc.gui.screen().children().stream()
                        .filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast)
                        .min(java.util.Comparator.comparingInt(net.minecraft.client.gui.components.EditBox::getX)).orElseThrow();
                field.setValue(Integer.toString(floor));
            });
            click(context,"APPLY Y");
            click(context,"Y+ UP");
            require(server.computeOnServer(s->{
                var t=(WorkerStationBlockEntity)s.overworld().getBlockEntity(station);
                return t.builderStartY()==floor&&t.builderHeightMode()==BuilderMaterialRules.FROM_Y_UP&&t.builderIgnorePlants();
            }),"HAND UI height/crop scope not applied");
            for(int i=1;i<8;i++)click(context,"CREW +");
            click(context,"STORAGE");
            context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            context.waitForScreen(null);
            context.getInput().lookAt(crate);
            context.waitTicks(3);
            context.getInput().pressMouse(1);
            context.waitTicks(8);
            require(server.computeOnServer(s->crate.equals(((WorkerStationBlockEntity)s.overworld().getBlockEntity(station)).builderMaterialStorage())),"HAND crate link failed");
            openHand.run();
            server.runOnServer(s->{
                var level=s.overworld();
                var t=(WorkerStationBlockEntity)level.getBlockEntity(station);
                var owner=s.getPlayerList().getPlayers().getFirst();
                require(t.crewTarget()==8&&t.activeOrder()==null,"HAND crew/job state not ready");
                for(int i=0;i<8;i++){
                    var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
                    worker.assign(station,owner.getUUID());
                    worker.setPos(3.5+i%2,floor,3.5+i/2);
                    level.addFreshEntity(worker);
                    require(t.registerBuilderWorker(worker.getUUID()),"HAND worker registration failed");
                }
                require(floorCells.stream().allMatch(cell->level.getBlockState(cell.pos()).isAir()),"Floor was not empty at START");
                require(t.builderClearCursor()==0&&t.builderWorkDone()==0,"Job ledger was pre-completed");
            });
            context.waitTicks(8);
            // Observe the actual server, not the client rendering or delayed UI
            // acknowledgement. Until the first match, inspect each server tick.
            var sampleAt=new java.util.concurrent.atomic.AtomicLong(0);
            var sampleTick=new java.util.concurrent.atomic.AtomicLong(0);
            var lowSince=new java.util.concurrent.atomic.AtomicLong(0);
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s->{
                if(!armed.get())return;
                var level=s.overworld();
                if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity t))return;
                long now=System.nanoTime(),tick=level.getGameTime();
                if(accepted.get()==0&&t.activeOrder()!=null){
                    accepted.set(now);startTick.set(tick);sampleAt.set(now);sampleTick.set(tick);
                    System.out.println("[HAND STARTUP ACCEPTED] clickToAcceptedMs="+((now-clicked.get())/1_000_000)
                            +" tick="+tick+" ledger="+t.builderWorkDone()+" clearing="+t.builderClearCursor());
                }
                if(accepted.get()==0)return;
                if(first.get()==0){
                    for(var cell:floorCells){
                        var live=level.getBlockState(cell.pos());
                        if(live.isAir())continue;
                        if(firstPhysical.compareAndSet(0,System.nanoTime()))
                            System.out.println("[HAND STARTUP FIRST PHYSICAL] clickToFirstMs="+((firstPhysical.get()-clicked.get())/1_000_000)
                                    +" serverTicksAfterAcceptance="+(tick-startTick.get())+" pos="+cell.pos()+" state="+live);
                        if(!BuilderPlacementState.matches(live,cell.state()))continue;
                        first.set(System.nanoTime());firstTick.set(tick);
                        System.out.println("[HAND STARTUP FIRST BLOCK] clickToFirstMs="+((first.get()-clicked.get())/1_000_000)
                                +" acceptedToFirstMs="+((first.get()-accepted.get())/1_000_000)
                                +" serverTicksAfterAcceptance="+(tick-startTick.get())+" pos="+cell.pos()+" state="+live);
                        break;
                    }
                }
                if((tick-startTick.get())%100==0){
                    if(tick>sampleTick.get()){
                        double tps=(tick-sampleTick.get())*1_000_000_000.0/Math.max(1,now-sampleAt.get());
                        if(tps<15)lowSince.compareAndSet(0,sampleAt.get());else lowSince.set(0);
                        var runtime=Runtime.getRuntime();
                        System.out.println("[HAND STARTUP TPS] actual="+tps+" requested=20"
                                +" heapUsedMiB="+((runtime.totalMemory()-runtime.freeMemory())/1048576)
                                +" heapMaxMiB="+(runtime.maxMemory()/1048576));
                        sampleAt.set(now);sampleTick.set(tick);
                        if(lowSince.get()!=0&&now-lowSince.get()>=300_000_000_000L){
                            result.set("LOW_TPS");armed.set(false);
                        }
                    }
                    int count=physicalDomeCount(level,floorCells);
                    placed.set(count);
                    System.out.println("[HAND STARTUP PROGRESS] floor="+count+"/"+floorCells.size()
                            +" tick="+(tick-startTick.get())+" elapsedMs="+((now-clicked.get())/1_000_000)
                            +" clearing="+t.builderClearCursor()+" ledger="+t.builderWorkDone()+" problem="+t.problem());
                    if(count==floorCells.size()){
                        result.set("PASS");armed.set(false);
                        System.out.println("[HAND STARTUP FLOOR PASS] floor="+count+"/"+floorCells.size()
                                +" clickToFloorMs="+((System.nanoTime()-clicked.get())/1_000_000));
                    }
                }
            });
            context.takeScreenshot("hand-startup-before-start");
            click(context,"START",()->{
                clicked.set(System.nanoTime());armed.set(true);
                System.out.println("[HAND STARTUP CLICK] normal UI START; requestedTPS=20");
            });
            context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            context.waitForScreen(null);
            context.getInput().lookAt(new BlockPos(64,floor,64));
            // Keep 20 TPS for the entire floor. Wall-clock bound prevents a
            // slow integrated server from silently extending the test.
            long lastProgress=System.nanoTime();
            int best=0;
            while(result.get().isEmpty()&&System.nanoTime()-clicked.get()<1_500_000_000_000L){
                context.waitTicks(20);
                if(placed.get()>best){best=placed.get();lastProgress=System.nanoTime();}
                if(accepted.get()==0&&System.nanoTime()-clicked.get()>120_000_000_000L){result.set("START_NOT_ACCEPTED");break;}
                if(System.nanoTime()-lastProgress>300_000_000_000L){result.set("NO_FLOOR_PROGRESS");break;}
            }
            armed.set(false);
            String outcome=result.get().isEmpty()?"TIME_LIMIT":result.get();
            System.out.println("[HAND STARTUP RESULT] outcome="+outcome+" firstBlockMs="
                    +(first.get()==0?-1:(first.get()-clicked.get())/1_000_000)+" acceptedMs="
                    +(accepted.get()==0?-1:(accepted.get()-clicked.get())/1_000_000)
                    +" firstPhysicalMs="+(firstPhysical.get()==0?-1:(firstPhysical.get()-clicked.get())/1_000_000)
                    +" firstBlockTicksAfterAcceptance="+(first.get()==0?-1:firstTick.get()-startTick.get())
                    +" floor="+placed.get()+"/"+floorCells.size()+" elapsedMs="+((System.nanoTime()-clicked.get())/1_000_000));
            context.takeScreenshot("hand-startup-final");
            require(outcome.equals("PASS")&&first.get()!=0,"HAND startup "+outcome);
            System.out.println("[PLANNER HAND STARTUP PASS] actual UI START and physically complete first layer");
            System.out.println("[PLANNER CLIENT PASS] HAND startup");
        }catch(Exception e){throw new RuntimeException("HAND startup test failed",e);}
        finally{armed.set(false);}
    }
    @Override public void runTest(ClientGameTestContext context){
        // A real player normally continues using the client. The unattended
        // UI harness must not enter Minecraft's ten-minute 10 FPS AFK mode,
        // which also throttled this integrated server to 10 ticks/second.
        // Only this test client is changed; do not alter player preferences
        // or the real 20 TPS server target.
        context.runOnClient(mc->{
            var option=mc.options.inactivityFpsLimit();
            var minimized=Enum.valueOf(option.get().getDeclaringClass(),"MINIMIZED");
            option.set(minimized);
            require(option.get()==minimized,"Could not disable AFK FPS limit in test client");
            System.out.println("[PLANNER CLIENT CONFIG] inactivityFpsLimit="+option.get().name());
        });

        if("true".equals(System.getenv("GOLEMS_CLIENT_HAND_STARTUP"))){runHandStartup(context);return;}
        if(domeBuild()){runDome(context);return;}
        try(var game=context.worldBuilder().create()){
            var server=game.getServer();
            server.runCommand("gamemode creative @a");
            server.runCommand("fill -4 199 -12 24 199 24 minecraft:stone");
            server.runCommand("fill -4 200 -12 24 204 24 minecraft:air");
            server.runCommand("tp @a 0.5 200 0.5");
            server.runOnServer(s->{
                var level=s.overworld();
                level.setBlock(TABLE,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
                level.setBlock(CRATE,WorksiteContent.CREATIVE_CRATE.defaultBlockState(),3);
            });
            context.runOnClient(mc->mc.options.guiScale().set(2));
            context.getInput().resizeWindow(1600,1000);
            context.waitTicks(30);
            // Wait for the actual planner block to reach the client before
            // sending the world interaction. Avoid version-specific context helpers.
            context.waitFor(mc->mc.level!=null
                    &&mc.level.getBlockState(TABLE).is(WorksiteContent.BUILDER_TABLE));
            if(litematica()){
                server.runOnServer(s->{
                    var level=s.overworld();
                    for(int x=0;x<width();x++)for(int z=0;z<depth();z++){
                        level.setBlock(sourceOrigin().offset(x,-1,z),Blocks.AIR.defaultBlockState(),3);
                        for(int y=0;y<height();y++)
                            level.setBlock(sourceOrigin().offset(x,y,z),
                                    (included(x,y,z)?Blocks.SMOOTH_STONE:Blocks.AIR).defaultBlockState(),3);
                    }
                    level.setBlock(sourceOrigin().below(),Blocks.GOLD_BLOCK.defaultBlockState(),3);
                });
                context.waitFor(mc->mc.level.getBlockState(sourceOrigin().below()).is(Blocks.GOLD_BLOCK)
                        &&expectedBlocks().stream().allMatch(p->mc.level.getBlockState(
                                sourceOrigin().offset(p.getX()-ORIGIN.getX(),p.getY()-ORIGIN.getY(),p.getZ()-ORIGIN.getZ())).is(Blocks.SMOOTH_STONE)));
                prepareLitematica(context);
            }
            open(context);
            context.takeScreenshot("01-empty-planner");
            var blocks=new ArrayList<LitematicFileReader.Block>();
            blocks.add(new LitematicFileReader.Block(5,199,5,"minecraft:gold_block"));
            var expected=expectedBlocks();
            for(var p:expected)
                blocks.add(new LitematicFileReader.Block(p.getX(),p.getY(),p.getZ(),"minecraft:smooth_stone"));
            byte[] bytes=BuilderPlacementSnapshot.encode("Client planner fixture",blocks,List.of());
            importPlacement(context,bytes);
            require(server.computeOnServer(s->table(s).builderJobs().size()==1),"Import failed");
            click(context,"Y+ UP");
            require(server.computeOnServer(s->table(s).builderHeightMode()==1),"Y+ click did not change server state");
            click(context,"Y + 1");
            require(server.computeOnServer(s->table(s).builderStartY()==201),"Y increment not applied");
            click(context,"Y - 1");
            require(server.computeOnServer(s->table(s).builderStartY()==200),"Y decrement not applied");
            click(context,"Y- DOWN");
            require(server.computeOnServer(s->table(s).builderHeightMode()==2),"Y- click not applied");
            click(context,"ALL");
            require(server.computeOnServer(s->table(s).builderHeightMode()==0),"ALL click not applied");
            click(context,"Y+ UP");
            click(context,"IGNORE CROPS/PLANTS: OFF");
            require(server.computeOnServer(s->table(s).builderIgnorePlants()),"Crop checkbox not applied");
            importPlacement(context,bytes);
            require(server.computeOnServer(s->table(s).builderJobs().size()==1
                    &&table(s).builderHeightMode()==1),"Duplicate upload altered job or scope");
            click(context,"PREVIEW");
            context.takeScreenshot("02-configured-planner");
            click(context,"DEBUG");
            context.takeScreenshot("03-debug");
            click(context,"CHAT: OFF");
            click(context,"CHAT: ON");
            click(context,"REFRESH");
            click(context,"BACK");
            context.getInput().resizeWindow(1280,800);
            context.waitTicks(10);
            context.takeScreenshot("04-compact-planner");
            click(context,"STORAGE");
            context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            context.waitForScreen(null);
            context.getInput().lookAt(CRATE);
            context.waitTicks(3);
            context.getInput().pressMouse(1);
            context.waitTicks(8);
            require(server.computeOnServer(s->CRATE.equals(table(s).builderMaterialStorage())),"Actual storage click failed");
            open(context);
            int workers=largeBuild()?4:1;
            for(int i=1;i<workers;i++)click(context,"CREW +");
            require(server.computeOnServer(s->table(s).crewTarget()==workers),"Crew size UI did not apply");
            server.runOnServer(s->{
                var player=s.getPlayerList().getPlayers().getFirst();
                for(int i=0;i<workers;i++){
                    var mob=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,s.overworld());
                    mob.assign(TABLE,player.getUUID());
                    mob.setPos(3.5+i%2,200,3.5+i/2);
                    s.overworld().addFreshEntity(mob);
                    require(table(s).registerBuilderWorker(mob.getUUID()),"Fixture worker registration failed");
                }
            });
            context.waitTicks(8);
            click(context,"START");
            long began=System.nanoTime();
            System.out.println("[PLANNER BUILD START] expected="+expected.size()+" crew="+workers);
            require(server.computeOnServer(s->table(s).activeOrder()!=null
                    ||table(s).phase()==com.caszgamermd.golemsplus.worker.WorkerPhase.COMPLETE),
                    "Start click did not start a real job");
            context.takeScreenshot("05-started");
            context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            context.waitForScreen(null);
            boolean complete=false,midway=false;
            int built=0;
            for(int i=0;i<(largeBuild()?300:60);i++){
                context.waitTicks(20);
                built=server.computeOnServer(s->(int)expected.stream()
                        .filter(p->s.overworld().getBlockState(p).is(Blocks.SMOOTH_STONE)).count());
                if(i%10==0)System.out.println("[PLANNER BUILD PROGRESS] "+built+"/"+expected.size()
                        +" tick="+((i+1)*20)+" problem="+server.computeOnServer(s->table(s).problem()));
                if(largeBuild()&&!midway&&built>=expected.size()/2&&built<expected.size()){
                    context.getInput().lookAt(ORIGIN.offset(4,1,4));
                    context.takeScreenshot("05b-halfway-world");
                    midway=true;
                }
                if(server.computeOnServer(s->table(s).phase()==com.caszgamermd.golemsplus.worker.WorkerPhase.COMPLETE)){
                    complete=true;break;
                }
            }
            require(complete,"Real construction failed to finish: "+built+"/"+expected.size()
                    +" problem="+server.computeOnServer(s->table(s).problem()));
            require(server.computeOnServer(s->{
                var level=s.overworld();
                if(!level.getBlockState(new BlockPos(5,199,5)).is(Blocks.STONE))return false;
                for(int x=0;x<width();x++)for(int z=0;z<depth();z++){
                    if(!level.getBlockState(ORIGIN.offset(x,-1,z)).is(Blocks.STONE))return false;
                    for(int y=0;y<height();y++)
                        if(!level.getBlockState(ORIGIN.offset(x,y,z)).is(included(x,y,z)?Blocks.SMOOTH_STONE:Blocks.AIR))return false;
                }
                return true;
            }),"Physical build incorrect or excluded basement altered");
            if(largeBuild()){
                context.getInput().lookAt(ORIGIN.offset(4,1,4));
                context.takeScreenshot("06a-finished-world");
                System.out.println("[PLANNER MULTILAYER BUILD PASS] actual="+expected.size()+"/"+expected.size()
                        +" crew="+workers+" elapsedMs="+((System.nanoTime()-began)/1_000_000));
            }
            open(context);
            context.takeScreenshot("06-complete");
            if(litematica())System.out.println("[LITEMATICA CLIENT PASS] actual file, placement picker, capture, deduplication and scoped physical build");
            System.out.println("[PLANNER CLIENT PASS] rendered UI, mouse clicks, real network and physical build");
        }catch(Exception e){throw new RuntimeException("Planner client scenario failed",e);}
    }
}
