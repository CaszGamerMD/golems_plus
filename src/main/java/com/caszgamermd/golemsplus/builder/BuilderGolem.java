package com.caszgamermd.golemsplus.builder;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import com.caszgamermd.golemsplus.worker.ProfessionGolemNames;
import com.caszgamermd.golemsplus.worker.ProfessionGolemNamePool;
import net.minecraft.core.NonNullList;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.core.Direction;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Physical construction courier. Every placement is checked server-side. */
public final class BuilderGolem extends PathfinderMob implements WorldlyContainer {
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> COURIER=
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    BuilderGolem.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    public static final net.minecraft.network.syncher.EntityDataAccessor<Integer> BREAK_ROOM_STATE=
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    BuilderGolem.class,net.minecraft.network.syncher.EntityDataSerializers.INT);
    @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){
        super.defineSynchedData(builder);
        builder.define(COURIER,false);
        builder.define(PROPELLER,false);
        builder.define(BREAK_ROOM_STATE,0);
    }
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> PROPELLER=
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    BuilderGolem.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private boolean propellerEnabled=true;
    private boolean creativeFlightEnabled=true;
    private boolean breakRoomWalking;
    public boolean breakRoomWalking(){return breakRoomWalking;}
    public void endBreakRoomWalking(){breakRoomWalking=false;}
    public boolean prepareBreakRoomWalking(ServerLevel level){
        if(!creativeFlightEnabled||!propellerEnabled||breakRoomWalking)return true;
        if(!isEmpty()||hasSupplyBox()||BuilderEmergencyEscape.active(this)
                ||BuilderGrappleAccess.active(this)||BuilderScaffolding.isControllingMovement(this))return false;
        if(BuilderFlight.moving(this))return false;
        BlockPos at=blockPosition();
        var nav=com.caszgamermd.golemsplus.worker.WorkerNavigation.surveyFloorHeight(level,at);
        if(!Double.isFinite(nav)||Math.abs(getY()-nav)>.08
                ||!com.caszgamermd.golemsplus.worker.WorkerNavigation.canStandOn(level,this,at)){
            BuilderFlight.land(level,this,false);return false;
        }
        BuilderFlight.stop(this);breakRoomWalking=true;setNoGravity(false);return true;
    }
    public boolean creativeFlightEnabled(){return creativeFlightEnabled;}
    /** Explicit compatibility mode for old propeller physics tests. */
    public void setCreativeFlightEnabled(boolean enabled){creativeFlightEnabled=enabled;}
    public boolean propellerEnabled(){return propellerEnabled;}
    public void setPropellerEnabled(boolean enabled){propellerEnabled=enabled;}
    public boolean propellerSpinning(){return entityData.get(PROPELLER);}
    public void setPropellerSpinning(boolean spinning){entityData.set(PROPELLER,spinning);}
    public boolean enderRole(){return getType()==com.caszgamermd.golemsplus.world.WorksiteContent.ENDER_GOLEM;}
    public boolean deliveryRole(){return entityData.get(COURIER);}
    public void setDeliveryRole(boolean active){
        if(deliveryRole()!=active)entityData.set(COURIER,active);
    }

    private BlockPos home=BlockPos.ZERO;
    private UUID owner;
    private ItemStack carriedSupplyBox=ItemStack.EMPTY;
    // One real picked-up drop stack, held separately so construction
    // materials and protected tools cannot accidentally consume it.
    private ItemStack recoveredDrops=ItemStack.EMPTY;
    // Nine construction-material stacks and three RESERVED persistent tool
    // belt slots. Materials cannot take the tool slots, so a full build
    // order cannot displace the scaffold, reusable hook or future bucket.
    // Retain the saved slot index for older worlds; no new temporary
    // scaffold tools are issued by default. Legacy stacks are returned
    // physically at OnSite, not deleted during save migration.
    public static boolean temporaryScaffoldingEnabled(){
        return Boolean.parseBoolean(System.getProperty("golems.builder.scaffolding",
                System.getenv().getOrDefault("GOLEMS_BUILDER_SCAFFOLDING","false")));
    }
    public static final int SCAFFOLD_BELT_SLOT=9;
    public static final int GRAPPLE_BELT_SLOT=10;
    public static final int BUCKET_BELT_SLOT=11;
    private final NonNullList<ItemStack> materials=
            NonNullList.withSize(9,ItemStack.EMPTY);
    private final NonNullList<ItemStack> toolBelt=
            NonNullList.withSize(3,ItemStack.EMPTY);
    public BuilderGolem(EntityType<? extends PathfinderMob> type,Level world){
        super(type,world);
        // Track entered from ordinary ground is classified as UNPASSABLE_RAIL
        // by vanilla, although the rail has no solid collision. The shared
        // terrain planner still verifies real footing, body clearance and fluids.
        setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.RAIL,0.0F);
        setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.UNPASSABLE_RAIL,0.0F);
        setPersistenceRequired();
        setInvulnerable(true);
        // A personal name is picked on the logical server when assigned.
    }
    public static AttributeSupplier.Builder attributes(){
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH,20)
                .add(Attributes.MOVEMENT_SPEED,.40)
                .add(Attributes.FOLLOW_RANGE,128);
    }
    @Override protected void registerGoals(){}
    /** Creative hats share a collision-free flight corridor and depot pose.
     * Do not let vanilla entity pushing disturb their stationary hover.
     * Legacy ground/propeller walkers retain ordinary entity collision. */
    @Override public boolean isPushable(){
        return !BuilderFlight.creative(this)&&super.isPushable();
    }
    /** Powered hats hold a precise hover in water instead of drifting in
     * currents. Ordinary ground workers retain vanilla fluid pushing. */
    @Override public boolean isPushedByFluid(){
        return !BuilderFlight.creative(this)&&super.isPushedByFluid();
    }
    /** Inspect a stationary Builder without commands or debug logging.
     * This intentionally does not change its current path or assignment.
     */
    @Override protected InteractionResult mobInteract(Player player,
            InteractionHand hand){
        if(enderRole()){
            if(player instanceof net.minecraft.server.level.ServerPlayer recipient)
                recipient.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Ender Golem: linked Planner "+home().toShortString()));
            return InteractionResult.SUCCESS;
        }
        if(player.isShiftKeyDown()){
            if(player instanceof net.minecraft.server.level.ServerPlayer recipient
                    &&level() instanceof ServerLevel world){
                String status=BuilderBuildService.debugStatus(world,this);
                BuilderDiagnostics.send(recipient,home(),
                        "Builder "+getName().getString()+": "+status);
            }
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player,hand);
    }
    public void assign(BlockPos table,UUID player){
        home=table.immutable();owner=player;
        ProfessionGolemNames.ensureNamed(this,ProfessionGolemNamePool.Profession.BUILDER);
    }
    public BlockPos home(){return home;}
    public UUID owner(){return owner;}
    public boolean hasSupplyBox(){return !carriedSupplyBox.isEmpty();}
    public ItemStack supplyBox(){return carriedSupplyBox.copy();}
    public void holdSupplyBox(ItemStack box){
        if(hasSupplyBox()||box.isEmpty())
            throw new IllegalStateException("Builder already carrying supplies");
        carriedSupplyBox=box.copyWithCount(1);
    }
    public void clearSupplyBox(){carriedSupplyBox=ItemStack.EMPTY;}
    public boolean hasRecoveredDrops(){return !recoveredDrops.isEmpty();}
    public ItemStack recoveredDrops(){return recoveredDrops.copy();}
    public void holdRecoveredDrops(ItemStack stack){
        if(hasRecoveredDrops()||stack.isEmpty())
            throw new IllegalStateException("Builder drop cargo occupied");
        recoveredDrops=stack.copy();
    }
    public void clearRecoveredDrops(){recoveredDrops=ItemStack.EMPTY;}
    /** On loss of the job block, drop exact held items instead of
     * discarding inventory-bearing workers and deleting their cargo.
     */
    public void dropCargo(ServerLevel world){
        for(int i=0;i<getContainerSize();i++){
            ItemStack stack=getItem(i);
            if(!stack.isEmpty()){
                net.minecraft.world.Containers.dropItemStack(world,
                        getX(),getY(),getZ(),stack.copy());
                setItem(i,ItemStack.EMPTY);
            }
        }
        if(!carriedSupplyBox.isEmpty()){
            net.minecraft.world.Containers.dropItemStack(world,
                    getX(),getY(),getZ(),carriedSupplyBox.copy());
            carriedSupplyBox=ItemStack.EMPTY;
        }
        if(!recoveredDrops.isEmpty()){
            net.minecraft.world.Containers.dropItemStack(world,
                    getX(),getY(),getZ(),recoveredDrops.copy());
            recoveredDrops=ItemStack.EMPTY;
        }
    }
    @Override public int getContainerSize(){return materials.size()+toolBelt.size();}
    @Override public boolean isEmpty(){
        return materials.stream().allMatch(ItemStack::isEmpty)
                &&toolBelt.stream().allMatch(ItemStack::isEmpty)
                &&recoveredDrops.isEmpty();
    }
    @Override public ItemStack getItem(int i){
        return i>=0&&i<materials.size()?materials.get(i)
                :i>=materials.size()&&i<getContainerSize()
                    ?toolBelt.get(i-materials.size()):ItemStack.EMPTY;
    }
    @Override public ItemStack removeItem(int i,int qty){
        if(i<0||i>=getContainerSize())return ItemStack.EMPTY;
        return i<materials.size()?ContainerHelper.removeItem(materials,i,qty)
                :ContainerHelper.removeItem(toolBelt,i-materials.size(),qty);
    }
    @Override public ItemStack removeItemNoUpdate(int i){
        if(i<0||i>=getContainerSize())return ItemStack.EMPTY;
        return i<materials.size()?ContainerHelper.takeItem(materials,i)
                :ContainerHelper.takeItem(toolBelt,i-materials.size());
    }
    // A flying construction hat is an entity inventory, not a hopper
    // input/output container. Vanilla automation must never siphon the
    // paid materials (or tools) while a worker flies over a machine.
    // Explicit Builder logistics still use the ordinary Container API.
    private static final int[] NO_AUTOMATION_SLOTS=new int[0];
    @Override public int[] getSlotsForFace(Direction direction){return NO_AUTOMATION_SLOTS;}
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction direction){return false;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction direction){return false;}
    @Override public boolean canPlaceItem(int i,ItemStack item){
        if(i<0||i>=getContainerSize())return false;
        if(i<materials.size()||item.isEmpty())return true;
        return switch(i){
            case SCAFFOLD_BELT_SLOT -> item.is(net.minecraft.world.item.Items.SCAFFOLDING);
            case GRAPPLE_BELT_SLOT -> item.is(
                    com.caszgamermd.golemsplus.world.WorksiteContent.GRAPPLE_HOOK);
            case BUCKET_BELT_SLOT -> item.is(net.minecraft.world.item.Items.BUCKET);
            default -> false;
        };
    }
    public int slotCapacity(int i,ItemStack item){
        if(!canPlaceItem(i,item))return 0;
        return i==GRAPPLE_BELT_SLOT||i==BUCKET_BELT_SLOT?1:
                item.getMaxStackSize();
    }
    @Override public void setItem(int i,ItemStack item){
        if(i<0||i>=getContainerSize())return;
        if(!canPlaceItem(i,item)||item.getCount()>slotCapacity(i,item))
            throw new IllegalArgumentException("Item cannot occupy Builder tool belt slot "+i);
        if(i<materials.size())materials.set(i,item.copy());
        else toolBelt.set(i-materials.size(),item.copy());
    }
    @Override public void setChanged(){}
    @Override public boolean stillValid(Player player){
        return isAlive()&&distanceToSqr(player)<64;
    }
    @Override public void clearContent(){
        materials.replaceAll(item->ItemStack.EMPTY);
        toolBelt.replaceAll(item->ItemStack.EMPTY);
    }
    public int carriedCount(net.minecraft.world.item.Item item){
        int n=0;
        for(ItemStack stack:materials)if(stack.is(item))n+=stack.getCount();
        for(ItemStack stack:toolBelt)if(stack.is(item))n+=stack.getCount();
        return n;
    }
    /** Move legacy pouch tools into their protected slots without creating
     * any item. Repeated calls are safe; partially filled scaffold stacks
     * may be topped up on the next actual depot visit. */
    public void organizeToolBelt(){
        for(int slot=temporaryScaffoldingEnabled()?SCAFFOLD_BELT_SLOT:GRAPPLE_BELT_SLOT;
                slot<=BUCKET_BELT_SLOT;slot++){
            ItemStack belt=getItem(slot);
            for(int i=0;i<materials.size();i++){
                ItemStack have=materials.get(i);
                if(have.isEmpty()||!canPlaceItem(slot,have)
                        ||!belt.isEmpty()&&!ItemStack.isSameItemSameComponents(
                                belt,have))continue;
                int room=slotCapacity(slot,have)-belt.getCount();
                int moved=Math.min(room,have.getCount());
                if(moved<=0)continue;
                setItem(slot,have.copyWithCount(
                        moved+(belt.isEmpty()?0:belt.getCount())));
                materials.set(i,have.copyWithCount(have.getCount()-moved));
                belt=getItem(slot);
            }
        }
    }
    @Override public void tick(){
        if(breakRoomWalking&&level() instanceof ServerLevel server
                &&(!isEmpty()||hasSupplyBox()||!server.hasChunkAt(home)
                    ||!(server.getBlockEntity(home) instanceof com.caszgamermd.golemsplus.world.WorkerStationBlockEntity table)
                    ||table.activeOrder()!=null))endBreakRoomWalking();
        // Active attached ropes own physical motion until their safe
        // landing or recovery, EVEN if an old scaffold work plan still
        // exists. Previously Plan A WALK_FIRST could preempt a grapple
        // in RETURN_TO_TOP forever, trapping the Builder on the dome.
        // Rope attachment walking still permits ordinary A* to run.
        boolean flying=level() instanceof ServerLevel flightWorld
                &&!BuilderGrappleAccess.active(this)&&BuilderFlight.tick(flightWorld,this);
        boolean ropeActive=BuilderGrappleAccess.active(this);
        boolean grappling=level() instanceof ServerLevel grappleWorld
                &&BuilderGrappleAccess.tickMotion(grappleWorld,this);
        boolean scaffolding=!flying&&!ropeActive
                &&level() instanceof ServerLevel scaffoldWorld
                &&(BuilderScaffolding.tickMotion(scaffoldWorld,this)
                    ||BuilderScaffoldPlanA.tickMotion(scaffoldWorld,this));
        boolean precisionYield=!flying&&!ropeActive&&!scaffolding
                &&level() instanceof ServerLevel precisionWorld
                &&BuilderPlacementSpace.tickPrecisionYield(precisionWorld,this);
        boolean centering=!flying&&!ropeActive&&!scaffolding&&!precisionYield
                &&level() instanceof ServerLevel centerWorld
                &&com.caszgamermd.golemsplus.worker.WorkerNavigation
                    .tickExactCenter(centerWorld,this);
        // Never retain the old no-gravity state after switching jobs,
        // unloading, leaving a tower, or reloading an entity from disk.
        if(level() instanceof ServerLevel server
                &&!BuilderFlight.creative(this)&&!flying&&!BuilderFlight.active(this)
                &&(isNoGravity()||isShiftKeyDown())
                &&!BuilderGrappleAccess.active(this)
                &&!BuilderScaffolding.isControllingMovement(this)){
            setNoGravity(false);
            setShiftKeyDown(false);
            var velocity=getDeltaMovement();
            setDeltaMovement(velocity.x,Math.min(velocity.y,0),velocity.z);
        }
        if(BuilderFlight.creative(this))setNoGravity(true);
        super.tick();
        // The Ender relay is not a construction worker, courier, or idle crew member.
        if(enderRole()){
            if(level() instanceof ServerLevel server)EnderSupplyRelay.tick(server,this);
            return;
        }
        // Also covers Golems created with a spawn egg, command or an older save.
        if(tickCount==1){
            ProfessionGolemNames.ensureNamed(this,ProfessionGolemNamePool.Profession.BUILDER);
            // Upgrade old saved workers to the new nominal 4 m/s
            // ground-navigation movement attribute.
            var movement=getAttribute(Attributes.MOVEMENT_SPEED);
            if(movement!=null)movement.setBaseValue(.40);
        }
        if(level() instanceof ServerLevel server){
            BuilderChunkTickets.track(server,this);
            // Scaffold/rope physics owns vertical travel; A* owns walking.
            if(!flying&&!scaffolding&&!grappling&&!precisionYield&&!centering)
                com.caszgamermd.golemsplus.worker.WorkerNavigation.tick(server,this);
        }
        // Each Builder evaluates its own long-lived task state four times
        // per second. Offset different entities across server ticks: a
        // large crew must not all scan inventories/pathfind/serialize the
        // Planner on the SAME tick (the original synchronized sputter).
        // Heavy frontier selection still runs on the staggered cadence.
        // A prevalidated, already-claimed follow-up placement is cheap:
        // resume that same Builder on the very next physical tick instead
        // of leaving an artificial 1-4-tick idle gap after each block.
        boolean followup=BuilderBuildService.takeFastFollowup(this);
        boolean emergency=level() instanceof ServerLevel emergencyWorld
                &&BuilderEmergencyEscape.tick(emergencyWorld,this);
        boolean pistonEscape=!emergency&&level() instanceof ServerLevel pistonWorld
                &&BuilderPistonEscape.tick(pistonWorld,this);
        if(!emergency&&!pistonEscape&&((tickCount+getId())%5==0||followup)
                &&level() instanceof ServerLevel server)
            BuilderBuildService.tick(server,this);
        if(BuilderTrace.enabled()&&level() instanceof ServerLevel server)
            BuilderTrace.sample(server,this,flying?"FLIGHT":ropeActive?"GRAPPLE":
                    scaffolding?"SCAFFOLD":precisionYield?"YIELD":centering?"CENTER":
                    getNavigation().isDone()?"IDLE":"WALK");
    }
    @Override protected void addAdditionalSaveData(ValueOutput out){
        super.addAdditionalSaveData(out);
        BuilderEmergencyEscape.save(this,out);
        com.caszgamermd.golemsplus.breakroom.GolemBreakService.saveRest(this,out);
        out.putBoolean("builder_propeller",propellerEnabled);
        out.store("builder_home",BlockPos.CODEC,home);
        if(owner!=null)out.putString("builder_owner",owner.toString());
        if(!carriedSupplyBox.isEmpty())
            out.store("builder_carried_shulker",ItemStack.CODEC,carriedSupplyBox);
        if(!recoveredDrops.isEmpty())
            out.store("builder_recovered_drops",ItemStack.CODEC,recoveredDrops);
        for(int i=0;i<materials.size();i++)
            if(!materials.get(i).isEmpty())
                out.store("builder_material_"+i,ItemStack.CODEC,materials.get(i));
        for(int i=0;i<toolBelt.size();i++)
            if(!toolBelt.get(i).isEmpty())
                out.store("builder_tool_"+i,ItemStack.CODEC,toolBelt.get(i));
    }
    @Override protected void readAdditionalSaveData(ValueInput in){
        super.readAdditionalSaveData(in);
        BuilderEmergencyEscape.load(this,in);
        com.caszgamermd.golemsplus.breakroom.GolemBreakService.loadRest(this,in);
        // Vanilla persists custom names; migrate old generic names, but keep
        // names given by players with a name tag unchanged.
        ProfessionGolemNames.ensureNamed(this,ProfessionGolemNamePool.Profession.BUILDER);
        propellerEnabled=in.getBooleanOr("builder_propeller",true);
        home=in.read("builder_home",BlockPos.CODEC).orElse(BlockPos.ZERO);
        try{owner=UUID.fromString(in.getStringOr("builder_owner",""));}
        catch(IllegalArgumentException ex){owner=null;}
        carriedSupplyBox=in.read("builder_carried_shulker",ItemStack.CODEC)
                .orElse(ItemStack.EMPTY);
        recoveredDrops=in.read("builder_recovered_drops",ItemStack.CODEC)
                .orElse(ItemStack.EMPTY);
        for(int i=0;i<materials.size();i++)
            materials.set(i,in.read("builder_material_"+i,ItemStack.CODEC)
                    .orElse(ItemStack.EMPTY));
        for(int i=0;i<toolBelt.size();i++)
            toolBelt.set(i,in.read("builder_tool_"+i,ItemStack.CODEC)
                    .orElse(ItemStack.EMPTY));
        organizeToolBelt();
    }
}
