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

/** Opt-in, destructive scenery fixture for a disposable Small or Medium Overworld. */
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

    // Surveyed offsets along the two coves and the western sand bar on the small course.
    // End tangents are parallel to the adjoining rails. No curve crosses the chart boundary.
    static final boolean MEDIUM = Boolean.getBoolean("ringworld.trainCircuit")
            && Boolean.getBoolean("ringworld.mediumCircuit");
    static final int LENGTH = MEDIUM ? RingMediumRoute.LENGTH : 2048;
    private static volatile int[][] SHORE = {
            {296, -6}, {604, -12}, {750, -4}, {796, 4}, {858, 12},
            {946, 4}, {1000, -4}, {1064, -12}, {1756, -19}, {1856, -12}
    };
    private static final int RUN = RingMediumRoute.RUN;
    private static volatile double[] heights;

    // Plan from the finished unmodified Atlas. Keep the train at the waterline and
    // ease the camera up ahead of a hillside, including across X=0.
    private static void survey(ServerLevel level) {
        var atlas = dev.ringworld.server.RingAtlasPregenerationService.atlas(level);
        if (!atlas.isComplete() || atlas.columns() != LENGTH || atlas.rows() != 256)
            throw new IllegalStateException("Expected full resolution Medium Atlas");
        SHORE = RingMediumRoute.survey((x,z) -> atlas.cellHeight(x,z+128),
                (x,z) -> atlas.cellWaterCoverage(x,z+128));
        RingWorldMod.LOGGER.info("[orbit] Medium shoreline turns={}", java.util.Arrays.deepToString(SHORE));
        double[] requirements = new double[LENGTH];
        for (int x=0; x<LENGTH; x++) {
            double theta = Math.toRadians(RingMediumRoute.angle(x));
            double center = x - 25;
            double z = shoreZ(center);
            double high = RingMediumRoute.elevation(x);
            for (int d=7; d<=46; d++) {
                int px = (int)Math.round(center + d*Math.sin(theta));
                int pz = (int)Math.round(z - d*Math.cos(theta));
                int offset = (int)Math.round(pz - shoreZ(px));
                if (Math.abs(offset) <= 3) continue;
                int top = atlas.cellHeight(px,pz+128);
                high = Math.max(high, 3 + (top+3-69) * 43.0/d);
            }
            requirements[x] = Math.min(92,high);
        }
        double[] envelope = new double[LENGTH];
        for (int x=0;x<LENGTH;x++) for (int dx=-192;dx<=192;dx++)
            envelope[x] = Math.max(envelope[x],
                    requirements[Math.floorMod(x+dx,LENGTH)] - Math.abs(dx)*.45);
        double[] smooth = new double[LENGTH];
        for (int x=0;x<LENGTH;x++) for (int dx=-16;dx<=16;dx++)
            smooth[x] += (envelope[Math.floorMod(x+dx,LENGTH)] + 2.5)/33;
        heights=smooth;
    }

    static double cameraHeight(double x) {
        int base = (int)Math.floor(x);
        return net.minecraft.util.Mth.lerp(x-base, heights[Math.floorMod(base,LENGTH)],
                heights[Math.floorMod(base+1,LENGTH)]);
    }


    static double shoreZ(double x) {
        x -= LENGTH * Math.floor(x / LENGTH);
        double z = -12;
        for (int[] bend : SHORE) {
            if (x <= bend[0]) break;
            double t = Math.min(1, (x - bend[0]) / RUN);
            z += (bend[1] - z) * t * t * (3 - 2 * t);
        }
        return z;
    }

    static void observeCurve(net.minecraft.world.level.Level level, double front, int y) {
        for (int[] bend : SHORE) {
            double dx = Math.IEEEremainder(bend[0] - front, LENGTH);
            if (Math.abs(dx) > 60) continue;
            BlockPos p = new BlockPos((int)Math.round(front + dx), y, (int)shoreZ(bend[0]));
            var entity = level.getBlockEntity(p);
            if (entity instanceof TrackBlockEntity track) {
                RingWorldMod.LOGGER.info("[curve] active={} owner={} connections={} primary={}",
                        RingCreate608ClientLevelIdentity.owns(level), track.getBlockPos(),
                        track.getConnections().keySet(), track.getConnections().values().stream()
                                .filter(BezierConnection::isPrimary).count());
            } else RingWorldMod.LOGGER.info("[curve] missing {} state={}",p,level.getBlockState(p));
        }
    }

    static void shoreline(ServerLevel level, BlockState rail, int y) {
        if (MEDIUM) survey(level);
        for (int x = 0; x < LENGTH; x++) {
            BlockPos p = new BlockPos(x, y, (int) Math.round(shoreZ(x)));
            boolean curve = false;
            for (int[] bend : SHORE) {
                if (bend[0] < x && x < bend[0] + RUN) curve = true;
            }
            // Cut the right of way only. Leave the water, slopes and woods beside it intact.
            clear(level, p, -4, 4);
            span(level, p, !curve);
            if (!curve) level.setBlockAndUpdate(p, rail);
        }
        for (int[] bend : SHORE) {
            int x = bend[0];
            connect(level, rail, new BlockPos(x, y, (int) shoreZ(x)),
                    new BlockPos(x + RUN, y, bend[1]));
        }
        if (MEDIUM) {
            for (int start=656;start<LENGTH;start+=RingMediumRoute.LEG)
                passingLoop(level,rail,start,y,(int)shoreZ(start));
        } else for (int start : new int[]{392, 1416}) {
            passingLoop(level, rail, start, y, (int) shoreZ(start));
        }
    }

    private static void clear(ServerLevel level, BlockPos center, int low, int high) {
        for (int offset = low; offset <= high; offset++) {
            BlockPos p = center.south(offset);
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                    p.getX(), p.getZ());
            for (int y = top - 1; y >= p.getY(); y--)
                block(level, p.atY(y), Blocks.AIR);
        }
    }

    private static void span(ServerLevel level, BlockPos p, boolean lamps) {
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
        if (lamps && x % 32 == 0) {
            // The outside two columns are inside the assembly glue box up to roof height.
            // Recess both lights below the train, including in the assembly yard.
            block(level, p.north(2).below(), Blocks.OCHRE_FROGLIGHT);
            block(level, p.south(2).below(), Blocks.OCHRE_FROGLIGHT);
        }
    }

    static void passingLoop(ServerLevel level, BlockState rail, int x, int y, int z) {
        BlockPos first = new BlockPos(x, y, z);
        for (int offset = 0; offset <= 120; offset++) {
            int edge = Math.min(offset, 120 - offset);
            BlockPos p = first.offset(offset, 0, -9);
            if (edge >= 20) {
                clear(level, p, -3, 3);
                span(level, p, false);
                level.setBlockAndUpdate(p, rail);
            } else {
                double f = edge / 20.0;
                int center = (int)Math.round(9 * f * f * (3 - 2 * f));
                clear(level, first.offset(offset,0,-center), -3, Math.min(3,center-3));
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
            int side = index == 2 ? -1 : 1;
            clear(level, p, side == 1 ? -12 : 3, side == 1 ? -3 : 12);
            for (int z = 3; z <= 11; z++) {
                var base = p.north(z * side);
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
            block(level,p.offset(0,6,-3 * side),Blocks.SMOOTH_QUARTZ);
        }
        for (int x=-28;x<=-22;x++) for (int z=7;z<=12;z++) {
            BlockPos p = track.offset(x,0,index == 2 ? z : -z);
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
        int expected = MEDIUM ? 16 : 4;
        if (switches < expected || curves < 2 * (expected + SHORE.length)) throw new IllegalStateException("Disconnected passing loop");
    }
}
