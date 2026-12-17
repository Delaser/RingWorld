package dev.ringworld.compat.create608;

import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.content.kinetics.belt.transport.BeltInventory;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.multiplayer.ClientLevel;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import dev.ringworld.RingWorldMod;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Opt-in test in a disposable small world, before the passenger timetable. */
final class RingCreate608FactoryFixture {
    private static final int Y = 140;

    static void place(ServerLevel level) {
        if (RingWorldServer.geometryFor(level).circumferenceBlocks()!=2048 ||
                !level.getServer().getWorldData().getLevelName().contains("Optional Visual Smoke"))
            throw new IllegalStateException("Expected disposable small fixture");
        var player = level.players().get(0);
        player.setGameMode(GameType.CREATIVE);
        level.setDayTime(6000L);
        level.setWeatherParameters(0, 0, false, false);
        WirelessFixture.place(level, BuiltInRegistries.BLOCK.get(id("redstone_link")));
        for (int first : new int[]{24,2047}) {
            int z = 26;
            for (int dx=0;dx<2;dx++) for (int dy=0;dy<2;dy++) for (int dz=0;dz<2;dz++) {
                BlockPos p=pos(level,first+dx,Y+dy,z+dz);
                level.getChunkAt(p);
                level.setBlockAndUpdate(p,BuiltInRegistries.BLOCK.get(id("fluid_tank")).defaultBlockState());
            }
            var owner = level.getBlockEntity(pos(level,first,Y,z));
            form((BlockEntity & IMultiBlockEntityContainer)owner);
            var tank = (IMultiBlockEntityContainer)owner;
            RingWorldMod.LOGGER.info("[factory] tank x={} width={} height={}",first,tank.getWidth(),tank.getHeight());
        }
        for (int z=16;z<=20;z+=2) {
            var start=pos(level,z==16?22:z==18?-3:1,Y,z);
            var end=pos(level,z==16?26:z==18?1:-3,Y,z);
            var shaft=BuiltInRegistries.BLOCK.get(id("shaft")).defaultBlockState()
                    .setValue(BlockStateProperties.AXIS,Direction.Axis.Z);
            level.setBlockAndUpdate(start,shaft);
            level.setBlockAndUpdate(end,shaft);
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(id("belt_connector")));
            if (!(stack.getItem() instanceof BeltConnectorItem)) throw new IllegalStateException("Missing connector");
            player.getInventory().setItem(player.getInventory().selected,stack);
            boolean valid = BeltConnectorItem.canConnect(level,start,end);
            for (BlockPos p : new BlockPos[]{start,end}) {
                var hit=new BlockHitResult(Vec3.atCenterOf(p),Direction.UP,p,false);
                var result=stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
                RingWorldMod.LOGGER.info("[factory] belt z={} valid={} selected={} result={}",z,valid,p,result);
            }
        }
    }

    private static <T extends BlockEntity & IMultiBlockEntityContainer> void form(T part) {
        ConnectivityHandler.formMulti(part);
    }

    static void verify(ServerLevel level) {
        for (int z=16;z<=20;z+=2) {
            BlockPos controller=null;
            for (int dx=0;dx<5;dx++) {
                BlockPos p=pos(level,(z==16?22:-3)+dx,Y,z);
                BlockEntity part=level.getBlockEntity(p);
                if (part==null || !part.getBlockState().is(BuiltInRegistries.BLOCK.get(id("belt"))))
                    throw new IllegalStateException("Belt gap " + p);
                var data=part.saveWithFullMetadata();
                var owner=data.getBoolean("IsController") ? p : NbtUtils.readBlockPos(data.getCompound("Controller"));
                if (owner.getX()<0 || owner.getX()>=2048 || owner.getZ()!=z ||
                        (controller!=null && !controller.equals(owner))) throw new IllegalStateException("Belt owner " + owner + " at " + p);
                controller=owner;
            }
            RingWorldMod.LOGGER.info("[factory] belt verified z={} owner={} segments=5",z,controller);
        }
        for (int x : new int[]{24,2047}) {
            BlockPos origin=pos(level,x,Y,26);
            for (int i=0;i<8;i++) {
                BlockPos p=pos(level,x+(i&1),Y+((i>>1)&1),26+(i>>2));
                var part=level.getBlockEntity(p);
                if (!(part instanceof IMultiBlockEntityContainer tank) || !origin.equals(tank.getController()))
                    throw new IllegalStateException("Tank owner at " + p);
                if (p.equals(origin)) {
                    if (tank.getWidth()!=2 || tank.getHeight()!=2) throw new IllegalStateException("Tank dimensions");
                } else if (!origin.equals(NbtUtils.readBlockPos(part.saveWithFullMetadata().getCompound("Controller"))))
                    throw new IllegalStateException("Stored tank controller at " + p);
            }
            RingWorldMod.LOGGER.info("[factory] tank verified controller={} members=8",origin);
        }
    }

    private static BeltInventory inventory(ServerLevel level,int z) {
        BlockEntity belt=level.getBlockEntity(pos(level,z==18?-3:1,Y,z));
        try {
            return (BeltInventory)belt.getClass().getMethod("getInventory").invoke(belt);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot inspect belt inventory",e);
        }
    }

    static void power(ServerLevel level) {
        WirelessFixture.armReceivers(level);
        for (int z : new int[]{18,20}) {
            BlockPos motor = pos(level,z==18?-3:1,Y,19);
            var state=BuiltInRegistries.BLOCK.get(id("creative_motor")).defaultBlockState()
                    .setValue(BlockStateProperties.FACING,z==18?Direction.NORTH:Direction.SOUTH);
            level.setBlockAndUpdate(motor,state);
            var parcel=new TransportedItemStack(new ItemStack(Items.DIAMOND,3));
            parcel.beltPosition=parcel.prevBeltPosition=0.5F;
            inventory(level,z).addItem(parcel);
        }
    }

    static int transferred(ServerLevel level, int done) {
        // Force a real save before either stack crosses. The subsequent ordinary
        // close must advance both inventory records without test-side dirty flags.
        if (done == 0) {
            for (var item : inventory(level, 18).getTransportedItems()) {
                if (item.beltPosition >= 1.0F && item.beltPosition < 2.0F) {
                    WirelessFixture.verify(level);
                    level.getServer().saveEverything(false, true, false);
                    RingWorldMod.LOGGER.info("[factory] mid-transfer save at {}", item.beltPosition);
                    done |= 4;
                    break;
                }
            }
        }
        for (int z : new int[]{18,20}) {
            int bit = z==18?1:2;
            if ((done & bit)!=0) continue;
            for (var item:inventory(level,z).getTransportedItems()) {
                if (!item.stack.is(Items.DIAMOND) || item.stack.getCount()!=3) continue;
                if (item.beltPosition >= (z==18?3.1F:2.1F)) {
                    RingWorldMod.LOGGER.info("[factory] crossed z={} count={} position={}",z,item.stack.getCount(),item.beltPosition);
                    done |= bit;
                }
            }
        }
        return done;
    }

    static void clientCheck(ClientLevel level, int reference) {
        for (int z : new int[]{18,20,26}) {
            int observer = reference < 1024 ? 0 : 2048;
            int x = observer+(z==20?-1:0);
            BlockEntity part=level.getBlockEntity(new BlockPos(x,Y,z));
            if (part==null) throw new IllegalStateException("Missing client part at x="+x+" z="+z);
            try {
                BlockPos controller=(BlockPos)part.getClass().getMethod("getController").invoke(part);
                var encoded=NbtUtils.readBlockPos(part.saveWithFullMetadata().getCompound("Controller"));
                int dx = z==18?-3:z==20?1:-1;
                int expected = dx<0?2048+dx:dx;
                RingWorldMod.LOGGER.info("[factory] client owner={} controller={} encoded={}",part.getBlockPos(),controller,encoded);
                if (controller.getX()!=observer+dx || encoded.getX()!=expected)
                    throw new IllegalStateException("Wrong controller chart for z="+z);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Missing controller accessor", e);
            }
        }
    }

    private static BlockPos pos(ServerLevel level,int x,int y,int z) {
        return new BlockPos(RingWorldServer.geometryFor(level).wrapBlockX(x),y,z);
    }

    private static ResourceLocation id(String key) { return new ResourceLocation("create",key); }
}
