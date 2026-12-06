package com.caszgamermd.golemsplus.builder;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
final class EnderRelayHoverTest {
    @Test void alternateHoverRemainsUsefulAcrossNearbyLayers(){
        var target=new BlockPos(100,100,100);
        assertTrue(EnderGolemRelay.suitableHover(target.offset(8,4,-8),target));
        assertTrue(EnderGolemRelay.suitableHover(target,target.above(2)));
        assertFalse(EnderGolemRelay.suitableHover(target,target.above(3)));
        assertFalse(EnderGolemRelay.suitableHover(target,target.below(7)));
        assertFalse(EnderGolemRelay.suitableHover(target.east(9),target));
        assertEquals(2,EnderGolemRelay.MAX_ROUTE_PROBES);
    }
}
