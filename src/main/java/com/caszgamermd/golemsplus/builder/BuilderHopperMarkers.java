package com.caszgamermd.golemsplus.builder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Leave two visible sea lanterns at each reciprocal hopper clock.
 * This is a plan-only substitution, before transforms and material counts.
 * Source positions, order and number of physical jobs remain unchanged.
 */
public final class BuilderHopperMarkers {
    public static final String MARKER="minecraft:sea_lantern";
    private BuilderHopperMarkers(){}

    private enum Facing {
        NORTH(0,-1),SOUTH(0,1),WEST(-1,0),EAST(1,0);
        final int dx,dz;
        Facing(int dx,int dz){this.dx=dx;this.dz=dz;}
        Facing opposite(){return switch(this){
            case NORTH->SOUTH;case SOUTH->NORTH;
            case WEST->EAST;case EAST->WEST;
        };}
    }
    private static Facing facing(String state){
        if(state==null||!state.startsWith("minecraft:hopper[")||!state.endsWith("]"))return null;
        for(String property:state.substring("minecraft:hopper[".length(),state.length()-1).split(",")){
            if(!property.startsWith("facing="))continue;
            return switch(property.substring("facing=".length())){
                case "north"->Facing.NORTH;case "south"->Facing.SOUTH;
                case "west"->Facing.WEST;case "east"->Facing.EAST;
                default->null; // downward hoppers cannot form a reciprocal pair
            };
        }
        return null;
    }
    private record Cell(int x,int y,int z){
        static Cell of(LitematicFileReader.Block b){return new Cell(b.x(),b.y(),b.z());}
        Cell output(Facing f){return new Cell(x+f.dx,y,z+f.dz);}
    }

    /** Return original entries except for both endpoints of reciprocal,
     * adjacent, horizontal hopper pairs. No change to the input list. */
    public static List<LitematicFileReader.Block> replace(List<LitematicFileReader.Block> source){
        var hoppers=new HashMap<Cell,Facing>();
        for(var b:source){
            Facing f=facing(b.state());
            if(f!=null)hoppers.put(Cell.of(b),f);
        }
        if(hoppers.isEmpty())return source;
        var marked=new java.util.HashSet<Cell>();
        for(var e:hoppers.entrySet()){
            Cell at=e.getKey();Facing f=e.getValue();
            Cell output=at.output(f);
            if(hoppers.get(output)==f.opposite()){
                marked.add(at);marked.add(output);
            }
        }
        if(marked.isEmpty())return source;
        var result=new ArrayList<LitematicFileReader.Block>(source.size());
        for(var b:source)result.add(b.state().startsWith("minecraft:hopper[")&&marked.contains(Cell.of(b))
                ?new LitematicFileReader.Block(b.x(),b.y(),b.z(),MARKER):b);
        return List.copyOf(result);
    }
}
