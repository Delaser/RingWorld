package dev.ringworld.compat.create608;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import dev.ringworld.RingWorldMod;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Opt-in, destructive scenery fixture for a disposable 2,048 x 128 Overworld. */
final class RingCreate608Circuit {
    private RingCreate608Circuit() {}

    static void lockDay(ServerLevel level) {
        var rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());
        level.setDayTime(6000);
        level.setWeatherParameters(999999, 0, false, false);
    }

    private static void block(ServerLevel level, BlockPos p, Block material) {
        level.setBlock(p, material.defaultBlockState(), 2);
    }

    static void span(ServerLevel level, BlockPos p) {
        int x = p.getX();
        int t = Math.abs((x + 16) % 32 - 16);
        for (int z = -2; z <= 2; z++) {
            var deck = p.offset(0, -1, z);
            block(level, deck, x == 0 ? Blocks.GOLD_BLOCK
                    : Math.abs(z) == 2 ? Blocks.POLISHED_ANDESITE : Blocks.STONE_BRICKS);
            block(level, deck.below(), t <= 3 ? Blocks.DEEPSLATE_TILES : Blocks.WAXED_WEATHERED_CUT_COPPER);
            if (t <= 8 && Math.abs(z) <= 1) {
                int depth = t < 2 ? 80 : 3 + (9 - t) * (9 - t) / 5;
                for (int i = 2; i <= depth; i++) {
                    var q = deck.below(i);
                    if (level.getBlockState(q).isSolidRender(level, q)) break;
                    block(level, q, i == 16 || i == 18 ? Blocks.SMOOTH_STONE :
                            x == 0 ? Blocks.YELLOW_TERRACOTTA : Blocks.DEEPSLATE_BRICKS);
                }
            }
        }
        if (x % 32 == 0) {
            var post = p.north(2);
            block(level, post, Blocks.DEEPSLATE_BRICKS);
            for (int j = 1; j <= 3; j++) block(level, post.above(j), Blocks.IRON_BARS);
            block(level, post.above(4), Blocks.OCHRE_FROGLIGHT);
            block(level, post.above(5), Blocks.POLISHED_BLACKSTONE_SLAB);
        }
    }

    static void passingLoop(ServerLevel level, BlockState rail, int x, int y, int z) {
        BlockPos first = new BlockPos(x, y, z);
        for (int offset = 0; offset <= 120; offset++) {
            int edge = Math.min(offset, 120 - offset);
            BlockPos p = first.offset(offset, 0, -9);
            if (edge >= 20) {
                span(level, p);
                level.setBlockAndUpdate(p, rail);
            } else {
                double f = edge / 20.0;
                int center = (int)Math.round(9 * f * f * (3 - 2 * f));
                for (int k = Math.max(3, center - 3); k <= center + 3; k++) {
                    block(level, first.offset(offset,-1,-k), Blocks.STONE_BRICKS);
                    block(level, first.offset(offset,-2,-k), Blocks.WAXED_WEATHERED_CUT_COPPER);
                }
            }
        }
        connect(level, rail, first, first.offset(20,0,-9));
        connect(level, rail, first.offset(100,0,-9), first.east(120));
    }

    private static void connect(ServerLevel level, BlockState rail, BlockPos a, BlockPos b) {
        BlockState junction = rail.setValue(TrackBlock.HAS_BE, true);
        level.setBlockAndUpdate(a, junction);
        level.setBlockAndUpdate(b, junction);
        TrackBlock track = (TrackBlock) rail.getBlock();
        Vec3 east = new Vec3(1,0,0), west = new Vec3(-1,0,0), normal = new Vec3(0,1,0);
        var curve = new BezierConnection(Couple.create(a,b),
                Couple.create(track.getCurveStart(level,a,junction,east), track.getCurveStart(level,b,junction,west)),
                Couple.create(east,west), Couple.create(normal,normal), true,false,track.getMaterial());
        ((TrackBlockEntity) level.getBlockEntity(a)).addConnection(curve);
        ((TrackBlockEntity) level.getBlockEntity(b)).addConnection(curve.secondary());
    }

    static void platform(ServerLevel level, BlockPos track, int index) {
        Block accent = switch(index) {
            case 0 -> Blocks.WAXED_OXIDIZED_CUT_COPPER;
            case 1 -> Blocks.RED_TERRACOTTA;
            case 2 -> Blocks.BLUE_TERRACOTTA;
            default -> Blocks.ORANGE_TERRACOTTA;
        };
        for (int x = -56; x <= 8; x++) {
            var p = track.east(x);
            for (int z = 3; z <= 11; z++) {
                var base = p.north(z);
                block(level, base, z == 3 ? Blocks.YELLOW_TERRACOTTA : Blocks.SMOOTH_STONE);
                block(level, base.below(), Blocks.DEEPSLATE_BRICKS);
                if (x % 16 == 0 && z == 9) {
                    for (int j=2; j<80; j++) {
                        if (level.getBlockState(base.below(j)).isSolidRender(level, base.below(j))) break;
                        block(level, base.below(j), Blocks.DEEPSLATE_BRICKS);
                    }
                }
                if (x % 8 == 0 && (z == 5 || z == 10)) {
                    for (int i=1;i<=5;i++) block(level,base.above(i),Blocks.POLISHED_BLACKSTONE_WALL);
                    block(level,base.above(6),Blocks.OCHRE_FROGLIGHT);
                }
                if (z == 11) for (int i=1; i<=6; i++)
                    block(level, base.above(i), x%4 == 0 ? Blocks.STRIPPED_DARK_OAK_LOG
                            : i>=2 && i<=4 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.BRICKS);
                block(level, base.above(7), z==7||z==8 ? Blocks.GLASS : accent);
            }
            block(level,p.offset(0,6,-3),Blocks.SMOOTH_QUARTZ);
        }
        for (int x=-28;x<=-22;x++) for (int z=7;z<=12;z++) {
            BlockPos p = track.offset(x,0,-z);
            for (int i=8;i<=15;i++) block(level,p.above(i),
                    i==14 || i==9 ? Blocks.SMOOTH_QUARTZ :
                    i>=11 && i<=13 && x>-27 && x<-23 ? Blocks.OCHRE_FROGLIGHT : Blocks.BRICKS);
            block(level,p.above(16),accent);
        }
    }

    static void checkJunctions(Train train) {
        var graph = train.graph;
        int switches = 0, curves = 0;
        for (var key : graph.getNodes()) {
            var adjacent = graph.getConnectionsFrom(graph.locateNode(key));
            if (adjacent.size() >= 3) switches++;
            for (var edge : adjacent.values()) if (edge.isTurn()) curves++;
        }
        RingWorldMod.LOGGER.info("[orbit] nodes={} junctions={} directed curves={}",
                graph.getNodes().size(), switches, curves);
        if (switches < 4 || curves < 8) throw new IllegalStateException("Disconnected passing loop");
    }
}
