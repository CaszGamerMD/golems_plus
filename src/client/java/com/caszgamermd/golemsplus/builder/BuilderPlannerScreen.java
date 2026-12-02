package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.StationSettingsNetworking;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorkerStationMenu;
import com.caszgamermd.golemsplus.world.WorkerStationScreen;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Dedicated full-screen Builder planner, not the cramped old workstation
 * right pane. All actual job data is server-owned in the block entity; this
 * cache keeps only presentation state when the player closes/reopens.
 */
public final class BuilderPlannerScreen extends WorkerStationScreen {
    private enum Page { JOB, PLACEMENTS, RULES, MATERIAL_EDIT, DEBUG }
    private enum Sort { ALPHABETICAL, VOLUME, LEFT }
    private record Memory(Page page,Sort sort,int scroll,int placementPage,
                          int jobPage,String search){}
    private static final Map<String,Memory> VIEW=new HashMap<>();
    private Page page=Page.JOB;
    private Sort sort=Sort.ALPHABETICAL;
    private int scroll,placementPage,jobPage;
    private String search="";
    private EditBox query,heightInput;
    private final Inventory playerInventory;
    private String ruleSource,ruleText="";
    private String notice="";
    private int deleteConfirm=-1;
    private int seenJobs=-1,seenSelected=-1,seenHeight=Integer.MIN_VALUE,debugScroll;
    private Button vegetationButton,applyY,minusY,plusY,pauseResume,startButton;
    private final List<Button> scopeButtons=new ArrayList<>();
    private final Map<Integer,Button> jobTabs=new HashMap<>();
    private static final Map<BlockPos,List<String>> DEBUG_LOG=new HashMap<>();
    private static final Map<BlockPos,BuilderDiagnostics.Report> LAST_REPORT=new HashMap<>();
    private BuilderDiagnostics.Report seenReport;
    private static boolean echoDebugChat=false;
    public static void registerDiagnostics(){
        ClientPlayNetworking.registerGlobalReceiver(BuilderDiagnostics.Report.TYPE,(report,context)->
            context.client().execute(()->{
                var log=DEBUG_LOG.computeIfAbsent(report.table(),key->new ArrayList<>());
                log.add(report.message());
                while(log.size()>8)log.removeFirst();
                LAST_REPORT.put(report.table(),report);
                while(DEBUG_LOG.size()>32){
                    BlockPos oldest=DEBUG_LOG.keySet().iterator().next();
                    DEBUG_LOG.remove(oldest);LAST_REPORT.remove(oldest);
                }
                if(echoDebugChat&&context.client().player!=null)
                    context.client().player.sendSystemMessage(Component.literal("[Builder] "+report.message()));
            }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT
                .register((handler,minecraft)->{DEBUG_LOG.clear();LAST_REPORT.clear();});
    }
    private static String scopeLabel(int mode,int y){
        return switch(mode){case 1->"Y+ : build from "+y+" upward";
            case 2->"Y- : build from "+y+" downward";default->"ALL : entire schematic";};
    }
    private String fit(String value,int pixels){
        if(pixels<=0)return "";
        if(font.width(value)<=pixels)return value;
        int n=value.length();
        while(n>0&&font.width(value.substring(0,n)+"…")>pixels)n--;
        return n==0?"":value.substring(0,n)+"…";
    }
    private List<String> debugLines(){
        var out=new ArrayList<String>();
        var t=station();
        if(t!=null){
            out.add("Job: "+t.placedSchematicName()+" | "+t.phase());
            out.add(scopeLabel(t.builderHeightMode(),t.builderStartY()));
            out.add("Origin: "+t.builderOrigin().toShortString());
            out.add("Progress: "+t.builderWorkDone()+"/"+t.builderWorkTotal()
                    +" | cursor "+t.builderCursor()+"/"+t.builderBlocks());
            out.add("Crew: "+t.builderWorkerIds().size()+"/"+t.crewTarget());
            if(!t.problem().isBlank())out.add("Planner: "+t.problem());
        }
        var log=DEBUG_LOG.getOrDefault(menu.stationPos(),List.of());
        for(int i=log.size()-1;i>=0;i--)out.add(log.get(i));
        var wrapped=new ArrayList<String>();
        int available=Math.max(60,panelWidth-SIDE-36);
        for(String entry:out){
            for(String line:entry.split("\\n",-1)){
                while(font.width(line)>available&&line.length()>1){
                    int low=1,high=line.length();
                    while(low<high){
                        int mid=(low+high+1)/2;
                        if(font.width(line.substring(0,mid))<=available)low=mid;
                        else high=mid-1;
                    }
                    int n=low;
                    int space=line.lastIndexOf(' ',n);
                    if(space>0)n=space;
                    wrapped.add(line.substring(0,n));line=line.substring(n).stripLeading();
                }
                wrapped.add(line);
            }
            wrapped.add("");
        }
        return wrapped;
    }
    @Override protected void containerTick(){
        super.containerTick();
        var report=LAST_REPORT.get(menu.stationPos());
        if(report!=null&&report!=seenReport){
            seenReport=report;notice=report.message();debugScroll=0;
        }
        var t=station();
        if(t==null)return;
        int count=t.builderJobs().size(),selected=t.selectedBuilderJob();
        if(count!=seenJobs||selected!=seenSelected){
            deleteConfirm=-1;show(page==Page.MATERIAL_EDIT?Page.JOB:page);return;
        }
        if(heightInput!=null&&seenHeight!=t.builderStartY()){
            seenHeight=t.builderStartY();heightInput.setValue(Integer.toString(seenHeight));
        }
        boolean editable=t.hasPlacedSchematic()&&t.activeOrder()==null;
        for(int i=0;i<scopeButtons.size();i++){
            Button b=scopeButtons.get(i);
            b.setMessage(Component.literal((t.builderHeightMode()==i?"✓ ":"")
                    +(i==0?"ALL":i==1?"Y+ UP":"Y- DOWN")));
            b.active=editable;
        }
        if(heightInput!=null)heightInput.setEditable(editable);
        if(applyY!=null)applyY.active=editable;
        if(minusY!=null)minusY.active=editable;
        if(plusY!=null)plusY.active=editable;
        if(vegetationButton!=null)vegetationButton.setMessage(Component.literal(
                "IGNORE CROPS/PLANTS: "+(t.builderIgnorePlants()?"ON":"OFF")));
        if(startButton!=null)startButton.active=editable;
        if(pauseResume!=null){
            pauseResume.active=t.activeOrder()!=null;
            pauseResume.setMessage(Component.literal(t.phase()==com.caszgamermd.golemsplus.worker.WorkerPhase.PAUSED?"RESUME":"PAUSE"));
        }
        var jobs=t.builderJobs();
        for(var e:jobTabs.entrySet())if(e.getKey()<jobs.size()){
            int i=e.getKey();var job=jobs.get(i);
            e.getValue().setMessage(Component.literal(fit((i==selected?"▶ ":"")+job.name(),111)));
            e.getValue().active=t.activeOrder()==null&&i!=selected;
        }
    }
    private List<LitematicaPlacementClient.PlacementChoice> choices=List.of();
    private static final int TEXT=0xffdce9e6, MUTED=0xffa6c0c7, GREEN=0xff89f39f,
            YELLOW=0xffffd379, RED=0xffff7b81, WHITE=0xfff4f5f5;
    private static final int SIDE=220;
    private int panelWidth=600,panelHeight=390;
    public BuilderPlannerScreen(WorkerStationMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        playerInventory=inventory;
        titleLabelX=15;titleLabelY=10;inventoryLabelX=18;inventoryLabelY=188;
    }
    /** Full viewport JEI exclusion area. Container's default width is
     * small due to inventory slots, but the Builder planner fills the screen.
     */
    public net.minecraft.client.renderer.Rect2i plannerBounds(){
        return new net.minecraft.client.renderer.Rect2i(
                leftPos,topPos,panelWidth,panelHeight);
    }
    private String key(){
        return (minecraft!=null&&minecraft.level!=null?
                minecraft.level.dimension().identifier().toString():"world")
                +":"+menu.stationPos().asLong();
    }
    private WorkerStationBlockEntity station(){
        if(minecraft==null||minecraft.level==null)return null;
        return minecraft.level.getBlockEntity(menu.stationPos())
                instanceof WorkerStationBlockEntity t?t:null;
    }
    private void remember(){
        if(query!=null)search=query.getValue();
        VIEW.put(key(),new Memory(page,sort,scroll,placementPage,jobPage,search));
    }
    @Override protected void init(){
        // The old UI forced a minimum 520x420 box even when Minecraft was
        // scaled smaller. That moved the real inventory slots off-screen.
        // Use the available viewport while retaining the minimum underlying
        // menu size for the physical 9-column inventory.
        panelWidth=Math.max(imageWidth,Math.min(1200,width-16));
        panelHeight=Math.max(imageHeight,Math.min(900,height-16));
        super.init();
        // Container-screen image dimensions are final in Minecraft 26.2.
        // The planner draws across the actual viewport and repositions slots.
        leftPos=(width-panelWidth)/2;
        topPos=(height-panelHeight)/2;
        clearWidgets();
        Memory saved=VIEW.get(key());
        if(saved!=null){
            page=saved.page()==Page.MATERIAL_EDIT?Page.JOB:saved.page();sort=saved.sort();
            scroll=saved.scroll();placementPage=saved.placementPage();
            jobPage=saved.jobPage();search=saved.search();
        }
        buildWidgets();
    }
    @Override public void onClose(){
        remember();
        super.onClose();
    }
    // AbstractContainerScreen uses its original 375x254 image dimensions
    // to test clicks outside. This planner is much larger, so normal clicks
    // in the player's 36 slots (and the planner's 27 input slots) were
    // incorrectly interpreted as THROW/DROP carried items.
    //
    // No click inside the planner should ever count as a world drop; players
    // can still use Q in their inventory if they deliberately want to drop.
    @Override protected boolean hasClickedOutside(double mouseX,double mouseY,
            int left,int top){
        return false;
    }
    @Override public boolean keyPressed(KeyEvent key){
        if(key.isEscape()){onClose();return true;}
        if(getFocused() instanceof EditBox e&&e.keyPressed(key))return true;
        if(key.isCycleFocus())return super.keyPressed(key);
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(page==Page.DEBUG){
            debugScroll=Math.max(0,debugScroll+(dy>0?-3:3));return true;
        }
        if(page==Page.PLACEMENTS){
            placementPage=Math.max(0,placementPage+(dy>0?-1:1));
            show(Page.PLACEMENTS);return true;
        }
        if(x>=leftPos+SIDE){
            scroll=Math.max(0,scroll+(dy>0?-1:1));
            remember();return true;
        }
        return super.mouseScrolled(x,y,dx,dy);
    }
    private int materialWidth(){return Math.max(200,panelWidth-SIDE-35);}
    private int columns(){return Math.max(3,materialWidth()/76);}
    private int rows(){return Math.max(2,(panelHeight-225)/62);}
    private int pageSize(){return columns()*rows();}
    private void show(Page next){
        remember();page=next;
        clearWidgets();buildWidgets();remember();
    }
    private Button button(String caption,int x,int y,int w,Runnable run){
        return addRenderableWidget(Button.builder(Component.literal(caption),
                event->run.run()).bounds(leftPos+x,topPos+y,w,20).build());
    }
    private void send(String action,int number){
        if(!ClientPlayNetworking.canSend(StationSettingsNetworking.Change.TYPE)){
            notice="Server is missing Builder settings support";
            return;
        }
        ClientPlayNetworking.send(new StationSettingsNetworking.Change(
                menu.stationPos(),action,"",number,0,0,0));
        notice="Requested: "+action.replace('_',' ');
    }
    private void sendRule(int mode){
        if(ruleSource==null)return;
        String value=mode==2?ruleText.trim().toLowerCase():"";
        String packed=ruleSource+"|"+value;
        if(packed.length()>120){
            notice="Material IDs too long for settings packet";return;
        }
        Identifier replacement=Identifier.tryParse(value);
        if(mode==2&&(replacement==null
                ||!BuiltInRegistries.ITEM.containsKey(replacement)
                ||!(BuiltInRegistries.ITEM.getValue(replacement) instanceof BlockItem))){
            notice="Click a placeable block in your inventory first";return;
        }
        if(!ClientPlayNetworking.canSend(StationSettingsNetworking.Change.TYPE)){
            notice="Server missing material rule support";return;
        }
        ClientPlayNetworking.send(new StationSettingsNetworking.Change(
                menu.stationPos(),"builder_material",packed,mode,0,0,0));
        notice=mode==1?"Ignoring unplaced "+ruleSource:
                mode==0?"Restoring original "+ruleSource:
                        "Replacing unplaced "+ruleSource+" with "+value;
        ruleSource=null;ruleText="";show(Page.JOB);
    }
    private String sourceFor(String shown,WorkerStationBlockEntity table){
        for(var row:table.builderMaterialRules().entrySet())
            if(shown.equals(row.getValue()))return row.getKey();
        return shown;
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick){
        if(page==Page.MATERIAL_EDIT&&event.button()==0){
            int slot=inventoryPickerSlot(event.x(),event.y());
            if(slot>=0){
                ItemStack stack=currentPlayerInventory().getItem(slot);
                if(stack.isEmpty()){
                    notice="Choose a nonempty inventory slot";
                }else if(!(stack.getItem() instanceof BlockItem)){
                    notice="Choose a placeable block item (not a tool or material)";
                }else{
                    ruleText=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                    notice="Selected "+ruleText+". Confirm with APPLY REPLACEMENT.";
                }
                return true; // Visual picker only: never move or consume items.
            }
        }
        if(page==Page.JOB&&event.button()==1&&ruleSource==null){
            var rows=materials();
            int columns=columns(),first=scroll*columns;
            for(int i=first;i<Math.min(rows.size(),first+pageSize());i++){
                int n=i-first,px=leftPos+SIDE+22+(n%columns)*76;
                int py=topPos+139+(n/columns)*62;
                if(event.x()>=px&&event.x()<px+45
                        &&event.y()>=py&&event.y()<py+45){
                    var table=station();
                    if(table==null)return true;
                    ruleSource=sourceFor(rows.get(i).getKey(),table);
                    ruleText=table.builderMaterialRules()
                            .getOrDefault(ruleSource,"");
                    if(ruleText.equals("!"))ruleText="";
                    show(Page.MATERIAL_EDIT);
                    return true;
                }
            }
        }
        return super.mouseClicked(event,doubleClick);
    }
    private void placements(){
        try{
            choices=LitematicaPlacementClient.placements();
            placementPage=0;
            show(Page.PLACEMENTS);
        }catch(Exception ex){
            notice=ex.getMessage()==null?"Litematica placements unavailable":ex.getMessage();
        }
    }
    private void buildWidgets(){
        var table=station();
        query=null;heightInput=null;scopeButtons.clear();jobTabs.clear();
        vegetationButton=applyY=minusY=plusY=pauseResume=startButton=null;
        int jobCount=table==null?0:table.builderJobs().size();
        seenJobs=jobCount;seenSelected=table==null?-1:table.selectedBuilderJob();
        seenHeight=table==null?0:table.builderStartY();
        int visibleTabs=Math.max(2,Math.min(6,(panelWidth-205)/125));
        jobPage=Math.clamp(jobPage,0,Math.max(0,(jobCount-1)/visibleTabs));
        button("<",12,39,22,()->{jobPage=Math.max(0,jobPage-1);show(page);});
        for(int i=jobPage*visibleTabs;i<Math.min(jobCount,(jobPage+1)*visibleTabs);i++){
            int n=i,at=i-jobPage*visibleTabs;
            var job=table.builderJobs().get(i);
            String label=fit((n==table.selectedBuilderJob()?"▶ ":"")+job.name(),111);
            Button tab=button(label,40+at*125,39,121,()->{
                if(table.activeOrder()!=null&&table.selectedBuilderJob()!=n){
                    notice="Finish/cancel the running job before switching";
                    return;
                }
                send("builder_select",n);
                deleteConfirm=-1;
            });
            tab.active=table.activeOrder()==null&&n!=table.selectedBuilderJob();
            jobTabs.put(n,tab);
        }
        button(">",Math.min(panelWidth-174,40+visibleTabs*125),39,22,()->{
            jobPage=Math.min(Math.max(0,(jobCount-1)/visibleTabs),jobPage+1);
            show(page);
        });
        button("+ NEW JOB",panelWidth-134,39,118,this::placements);
        if(page==Page.DEBUG){
            int w=Math.max(55,(panelWidth-SIDE-44)/3);
            button("BACK",SIDE+12,92,w,()->show(Page.JOB));
            button("REFRESH",SIDE+16+w,92,w,()->{debugScroll=0;send("builder_debug",0);});
            button(echoDebugChat?"CHAT: ON":"CHAT: OFF",SIDE+20+w*2,92,w,()->{
                echoDebugChat=!echoDebugChat;show(Page.DEBUG);
            });
            button("COPY REPORT",SIDE+12,panelHeight-42,120,()->{
                if(minecraft!=null)minecraft.keyboardHandler.setClipboard(String.join("\n",debugLines()));
            });
            return;
        }

        if(page==Page.PLACEMENTS){
            button("REFRESH",SIDE+12,92,100,this::placements);
            button("BACK TO JOB",SIDE+119,92,126,()->show(Page.JOB));
            int maxPerPage=Math.max(4,(panelHeight-182)/30);
            int max=Math.max(0,(choices.size()-1)/maxPerPage);
            placementPage=Math.min(placementPage,max);
            for(int i=placementPage*maxPerPage;
                    i<Math.min(choices.size(),(placementPage+1)*maxPerPage);i++){
                int at=i-placementPage*maxPerPage;
                var placement=choices.get(i);
                String label=(placement.enabled()?"":"[DISABLED] ")+placement.name()
                        +" @ "+placement.origin().toShortString();
                if(label.length()>75)label=label.substring(0,74)+"…";
                button(label,SIDE+15,129+at*30,
                        Math.min(materialWidth()-10,panelWidth-SIDE-40),()->{
                    try{
                        LitematicaPlacementClient.sendPlacement(placement,menu.stationPos());
                        notice="Uploading selected placement. Server will save its block list.";
                        show(Page.JOB);
                    }catch(Exception e){
                        notice="Placement upload failed: "+e.getMessage();
                    }
                });
            }
            button("PREV",SIDE+16,panelHeight-43,85,()->{
                placementPage=Math.max(0,placementPage-1);show(Page.PLACEMENTS);
            });
            button("NEXT",SIDE+110,panelHeight-43,85,()->{
                placementPage=Math.min(max,placementPage+1);show(Page.PLACEMENTS);
            });
            return;
        }
        if(page==Page.MATERIAL_EDIT){
            int fieldWidth=Math.max(100,panelWidth-SIDE-46);
            if(ruleSource!=null){
                button(fieldWidth<165?"APPLY":"APPLY REPLACEMENT",
                        SIDE+22,166,fieldWidth,()->sendRule(2));
                button(fieldWidth<165?"IGNORE":"IGNORE ALL UNPLACED",
                        SIDE+22,191,fieldWidth,()->sendRule(1));
                button(fieldWidth<165?"RESET":"RESET TO ORIGINAL",
                        SIDE+22,216,fieldWidth,()->sendRule(0));
                button("CANCEL",22,panelHeight-35,176,()->{
                    ruleSource=null;ruleText="";show(Page.JOB);
                });
            }
            return;
        }
        if(page==Page.RULES){
            button("BACK TO MATERIALS",SIDE+15,91,175,()->{
                scroll=0;show(Page.JOB);
            });
            if(table!=null){
                var rules=new ArrayList<>(table.builderMaterialRules().entrySet());
                rules.sort(Map.Entry.comparingByKey());
                int perPage=Math.max(3,(panelHeight-180)/30);
                int first=scroll*perPage;
                for(int i=first;i<Math.min(rules.size(),first+perPage);i++){
                    var entry=rules.get(i);
                    String source=entry.getKey(),target=entry.getValue();
                    int row=i-first;
                    button(shorten(source+" -> "+(target.equals("!")?
                            "IGNORED":target),70),SIDE+16,126+row*30,
                            panelWidth-SIDE-45,()->{
                        ruleSource=source;ruleText=target.equals("!")?"":target;
                        show(Page.MATERIAL_EDIT);
                    });
                }
                button("PREV",SIDE+16,panelHeight-43,85,()->{
                    scroll=Math.max(0,scroll-1);show(Page.RULES);
                });
                button("NEXT",SIDE+110,panelHeight-43,85,()->{
                    scroll=Math.min(Math.max(0,(rules.size()-1)/perPage),
                            scroll+1);show(Page.RULES);
                });
            }
            return;
        }
        button(sort==Sort.ALPHABETICAL?"SORT: A-Z":sort==Sort.VOLUME?"SORT: QTY":"SORT: LEFT",SIDE+14,94,116,()->{
            sort=sort==Sort.ALPHABETICAL?Sort.VOLUME:sort==Sort.VOLUME?Sort.LEFT:Sort.ALPHABETICAL;
            scroll=0;show(Page.JOB);
        });
        query=new EditBox(font,leftPos+SIDE+142,topPos+95,
                Math.max(140,Math.min(260,materialWidth()-160)),18,
                Component.literal("Search materials"));
        query.setMaxLength(80);query.setValue(search);
        addRenderableWidget(query);
        int y=panelHeight-106;
        int gap=4,w=Math.max(42,(panelWidth-SIDE-38)/3);
        int x1=SIDE+12,x2=x1+w+gap,x3=x2+w+gap;
        startButton=button("START",x1,y,w,()->send("builder_start",0));
        startButton.active=table!=null&&table.hasPlacedSchematic()&&table.activeOrder()==null;
        pauseResume=button(table!=null&&table.phase()==com.caszgamermd.golemsplus.worker.WorkerPhase.PAUSED?"RESUME":"PAUSE",x2,y,w,()->{
            var current=station();
            if(current!=null)send(current.phase()==com.caszgamermd.golemsplus.worker.WorkerPhase.PAUSED?"builder_resume":"builder_pause",0);
        });
        pauseResume.active=table!=null&&table.activeOrder()!=null;
        button("SUPPLIES",x3,y,w,()->send("builder_supplies",0));
        button("STORAGE",x1,y+27,w,()->{
            send("builder_storage",0);
            notice="Close the planner, then right-click a staging chest";
        });
        button("SCAN STOCK",x2,y+27,w,()->send("builder_refresh",0));
        button("CANCEL",x3,y+27,w,()->send("builder_cancel",0));
        button(deleteConfirm>=0?"CONFIRM":"DELETE",
                x1,y+54,w,()->{
            if(table==null||table.selectedBuilderJob()<0)return;
            if(table.activeOrder()!=null){
                notice="Cancel the running construction before deleting its job";
                return;
            }
            if(deleteConfirm!=table.selectedBuilderJob()){
                deleteConfirm=table.selectedBuilderJob();
                notice="Press CONFIRM DELETE to remove only this saved job";
                show(Page.JOB);
                return;
            }
            send("builder_delete",deleteConfirm);
            deleteConfirm=-1;
            notice="Job delete requested. Saved material inventory is not destroyed.";
            show(Page.JOB);
        });
        button("RECALC",x2,y+54,w,()->{
            if(table!=null&&table.activeOrder()!=null){
                send("builder_restart_order",0);
                notice="Requesting new remaining-blocks minus OnSite Storage order";
            }else notice="Start the selected build before restarting its order";
        });
        button("RULES",x3,y+54,w,()->{
            scroll=0;show(Page.RULES);
        });
        // Saved per job, not globally. Keep this control on the Planner's
        // left side so it does not overlap the material list/footer.
        var vegetation=Button.builder(Component.literal(
                table!=null&&table.builderIgnorePlants()
                        ?"IGNORE CROPS/PLANTS: ON"
                        :"IGNORE CROPS/PLANTS: OFF"),control->{
            if(table==null||!table.hasPlacedSchematic()){
                notice="Select a saved Builder job first";
                return;
            }
            boolean enable=!control.getMessage().getString().endsWith("ON");
            send("builder_ignore_plants",enable?1:0);
            control.setMessage(Component.literal(enable
                    ?"IGNORE CROPS/PLANTS: ON"
                    :"IGNORE CROPS/PLANTS: OFF"));
            notice="Only schematic vegetation placement is skipped; "
                    +"site clearing remains enabled";
        }).bounds(leftPos+18,topPos+232,194,20).build();
        vegetationButton=addRenderableWidget(vegetation);
        heightInput=new EditBox(font,leftPos+18,topPos+114,90,18,
                Component.literal("World start Y"));
        heightInput.setMaxLength(7);
        heightInput.setValue(table==null?"0":""+table.builderStartY());
        addRenderableWidget(heightInput);
        applyY=button("APPLY Y",117,113,86,()->{
            try{
                int worldY=Integer.parseInt(heightInput.getValue().trim());
                send("builder_height_y",worldY);
            }catch(NumberFormatException ex){
                notice="Enter a valid world height, e.g. 64";
            }
        });
        minusY=button("Y - 1",18,139,91,()->send("builder_height_delta",-1));
        plusY=button("Y + 1",113,139,90,()->send("builder_height_delta",1));
        for(int i=0;i<3;i++){
            final int mode=i;
            scopeButtons.add(button((table!=null&&table.builderHeightMode()==i?"✓ ":"")
                    +(i==0?"ALL":i==1?"Y+ UP":"Y- DOWN"),18+i*65,163,63,
                    ()->send("builder_height_mode",mode)));
        }
        button("PREVIEW",18,205,91,()->send("builder_preview",0));
        button("DEBUG",113,205,90,()->{debugScroll=0;show(Page.DEBUG);send("builder_debug",0);});
        button("CREW -",18,285,90,()->{
            if(table!=null)send("crew",Math.max(1,table.crewTarget()-1));
        });
        button("CREW +",113,285,90,()->{
            if(table!=null)send("crew",Math.min(8,table.crewTarget()+1));
        });
    }
    // The Builder kiosk has no real container slots. This is a read-only
    // view of the player's 27 main slots and 9 hotbar slots. Clicking a block
    // chooses its item ID; the physical stack never leaves the inventory.
    // The Builder table deliberately has NO container/menu slots. Use
    // the locally synced player inventory for an explicit read-only picker.
    // A container inventory object supplied during screen construction can
    // be stale after a client-side screen rebuild or inventory update.
    private Inventory currentPlayerInventory(){
        return minecraft!=null&&minecraft.player!=null
                ?minecraft.player.getInventory():playerInventory;
    }
    private int inventoryPickerX(int index){
        return leftPos+26+(index%9)*19;
    }
    private int inventoryPickerY(int index){
        return topPos+(index<9?190:112+((index-9)/9)*19);
    }
    private int inventoryPickerSlot(double mouseX,double mouseY){
        for(int i=0;i<36;i++){
            int x=inventoryPickerX(i),y=inventoryPickerY(i);
            if(mouseX>=x&&mouseX<x+18&&mouseY>=y&&mouseY<y+18)
                return i;
        }
        return -1;
    }
    private int inventoryStackCount(){
        Inventory inventory=currentPlayerInventory();
        int count=0;
        for(int i=0;i<36;i++)
            if(!inventory.getItem(i).isEmpty())count++;
        return count;
    }
    /** Draw in the BACKGROUND's ABSOLUTE coordinate space, just like
     * the rest of this full-screen planner. The previous pseudo-slots
     * were emitted in extractLabels() using local coordinates and were
     * not reliably visible in the slotless kiosk at all GUI scales.
     * Hitboxes use inventoryPickerX/Y directly, so clicks and icons share
     * precisely the same positions, regardless of the viewport origin.
     */
    private void renderInventoryPicker(GuiGraphicsExtractor g){
        Inventory inventory=currentPlayerInventory();
        int x0=leftPos+19,y0=topPos+107;
        g.fill(x0-2,y0-2,x0+185,y0+105,0xff4b6875);
        g.fill(x0,y0,x0+183,y0+103,0xff142631);
        for(int i=0;i<36;i++){
            ItemStack stack=inventory.getItem(i);
            int x=inventoryPickerX(i),y=inventoryPickerY(i);
            boolean block=!stack.isEmpty()&&stack.getItem() instanceof BlockItem;
            boolean selected=block&&ruleText.equals(
                    BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            g.fill(x-1,y-1,x+18,y+18,selected?GREEN:0xff68838f);
            g.fill(x,y,x+17,y+17,0xff233a44);
            if(!stack.isEmpty()){
                g.item(stack,x,y);
                if(!block)g.fill(x,y,x+16,y+16,0x770e1b21);
                if(stack.getCount()>1){
                    String count=Integer.toString(stack.getCount());
                    g.text(font,count,x+17-font.width(count),y+9,WHITE,true);
                }
            }
        }
    }
    private List<Map.Entry<String,Long>> materials(){
        WorkerStationBlockEntity table=station();
        if(table==null)return List.of();
        String filter=query!=null?query.getValue().toLowerCase():search.toLowerCase();
        List<Map.Entry<String,Long>> out=new ArrayList<>();
        for(var row:table.builderRemaining().entrySet())
            if(filter.isBlank()||row.getKey().toLowerCase().contains(filter))
                out.add(row);
        if(sort==Sort.ALPHABETICAL)
            out.sort(Map.Entry.comparingByKey());
        else if(sort==Sort.VOLUME)
            out.sort(Comparator.<Map.Entry<String,Long>>comparingLong(
                    Map.Entry::getValue).reversed().thenComparing(Map.Entry::getKey));
        else out.sort(Comparator.<Map.Entry<String,Long>>comparingLong(
                e->Math.max(0L,e.getValue()
                        -table.builderStagedStock().getOrDefault(e.getKey(),0)))
                .reversed().thenComparing(Map.Entry::getKey));
        return out;
    }
    private int color(WorkerStationBlockEntity table,String id,long remaining){
        long staged=table.builderStagedStock().getOrDefault(id,0);
        long shortage=Math.max(0,remaining-staged);
        if(shortage==0)return GREEN;
        if(!table.builderStockChecked())return WHITE;
        long warehouse=table.builderWarehouseStock().getOrDefault(id,0);
        if(warehouse==0)return RED;
        return warehouse>=shortage?GREEN:YELLOW;
    }
    private static String stacks(long count,int limit){
        int size=Math.max(1,limit);
        long full=count/size,partial=count%size;
        return full+" stack"+(full==1?"":"s")+" + "+partial
                +" item"+(partial==1?"":"s");
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,
            int mouseX,int mouseY,float partialTick){
        int x=leftPos,y=topPos;
        g.fill(x,y,x+panelWidth,y+panelHeight,0xff111b24);
        g.fill(x+4,y+4,x+panelWidth-4,y+69,0xff263946);
        g.fill(x+9,y+76,x+SIDE-8,y+panelHeight-12,0xff283c40);
        g.fill(x+SIDE+4,y+76,x+panelWidth-9,y+panelHeight-12,0xff1e313c);
        g.fill(x+SIDE+5,y+114,x+panelWidth-10,y+panelHeight-119,0xff162932);
        // Builder Planner is a job dashboard only. Its old inventory
        // slots have been removed from the menu and cannot be used for
        // deposits; all materials, tools and scaffolding live OnSite.
        if(page==Page.MATERIAL_EDIT)renderInventoryPicker(g);
    }
    @Override protected void extractTooltip(GuiGraphicsExtractor g,int mouseX,int mouseY){
        super.extractTooltip(g,mouseX,mouseY);
        if(page==Page.MATERIAL_EDIT){
            int slot=inventoryPickerSlot(mouseX,mouseY);
            if(slot>=0){
                ItemStack actual=currentPlayerInventory().getItem(slot);
                if(!actual.isEmpty()){
                    ItemStack shown=actual.copy();
                    shown.set(DataComponents.LORE,
                            new net.minecraft.world.item.component.ItemLore(List.of(
                                    Component.literal(actual.getItem() instanceof BlockItem
                                            ?"CLICK to choose this replacement block"
                                            :"Not a placeable block"))));
                    g.setTooltipForNextFrame(font,shown,mouseX,mouseY);
                }
            }
            return;
        }
        if(page!=Page.JOB)return;
        var list=materials();
        int columns=columns(),size=pageSize(),first=scroll*columns;
        for(int i=first;i<Math.min(list.size(),first+size);i++){
            int n=i-first,px=leftPos+SIDE+22+(n%columns)*76;
            int py=topPos+139+(n/columns)*62;
            if(mouseX<px||mouseX>=px+45||mouseY<py||mouseY>=py+45)continue;
            var entry=list.get(i);
            Identifier id=Identifier.tryParse(entry.getKey());
            if(id==null||!BuiltInRegistries.ITEM.containsKey(id))break;
            ItemStack stack=new ItemStack(BuiltInRegistries.ITEM.getValue(id));
            var table=station();
            long staged=table==null?0:table.builderStagedStock()
                    .getOrDefault(entry.getKey(),0);
            long need=Math.max(0,entry.getValue()-staged);
            String warehouse=table==null||!table.builderStockChecked()?"not checked":
                    ""+table.builderWarehouseStock().getOrDefault(entry.getKey(),0);
            // Never put stock numbers into CUSTOM_NAME. That made the
            // entire order a single unreadable giant first tooltip line.
            // Item name stays vanilla; two compact lore lines carry need.
            stack.set(DataComponents.LORE,
                    new net.minecraft.world.item.component.ItemLore(List.of(
                            Component.literal("Amount Needed: "+need),
                            Component.literal(stacks(need,stack.getMaxStackSize())),
                            Component.literal("RIGHT CLICK to ignore or replace"))));
            g.setTooltipForNextFrame(font,stack,mouseX,mouseY);
            return;
        }
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g,int mouseX,int mouseY){
        var t=station();
        g.text(font,fit("BUILDER PLANNER"+(t==null||!t.hasPlacedSchematic()?"":" / "+t.placedSchematicName()
                +" / "+scopeLabel(t.builderHeightMode(),t.builderStartY())),panelWidth-32),
                16,14,0xffeff6eb,false);
        if(page==Page.DEBUG){
            g.text(font,"DIAGNOSTICS / LIVE CREW REPORT",SIDE+15,80,GREEN,false);
            var lines=debugLines();
            int visible=Math.max(1,(panelHeight-174)/11);
            debugScroll=Math.clamp(debugScroll,0,Math.max(0,lines.size()-visible));
            for(int i=debugScroll;i<Math.min(lines.size(),debugScroll+visible);i++)
                g.text(font,lines.get(i),SIDE+15,119+(i-debugScroll)*11,TEXT,false);
            g.text(font,"Scroll to read",18,85,MUTED,false);
            g.text(font,"Shift-right-click a golem",18,101,MUTED,false);
            g.text(font,"to capture its report.",18,117,MUTED,false);
            return;
        }
        g.text(font,"ACTIVE / SAVED JOBS",16,73,MUTED,false);
        g.text(font,page==Page.MATERIAL_EDIT
                ?"INVENTORY BLOCK PICKER":"BUILD SCOPE / CREW",
                18,85,TEXT,false);
        if(page==Page.MATERIAL_EDIT){
            g.text(font,"CLICK A BLOCK TO SELECT",18,98,MUTED,false);
            g.text(font,"HOTBAR",18,178,MUTED,false);
            g.text(font,"INVENTORY STACKS: "+inventoryStackCount()+"/36",
                    18,panelHeight-12,inventoryStackCount()==0?YELLOW:MUTED,false);
            g.text(font,"EDIT MATERIAL",SIDE+18,80,GREEN,false);
            g.text(font,ruleSource==null?"No material selected":
                    shorten(ruleSource,Math.max(16,(panelWidth-SIDE-35)/6)),
                    SIDE+18,96,WHITE,false);
            g.text(font,shorten("Pick a block from your inventory.",
                            Math.max(12,(panelWidth-SIDE-30)/6)),
                    SIDE+18,119,TEXT,false);
            g.text(font,"Selected replacement:",SIDE+18,133,MUTED,false);
            Identifier selected=Identifier.tryParse(ruleText);
            if(selected!=null&&BuiltInRegistries.ITEM.containsKey(selected)
                    &&BuiltInRegistries.ITEM.getValue(selected) instanceof BlockItem){
                g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(selected)),
                        SIDE+22,144);
                g.text(font,shorten(ruleText,
                                Math.max(11,(panelWidth-SIDE-85)/6)),
                        SIDE+44,149,GREEN,false);
            }else{
                g.text(font,"NONE - CLICK A BLOCK",SIDE+22,149,YELLOW,false);
            }
            g.text(font,"No items consumed.",SIDE+18,245,MUTED,false);
            if(!notice.isBlank())
                g.text(font,shorten(notice,Math.max(14,(panelWidth-SIDE-45)/6)),
                        SIDE+18,panelHeight-14,YELLOW,false);
            return;
        }
        if(page==Page.JOB&&t!=null){
            g.text(font,fit(scopeLabel(t.builderHeightMode(),t.builderStartY()),194),
                    18,187,GREEN,false);
            g.text(font,"Excluded heights are not cleared.",18,258,MUTED,false);
        }
        if(t!=null){
            g.text(font,"CREW "+t.builderWorkerIds().size()+"/"+t.crewTarget(),18,274,
                    TEXT,false);
            g.text(font,"JOB: "+(t.selectedBuilderJob()+1)+"/"+t.builderJobs().size(),
                    18,318,TEXT,false);
            g.text(font,"WAREHOUSE",18,339,MUTED,false);
            String warehouse=t.warehouse()==null?"NONE":
                    (t.builderWarehouseName().isBlank()?
                            t.warehouse().x()+", "+t.warehouse().y()+", "+t.warehouse().z():
                            t.builderWarehouseName());
            g.text(font,shorten(warehouse,32),18,354,
                    t.warehouse()==null?RED:GREEN,false);
            g.text(font,"SITE CONTAINER",18,374,MUTED,false);
            g.text(font,t.builderMaterialStorage()==null?"NOT SELECTED":
                    t.builderMaterialStorage().toShortString(),18,388,TEXT,false);
        }
        if(page==Page.RULES){
            g.text(font,"SAVED MATERIAL RULES - CLICK TO EDIT / RESET",
                    SIDE+15,80,TEXT,false);
            if(t==null||t.builderMaterialRules().isEmpty())
                g.text(font,"No substitutions or ignored materials yet.",
                        SIDE+17,151,MUTED,false);
            return;
        }
        if(page==Page.PLACEMENTS){
            g.text(font,"SELECT AN ACTIVE LITEMATICA PLACEMENT",SIDE+15,80,TEXT,false);
            g.text(font,"Imported snapshot, origin and materials are saved to this job block.",
                    SIDE+15,118,MUTED,false);
            if(choices.isEmpty())g.text(font,"No Litematica placement loaded; refresh.",
                    SIDE+15,161,YELLOW,false);
            if(!notice.isBlank())g.text(font,shorten(notice,90),
                    SIDE+15,panelHeight-12,YELLOW,false);
            return;
        }
        if(t==null)return;
        String name=t.hasPlacedSchematic()?t.placedSchematicName():"NO PLACEMENT SELECTED";
        double percentage=t.builderWorkTotal()>0
                ?100.0*t.builderWorkDone()/t.builderWorkTotal()
                :(t.phase()==com.caszgamermd.golemsplus.worker.WorkerPhase.COMPLETE
                        ?100.0:0);
        g.text(font,shorten("PLACEMENT: "+name,96),SIDE+15,80,TEXT,false);
        String info="Origin "+t.builderOrigin().toShortString()+
                " | "+t.builderWorkerIds().size()+" builders"+
                " | "+t.builderWorkDone()+"/"+t.builderWorkTotal()+" blocks"+
                " | "+String.format(java.util.Locale.ROOT,"%.1f",percentage)+"%"+
                " | "+t.phase().name();
        g.text(font,shorten(info,100),SIDE+15,113,MUTED,false);
        var rows=materials();
        int column=columns(),size=pageSize();
        scroll=Math.min(scroll,Math.max(0,(rows.size()-1)/column));
        int first=scroll*column;
        for(int i=first;i<Math.min(rows.size(),first+size);i++){
            int n=i-first,px=SIDE+22+(n%column)*76,py=139+(n/column)*62;
            var entry=rows.get(i);
            Identifier id=Identifier.tryParse(entry.getKey());
            if(id==null||!BuiltInRegistries.ITEM.containsKey(id))continue;
            Item item=BuiltInRegistries.ITEM.getValue(id);
            int shade=color(t,entry.getKey(),entry.getValue());
            g.fill(px-3,py-3,px+42,py+43,0xff344851);
            g.fill(px-2,py+39,px+41,py+41,shade);
            g.item(new ItemStack(item),px+10,py+4);
            long pending=Math.max(0,entry.getValue()
                    -t.builderStagedStock().getOrDefault(entry.getKey(),0));
            String caption=pending>=10000?""+(pending/1000)+"k":""+pending;
            g.text(font,caption,px+8,py+27,shade,false);
        }
        if(rows.isEmpty())g.text(font,t.hasPlacedSchematic()?
                "No outstanding materials, or adjust your search.":
                "Click + NEW JOB to select and import a Litematica placement.",
                SIDE+19,156,YELLOW,false);
        g.text(font,"MATERIALS "+rows.size()+" | SCROLL "+(scroll+1)+"/"+
                Math.max(1,(rows.size()+column-1)/column),SIDE+18,panelHeight-119,MUTED,false);
        g.text(font,"WHITE unchecked   GREEN enough   YELLOW partial   RED none",
                SIDE+16,panelHeight-15,TEXT,false);
        if(!notice.isBlank())g.text(font,fit(notice,panelWidth-SIDE-32),
                SIDE+16,panelHeight-128,MUTED,false);
        else if(!t.problem().isBlank())g.text(font,fit("STATUS: "+t.problem(),panelWidth-SIDE-32),
                SIDE+16,panelHeight-128,YELLOW,false);
    }
    private static String shorten(String s,int max){
        return s.length()<=max?s:s.substring(0,Math.max(0,max-1))+"…";
    }
}
