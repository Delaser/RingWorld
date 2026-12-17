package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import dev.ringworld.RingWorldMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Invoked only by the disposable factory test. Use real registered LinkBehaviours. */
final class WirelessFixture {
    private WirelessFixture() { }

    static void place(ServerLevel level, Block link) {
        for (int x : new int[]{2044, 2047, 0, 3}) {
            BlockPos p = position(x);
            level.setBlockAndUpdate(p.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(p, link.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP)
                    .setValue(RedstoneLinkBlock.RECEIVER, false));
        }
    }

    // New links start as transmitters. Change mode after their first tick so
    // Create can replace the registered behaviour, as it does on player use.
    static boolean armReceivers(ServerLevel level) {
        boolean ready = true;
        for (int x : new int[]{2047, 0}) {
            BlockPos p = position(x);
            var state = level.getBlockState(p);
            if (!state.getValue(RedstoneLinkBlock.RECEIVER)) {
                level.setBlockAndUpdate(p, state.setValue(RedstoneLinkBlock.RECEIVER, true));
                ready = false;
            }
        }
        return ready;
    }

    private static BlockPos position(int x) {
        return new BlockPos(x, 146, 72);
    }

    private static Link link(ServerLevel level, int x) {
        if (level.getBlockEntity(position(x)) instanceof RedstoneLinkBlockEntity entity) return new Link(entity);
        throw new IllegalStateException("Missing wireless link at " + x);
    }

    // Keep the optional Ponder superclass interface outside the compile graph.
    // These public calls are confined to the disposable test, never a gameplay tick.
    private record Link(Object entity) {
        void transmit(int strength) {
            try {
                entity.getClass().getMethod("transmit", int.class).invoke(entity, strength);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Wireless transmit failed", e);
            }
        }

        int getReceivedSignal() {
            try {
                return (int) entity.getClass().getMethod("getReceivedSignal").invoke(entity);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Wireless read failed", e);
            }
        }
    }

    private static LinkBehaviour behaviour(Link link) {
        try {
            return (LinkBehaviour) link.entity().getClass().getMethod("getBehaviour",
                    com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType.class)
                    .invoke(link.entity(), LinkBehaviour.TYPE);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Wireless test could not read behaviour", e);
        }
    }

    static void verify(ServerLevel level) {
        Link high = link(level, 2044), low = link(level, 3);
        Link highReceiver = link(level, 2047), lowReceiver = link(level, 0);
        // The unscoped predicate is a flat-distance negative control. A positive
        // result would let this test pass even if the periodic logic was missing.
        if (RedstoneLinkNetworkHandler.withinRange(behaviour(high),
                behaviour(lowReceiver)))
            throw new IllegalStateException("Wireless control unexpectedly in flat range");
        high.transmit(7);
        check(highReceiver, lowReceiver, 7);
        low.transmit(12);
        check(highReceiver, lowReceiver, 12);
        low.transmit(0);
        check(highReceiver, lowReceiver, 7);
        high.transmit(0);
        check(highReceiver, lowReceiver, 0);
        if (RedstoneLinkNetworkHandler.withinRange(behaviour(low),
                behaviour(highReceiver)))
            throw new IllegalStateException("Wireless range context leaked");
        RingWorldMod.LOGGER.info("[factory] wireless high+low received 7/12/7/0 flat=false");
    }

    private static void check(Link a, Link b, int expected) {
        if (a.getReceivedSignal() != expected || b.getReceivedSignal() != expected)
            throw new IllegalStateException("Wireless expected " + expected + ", got "
                    + a.getReceivedSignal() + "/" + b.getReceivedSignal());
    }
}
