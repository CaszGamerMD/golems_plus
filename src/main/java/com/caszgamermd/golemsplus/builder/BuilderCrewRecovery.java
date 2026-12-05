package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.worker.WorkerNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Physical retreat barrier: no completed cells, cargo or workers are lost. */
final class BuilderCrewRecovery {
    private static final int STALL=240, RETURN_BUDGET=1800, RESUME_GRACE=400;
    // Bounded allowance since NEW completed work, never reset by route churn.
    // 2400 ticks permits over 1300 blocks of nominal creative-hat flight.
    static final int FLIGHT_GRACE_TICKS=2400;
    /** Permit one bounded approach from the claim's original distance.
     * A vertical depot trip can exceed 160 ticks even at full flight speed.
     * Neither subsequent motion nor repeated recovery polls renew this budget. */
    static int stockedApproachBudget(double distance){
        return Math.max(160,Math.min(1200,160+(int)Math.ceil(Math.max(0,distance-5)*4)));
    }
    static boolean hasProductiveFlight(ServerLevel level,WorkerStationBlockEntity table){
        long now=level.getGameTime();
        for(UUID id:table.builderWorkerIds()){
            if(!(level.getEntity(id) instanceof BuilderGolem hat)||!BuilderFlight.creative(hat))continue;
            if((table.claimedStep(id)>=0||table.builderClearClaim(id)>=0||hat.hasSupplyBox()
                    ||id.equals(table.supplyRunner()))&&BuilderFlight.makingProgress(hat,now)
                    &&(!BuilderBuildService.stagingFlyingWorker(hat)
                        ||BuilderFlight.depotBound(hat,table.builderUnloadingStorage())))return true;
        }
        return false;
    }
    private static final class State {
        UUID job;
        int layer=Integer.MIN_VALUE,best=-1,attempts,epochWork=-1,hatPeakWork=-1;
        long lastNewHatWork;
        long finishingAuditGraceUntil;
        final Set<UUID> tried=new HashSet<>();
        long lastProgress,started,graceUntil;
        boolean recalling;
        List<UUID> reduced=List.of();
        final Set<UUID> unloaded=new HashSet<>();
        final Set<UUID> recovering=new HashSet<>();
        final Map<UUID,Long> retry=new HashMap<>(), lastReturnProgress=new HashMap<>();
        final Map<UUID,Double> bestReturnDistance=new HashMap<>();
        final Map<UUID,BlockPos> parking=new HashMap<>();
        final Map<UUID,Integer> hatClaim=new HashMap<>();
        final Map<UUID,Long> hatClaimSince=new HashMap<>();
        final Map<UUID,Integer> hatClaimBudget=new HashMap<>();
        final Map<Integer,Set<UUID>> hatTried=new HashMap<>();
        final Map<Integer,Long> hatRetry=new HashMap<>();
        final Map<Integer,UUID> railRetained=new HashMap<>();
        final Map<Integer,Set<UUID>> slabRetained=new HashMap<>();
        long lastLeafCheck=Long.MIN_VALUE;
        long lastAudit=Long.MIN_VALUE;
        long lastPhysics=Long.MIN_VALUE;
        int physicsOffset;
        long lastBubbleScan=Long.MIN_VALUE;
        int bubbleOffset;
    }
    private static final Map<WorkerStationBlockEntity,State> states=new WeakHashMap<>();
    private static State state(WorkerStationBlockEntity table){
        State s=states.computeIfAbsent(table,k->new State());
        if(!Objects.equals(s.job,table.activeOrder())){
            s=new State();s.job=table.activeOrder();states.put(table,s);
        }
        return s;
    }
    static String traceStatus(WorkerStationBlockEntity table,BuilderGolem worker){
        State s=states.get(table);
        if(s==null)return "none";
        return "recall="+s.recalling+" attempt="+s.attempts+" layer="+s.layer
                +" unloaded="+s.unloaded.contains(worker.getUUID())
                +" barrier="+s.unloaded.size()+"/"+table.builderWorkerIds().size()
                +" reduced="+s.reduced.contains(worker.getUUID())
                +" independentRecovery="+s.recovering.contains(worker.getUUID());
    }
    static void clear(WorkerStationBlockEntity table){states.remove(table);}
    static boolean recalling(WorkerStationBlockEntity table){return state(table).recalling;}
    static boolean assessmentGrace(ServerLevel level,WorkerStationBlockEntity table){
        State s=state(table);long now=level.getGameTime();
        return s.recalling&&now-s.started<RETURN_BUDGET||now<s.graceUntil
                ||now<s.finishingAuditGraceUntil;
    }
    static List<UUID> staff(WorkerStationBlockEntity table,int layer,List<UUID> normal){
        State s=state(table);
        List<UUID> eligible=s.layer==layer&&!s.reduced.isEmpty()?s.reduced:normal;
        if(s.recovering.isEmpty())return eligible;
        var ready=new ArrayList<UUID>();
        for(UUID id:eligible)if(!s.recovering.contains(id))ready.add(id);
        // Normal small-layer staffing may name only the stranded worker.
        // Fill that slot from the returned roster, never from recovery.
        for(UUID id:table.builderWorkerIds()){
            if(ready.size()>=eligible.size())break;
            if(!s.recovering.contains(id)&&!ready.contains(id))ready.add(id);
        }
        return List.copyOf(ready);
    }
    static boolean sidelined(WorkerStationBlockEntity table,UUID worker){
        State s=state(table);
        return !s.recalling&&(s.recovering.contains(worker)
                ||!s.reduced.isEmpty()&&!s.reduced.contains(worker));
    }
    static int remaining(WorkerStationBlockEntity table,List<BuilderConstructionPlan.Step> steps,int layer){
        int count=0;
        for(int i:table.builderLayerIndices(steps,layer)){
            var step=steps.get(i);
            if(table.builderSchedulingLayer(steps,i)==layer&&!step.ignorePlant()
                    &&!BuilderDeferredState.verification(step.encodedState())
                    &&!table.builderStepCompletedForMaterials(i))count++;
        }
        return count;
    }
    // A bounded recovery epoch tries distinct workers, not the same
    // single worker forever. Real construction progress renews the budget.
    static List<UUID> chooseRecoveryStaff(List<UUID> ready,Set<UUID> tried,int cap){
        var chosen=new ArrayList<UUID>();
        for(UUID id:ready)if(!tried.contains(id)&&chosen.size()<cap)chosen.add(id);
        if(chosen.isEmpty()&&tried.isEmpty())
            for(UUID id:ready)if(chosen.size()<cap)chosen.add(id);
        return List.copyOf(chosen);
    }
    static boolean recoveryBudgetAvailable(int attempts,int crewSize,boolean alternative){
        return attempts<Math.max(2,crewSize+1)&&(attempts<2||alternative);
    }
    static void begin(ServerLevel level,WorkerStationBlockEntity table,List<BuilderConstructionPlan.Step> steps){
        State s=state(table);if(s.recalling)return;
        s.layer=table.builderActiveLayer(steps);s.best=table.builderWorkDone();
        s.lastProgress=level.getGameTime();s.started=s.lastProgress;
        if(s.epochWork<0)s.epochWork=s.best;
        s.attempts++;s.recalling=true;s.graceUntil=0;
        s.unloaded.clear();s.retry.clear();s.parking.clear();
        s.lastReturnProgress.clear();s.bestReturnDistance.clear();
        BuilderTrace.dump(level,table,"before crew retreat");
        table.beginBuilderZonePlan();
        BuilderMaterialNetwork.resetForCrew(table);
        BuilderBuildService.resetCrewActions(level,table);
        table.setProblem("Crew recovery: all Builders return to OnSite and unload");
        System.out.println("[CREW RETREAT START] layer="+s.layer+" attempt="+s.attempts
                +" remaining="+remaining(table,steps,s.layer)+" crew="+table.builderWorkerIds().size());
    }
    static boolean tick(ServerLevel level,BuilderGolem worker,WorkerStationBlockEntity table,
            List<BuilderConstructionPlan.Step> steps){
        State s=state(table);long now=level.getGameTime();
        int layer=table.builderActiveLayer(steps),work=table.builderWorkDone();
        if(BuilderFlight.creative(worker)){
            // Reset a single stalled hat, not the entire crew or material network.
            // Normal pause/return and material accounting remain unchanged.
            if(work>s.hatPeakWork){s.hatPeakWork=work;s.lastNewHatWork=now;}
            if(s.layer!=layer||work!=s.best){
                s.layer=layer;s.best=work;s.lastProgress=now;
                s.hatTried.clear();s.hatRetry.clear();s.railRetained.clear();s.slabRetained.clear();
            }
            boolean travelGrace=now-s.lastNewHatWork<FLIGHT_GRACE_TICKS
                    &&hasProductiveFlight(level,table);
            int commissioning=table.builderActiveStepIndex(steps);
            // Vanilla may fill a column after a hat has released its claim.
            // Observe only actual matching states; never demand a flight
            // pose or a second bucket for a cell that is already correct.
            if(commissioning>=0&&(BuilderWaterPass.isWaterStep(steps.get(commissioning).encodedState())
                    ||table.builderCommissioning())
                    &&now-s.lastProgress>=80
                    &&(s.lastBubbleScan==Long.MIN_VALUE||now-s.lastBubbleScan>=20)
                    &&table.claimedStep(worker.getUUID())<0&&!BuilderFlight.moving(worker)
                    &&!worker.hasSupplyBox()&&!BuilderDroppedBlockRecovery.busy(worker)){
                s.lastBubbleScan=now;
                if(observeBubbleFrontier(level,worker,table,steps,s))return true;
            }
            if(commissioning>=0&&table.builderInFinishingPass(steps)
                    &&(BuilderDeferredState.verification(steps.get(commissioning).encodedState())||now-s.lastProgress>=160)
                    &&table.beginBuilderControlCommissioning(steps)){
                s.lastProgress=now;return true;
            }
            if(commissioning>=0&&BuilderDeferredState.verification(steps.get(commissioning).encodedState())
                    &&!BuilderFlight.moving(worker)&&!worker.hasSupplyBox()
                    &&!BuilderDroppedBlockRecovery.busy(worker)){
                // Verification is read-only: no travel, materials or
                // standing pose is needed to observe an actual world result.
                var owner=level.getServer().getPlayerList().getPlayer(worker.owner());
                if(owner!=null&&owner.level()==level){
                    var rotation=BuildSite.Rotation.values()[table.builderRotation()/90];
                    var mirror=BuildSite.Mirror.values()[table.builderMirror()];
                    var unresolved=new ArrayList<Integer>();
                    for(int i:table.builderLayerIndices(steps,layer)){
                        var step=steps.get(i);
                        if(!BuilderDeferredState.verification(step.encodedState())
                                ||!table.builderStepReadyForClaim(i)||table.builderStepClaimedByOther(worker.getUUID(),i))continue;
                        BlockPos at=new BlockPos(step.x(),step.y(),step.z());
                        if(!level.hasChunkAt(at)||!level.mayInteract(owner,at))continue;
                        if(BuilderDeferredState.matches(level,at,step.encodedState(),rotation,mirror)){
                            if(table.claimPreferredBuilderZoneStep(worker.getUUID(),List.of(i),steps,i)==i){
                                table.completeBuilderStep(worker.getUUID(),i);
                                return true;
                            }
                        }else unresolved.add(i);
                    }
                    // Refresh only real neighbors, in bounded rotating
                    // slices. Never write a piston head or a flow level.
                    if(!unresolved.isEmpty()&&(s.lastPhysics==Long.MIN_VALUE||now-s.lastPhysics>=20)){
                        s.lastPhysics=now;
                        int count=Math.min(8,unresolved.size());
                        for(int k=0;k<count;k++){
                            int i=unresolved.get(Math.floorMod(s.physicsOffset+k,unresolved.size()));
                            var step=steps.get(i);
                            BuilderDeferredState.refresh(level,new BlockPos(step.x(),step.y(),step.z()),step.encodedState(),rotation,mirror,owner);
                        }
                        s.physicsOffset+=count;
                    }
                }
            }
            // Repeated handoffs can keep one hat moving forever while
            // the actual build never advances. Audit on a bounded timer
            // even then; do not reset it on mere phase/claim churn.
            if(!travelGrace&&(table.builderInFinishingPass(steps)||table.builderCommissioning())
                    &&(s.lastAudit==Long.MIN_VALUE||now-s.lastAudit>=600)
                    &&(now-s.lastNewHatWork>=500||now-s.lastProgress>=200
                        &&table.builderWorkerIds().stream().noneMatch(id->{
                            var entity=level.getEntity(id);
                            return entity instanceof BuilderGolem hat&&BuilderFlight.moving(hat);
                        }))){
                s.lastAudit=now;
                if(table.repairCompletedBuilderCells(steps)){
                    // An actual world-state audit reopened paid cells. Give
                    // their workers a bounded repair window, but do not
                    // renew it indefinitely on repeated failed repairs.
                    long deadline=Math.min(now+1200,s.lastNewHatWork+3000);
                    s.finishingAuditGraceUntil=Math.max(s.finishingAuditGraceUntil,deadline);
                    s.lastProgress=now;
                    System.out.println("[HAT AUDIT GRACE] until="+s.finishingAuditGraceUntil);
                    return true;
                }
            }
            if(!travelGrace&&now-s.lastProgress>=STALL&&table.repairMissingBuilderAnchors(steps)){
                s.lastProgress=now;return true;
            }
            // After a sustained no-progress window, preserve troublesome
            // leaf tasks for final construction. Not marked complete.
            // Bounded to one leaf per 120 ticks; supports never postponed.
            // The all-worker watchdog can stop after 300 idle ticks.
            // Give the crew an independent frontier before that deadline.
            // A finishing group often needs a real depot round trip.
            // Give it more time before rotating and invalidating its orders.
            int groupWait=table.builderInFinishingPass(steps)||table.builderCommissioning()?320:160;
            if(!travelGrace&&now-s.lastProgress>=groupWait&&(s.lastLeafCheck==Long.MIN_VALUE||now-s.lastLeafCheck>=120)){
                if(table.deferStalledBuilderGroup(steps)){
                    s.lastLeafCheck=now;s.lastProgress=now;return true;
                }
            }
            if(!travelGrace&&now-s.lastProgress>=200&&(s.lastLeafCheck==Long.MIN_VALUE||now-s.lastLeafCheck>=120)){
                s.lastLeafCheck=now;
                int active=table.builderActiveStepIndex(steps);
                if(table.postponeStalledBuilderLeaf(steps,active)){
                    s.lastProgress=now;return true;
                }
                for(int candidate:table.builderLayerIndices(steps,layer))if(table.builderStepInActivePhase(steps,candidate)
                        &&table.postponeStalledBuilderLeaf(steps,candidate)){
                    s.lastProgress=now;return true;
                }
            }
            int claim=table.claimedStep(worker.getUUID());UUID id=worker.getUUID();
            if(s.hatClaim.getOrDefault(id,-2)!=claim){
                s.hatClaim.put(id,claim);s.hatClaimSince.put(id,now);
                int budget=160;
                if(claim>=0&&claim<steps.size()){
                    var target=steps.get(claim);
                    budget=stockedApproachBudget(Math.sqrt(worker.distanceToSqr(
                            target.x()+.5,target.y()+.5,target.z()+.5)));
                }
                s.hatClaimBudget.put(id,budget);
            }
            if(layer==Integer.MAX_VALUE||now-s.lastProgress<STALL||now<s.graceUntil
                    ||now-s.hatClaimSince.getOrDefault(id,now)<160
                    ||BuilderFlight.moving(worker)||BuilderFlight.makingProgress(worker,now)||worker.hasSupplyBox()
                    ||!BuilderBuildService.canRecoverFlyingWorker(worker)
                    ||BuilderDroppedBlockRecovery.busy(worker))return false;
            if(claim<0||claim>=steps.size())return false;
            var step=steps.get(claim);
            BlockPos target=new BlockPos(step.x(),step.y(),step.z());
            // An arrived hat must get its normal placement callback before
            // a no-progress watchdog discards the successful approach.
            // Confined slabs use a retained alternate flight, not repeated
            // unstocked handoffs between the same workers.
            var resolved=BuilderBlockResolver.resolve(step.encodedState(),
                    BuildSite.Rotation.values()[table.builderRotation()/90],
                    BuildSite.Mirror.values()[table.builderMirror()]);
            if(resolved!=null&&worker.carriedCount(resolved.item())>0
                    &&worker.distanceToSqr(target.getX()+.5,target.getY()+.5,target.getZ()+.5)>25
                    &&now-s.hatClaimSince.getOrDefault(id,now)<s.hatClaimBudget.getOrDefault(id,160)){
                // Do not hand off a stocked distant worker during a short
                // stationary gap between flight legs. Local stuck work
                // and the existing supply watchdog remain unchanged.
                return false;
            }
            if(resolved!=null&&(resolved.state().getBlock() instanceof net.minecraft.world.level.block.SlabBlock
                    ||resolved.state().getBlock() instanceof net.minecraft.world.level.block.AnvilBlock
                    ||BuilderAnchorSchedule.attachedControl(resolved.state()))
                    &&!BuilderBuildService.stagingFlyingWorker(worker)){
                boolean blocking=BuilderPlacementSpace.stepNeedsVacating(level,target,resolved.state(),false);
                if(BuilderFlight.safeWorkPose(level,worker,target,worker.position(),blocking))return false;
                var retained=s.slabRetained.computeIfAbsent(claim,k->new HashSet<>());
                if(retained.add(id)){
                    boolean routed=BuilderFlight.requestConfinedWork(level,worker,target,blocking);
                    System.out.println("[HAT SLAB RECOVERY] step="+claim+" target="+target+" worker="+id
                            +" retained="+routed+" feet="+worker.position()+" flight="+BuilderFlight.traceStatus(worker));
                    if(routed){
                        s.hatClaimSince.put(id,now);s.graceUntil=now+120;
                        return true;
                    }
                }
            }
            if(!BuilderBuildService.stagingFlyingWorker(worker)&&BuilderRailSlope.needsExtraStock(step.encodedState())&&!s.railRetained.containsKey(claim)){
                s.railRetained.put(claim,id);
                if(BuilderFlight.reposition(level,worker,target)){
                    s.hatClaimSince.put(id,now);s.graceUntil=now+120;
                    System.out.println("[HAT RAIL RECOVERY] retained claim="+claim+" worker="+id);return true;
                }
            }
            var tried=s.hatTried.computeIfAbsent(claim,k->new HashSet<>());
            if(tried.contains(id)&&now<s.hatRetry.getOrDefault(claim,0L))return false;
            if(now>=s.hatRetry.getOrDefault(claim,0L)){tried.clear();s.hatRetry.put(claim,now+600);}
            tried.add(id);
            table.waitForBuilderAccess(worker.getUUID(),claim,now,"individual flight recovery");
            table.releaseBuilderWorkOrder(worker.getUUID());
            BuilderBuildService.handoffFlyingWorker(table,worker,claim,now);
            boolean staging=BuilderBuildService.stagingFlyingWorker(worker);
            BuilderBuildService.resetFlyingWorker(worker,table);
            if(staging){
                BlockPos depot=table.builderUnloadingStorage();
                if(depot!=null)BuilderFlight.towardStorage(level,worker,depot);
                System.out.println("[HAT SUPPLY HANDOFF] step="+claim+" worker="+id);
            }else BuilderFlight.reposition(level,worker,target);
            s.graceUntil=now+100;
            System.out.println("[HAT INDIVIDUAL RECOVERY] worker="+worker.getUUID()+" target="+target+" layer="+layer);
            return true;
        }
        if(!s.recalling&&s.recovering.contains(worker.getUUID())){
            // This worker remains registered, retains its inventory and
            // completes its physical return while the safe crew works.
            if(tryUnload(level,worker,table,s)){
                s.recovering.remove(worker.getUUID());
                s.unloaded.add(worker.getUUID());
                BuilderTrace.decision(level,worker,"CREW_INDEPENDENT_RETURN",table.builderUnloadingStorage(),
                        "returned and unloaded; eligible next layer");
                parkAway(level,worker,table,s);
            }
            return true;
        }
        if(!s.recalling){
            if(layer!=s.layer){
                s.layer=layer;s.attempts=0;s.reduced=List.of();
                s.tried.clear();s.epochWork=work;
                s.parking.clear();s.best=work;s.lastProgress=now;s.graceUntil=0;
            }
            if(work>s.best){
                s.best=work;s.lastProgress=now;
                // Only renew after meaningful completed work; a single
                // incidental block must not cause an endless retreat loop.
                if(s.epochWork<0||work-s.epochWork>=32){
                    s.epochWork=work;s.attempts=0;s.tried.clear();
                    s.tried.addAll(s.reduced);
                }
            }
            if(layer==Integer.MAX_VALUE)return false;
            boolean alternative=false;
            for(UUID id:table.builderWorkerIds())
                if(!s.tried.contains(id)&&!s.recovering.contains(id)){alternative=true;break;}
            if(recoveryBudgetAvailable(s.attempts,table.builderWorkerIds().size(),alternative)
                    &&now>=s.graceUntil&&now-s.lastProgress>=STALL
                    &&remaining(table,steps,layer)>0){
                begin(level,table,steps);s=state(table);
            }
        }
        if(s.recalling){
            s.unloaded.retainAll(table.builderWorkerIds());
            if(!s.unloaded.contains(worker.getUUID())&&tryUnload(level,worker,table,s)){
                s.unloaded.add(worker.getUUID());
                s.recovering.remove(worker.getUUID());
            }
            List<UUID> live=table.builderWorkerIds();
            boolean all=s.unloaded.containsAll(live);
            // Only relax the barrier after the original full timeout,
            // and only if someone actually returned with empty pockets.
            // Missing or trapped workers remain in independent recovery.
            if(!all&&(now-s.started<RETURN_BUDGET||s.unloaded.isEmpty())){
                if(s.unloaded.contains(worker.getUUID()))parkAway(level,worker,table,s);
                return true;
            }
            s.recovering.clear();
            for(UUID id:live)if(!s.unloaded.contains(id))s.recovering.add(id);
            List<UUID> ready=live.stream().filter(s.unloaded::contains).toList();
            int active=table.builderActiveLayer(steps),count=remaining(table,steps,active);
            int cap=s.attempts>=2||count<=5?1:2;
            int n=Math.min(Math.min(cap,table.crewTarget()),ready.size());
            List<UUID> chosen=active==s.layer?chooseRecoveryStaff(ready,s.tried,n):List.of();
            // If no untried worker actually returned, retain a real
            // returned worker rather than assigning a stranded one.
            if(chosen.isEmpty()&&active==s.layer&&n>0)
                chosen=List.of(ready.getFirst());
            s.tried.addAll(chosen);
            s.reduced=List.copyOf(chosen);s.recalling=false;
            s.best=table.builderWorkDone();s.lastProgress=now;s.graceUntil=now+RESUME_GRACE;
            table.beginBuilderZonePlan();
            BuilderMaterialNetwork.resetForCrew(table);
            BuilderBuildService.resetCrewActions(level,table,s.recovering);
            table.setProblem("Crew recovery: resuming remaining layer with "+(chosen.isEmpty()?ready.size():chosen.size())
                    +" Builders; "+s.recovering.size()+" still returning");
            System.out.println("[CREW RETREAT RESUME] layer="+active+" remaining="+count
                    +" active="+chosen+" unloaded="+s.unloaded.size()+" independent="+s.recovering
                    +" tried="+s.tried+" epochWork="+s.epochWork);
            return true;
        }
        if(!s.reduced.isEmpty()&&!s.reduced.contains(worker.getUUID())){
            parkAway(level,worker,table,s);return true;
        }
        return false;
    }
    private static boolean observeBubbleFrontier(ServerLevel level,BuilderGolem worker,
            WorkerStationBlockEntity table,List<BuilderConstructionPlan.Step> steps,State s){
        var owner=level.getServer().getPlayerList().getPlayer(worker.owner());
        if(owner==null||owner.level()!=level)return false;
        var rotation=BuildSite.Rotation.values()[table.builderRotation()/90];
        var mirror=BuildSite.Mirror.values()[table.builderMirror()];
        int n=steps.size(),refreshed=0,observed=0;
        if(n==0)return false;
        int start=Math.floorMod(s.bubbleOffset,n);
        for(int k=0;k<n;k++){
            int i=(start+k)%n;
            var step=steps.get(i);
            if(step.ignorePlant()||!BuilderWaterPass.isBubbleColumn(step.encodedState())
                    ||!table.builderStepReadyForClaim(i)||!table.builderStepInActivePhase(steps,i)
                    ||table.builderStepClaimedByOther(worker.getUUID(),i))continue;
            BlockPos at=new BlockPos(step.x(),step.y(),step.z());
            if(!level.hasChunkAt(at)||!level.mayInteract(owner,at))continue;
            var desired=BuilderBlockResolver.resolve(step.encodedState(),rotation,mirror);
            if(desired==null)continue;
            var actual=level.getBlockState(at);
            if(BuilderPlacementState.matches(actual,desired.state(),step.encodedState())){
                if(table.claimPreferredBuilderZoneStep(worker.getUUID(),List.of(i),steps,i)==i){
                    table.recordBuilderPlacement(step.requiredItem());
                    if(table.completeBuilderStep(worker.getUUID(),i)){
                        observed++;
                        s.bubbleOffset=(i+1)%n;
                        if(observed>=8||table.activeOrder()==null)break;
                    }
                }
            }else if(refreshed<8&&actual.is(net.minecraft.world.level.block.Blocks.WATER)
                    &&actual.getFluidState().isSource()
                    &&BuilderWaterPass.refreshBubble(level,at,desired.state())){
                refreshed++;
                s.bubbleOffset=(i+1)%n;
            }
            if(refreshed>=8&&observed>0)break;
        }
        if(observed>0)System.out.println("[HAT BUBBLE OBSERVED] matched="+observed+" refreshed="+refreshed);
        return observed>0;
    }
    private static boolean tryUnload(ServerLevel level,BuilderGolem worker,WorkerStationBlockEntity table,State s){
        if(BuilderFlight.moving(worker)||BuilderGrappleAccess.active(worker)
                ||BuilderScaffolding.isControllingMovement(worker))return false;
        if(!BuilderBuildService.parkAtOnSite(level,worker,table)){
            long now=level.getGameTime();
            BlockPos depot=table.builderUnloadingStorage();
            UUID id=worker.getUUID();
            if(depot!=null){
                double distance=worker.distanceToSqr(depot.getX()+.5,depot.getY(),depot.getZ()+.5);
                if(distance<s.bestReturnDistance.getOrDefault(id,Double.POSITIVE_INFINITY)-.25){
                    s.bestReturnDistance.put(id,distance);s.lastReturnProgress.put(id,now);
                }
                long last=s.lastReturnProgress.computeIfAbsent(id,k->now);
                if(!BuilderEscapeBox.escaping(worker)&&now-last>=160&&now>=s.retry.getOrDefault(id,0L)){
                    s.retry.put(id,now+120);BuilderReturnService.resetApproach(worker);
                }
            }
            return false;
        }
        BuilderScaffolding.retrieve(level,worker,table,false);
        if(worker.hasSupplyBox()){
            if(!BuilderSupplyInventory.depositBox(table,worker.supplyBox()))return false;
            worker.clearSupplyBox();
        }
        if(!BuilderDroppedBlockRecovery.unloadRecoveredAtSite(worker,table)
                ||!BuilderSupplyInventory.returnPouch(table,worker)
                ||!worker.isEmpty()||worker.hasSupplyBox())return false;
        BuilderTrace.decision(level,worker,"CREW_UNLOADED",table.builderUnloadingStorage(),"physical return and empty inventory verified");
        System.out.println("[CREW RETREAT UNLOADED] "+worker.getUUID()+" at="+worker.blockPosition());
        return true;
    }
    private static void parkAway(ServerLevel level,BuilderGolem worker,WorkerStationBlockEntity table,State s){
        BlockPos depot=table.builderUnloadingStorage();
        if(depot==null)return;
        BlockPos stand=s.parking.get(worker.getUUID());
        if(stand==null||!WorkerNavigation.canStandOn(level,worker,stand)){
            var choices=new ArrayList<BlockPos>();
            for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++){
                if(Math.max(Math.abs(dx),Math.abs(dz))!=3)continue;
                BlockPos at=depot.offset(dx,0,dz);
                if(!s.parking.containsValue(at)&&WorkerNavigation.canStandOn(level,worker,at))choices.add(at);
            }
            stand=WorkerNavigation.selectExecutableStand(level,worker,choices);
            if(stand==null){WorkerNavigation.stop(worker);return;}
            s.parking.put(worker.getUUID(),stand);
        }
        if(worker.distanceToSqr(stand.getX()+.5,stand.getY(),stand.getZ()+.5)<.16){
            WorkerNavigation.stop(worker);return;
        }
        WorkerNavigation.routeToExact(level,worker,stand,.8);
    }
}
