package dev.ringworld.compat.create608;

import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.track.BezierConnection;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import dev.ringworld.world.RingTrackCurveNormalization;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.phys.Vec3;

/** Exact Create 6.0.8 conversion around the Create-free whole-curve model. */
public final class RingCreate608BezierCoordinates {
    private RingCreate608BezierCoordinates() { }

    public static BezierConnection normalizeDirected(
            BezierConnection source, TrackNode from, TrackNode to,
            RingTrackCompatibilitySchema schema, int expectedWinding) {
        if (source == null) return null;
        double firstX = from.getLocation().getLocation().x;
        double secondX = to.getLocation().getLocation().x;
        RingTrackCurveNormalization.Normalized normalized =
                RingTrackCurveNormalization.normalize(
                        model(source), firstX, secondX, schema.circumferenceBlocks());
        if (normalized.xWindingLaps() != expectedWinding) {
            throw new IllegalStateException(
                    "Create curve winding disagrees with its directed edge: expected "
                            + expectedWinding + ", curve=" + normalized.xWindingLaps());
        }
        return nativeCurve(normalized.curve(), source,
                canonical(owners(source).first(), schema),
                canonical(owners(source).second(), schema));
    }

    public static void validateDirected(
            BezierConnection source, double firstX, double secondX,
            RingTrackCompatibilitySchema schema, int expectedWinding) {
        RingTrackCurveNormalization.Normalized normalized =
                RingTrackCurveNormalization.normalize(
                        model(source), firstX, secondX, schema.circumferenceBlocks());
        if (normalized.xWindingLaps() != expectedWinding)
            throw new IllegalStateException("Create curve winding disagrees with its canonical owners");
        double length = source.getLength();
        if (!Double.isFinite(length) || length <= 0.0)
            throw new IllegalStateException("Create curve length is invalid");
    }

    public static Map<BlockPos, BezierConnection> normalizeServerConnections(
            BlockPos owner, Iterable<BezierConnection> sources, RingGeometry geometry) {
        BlockPos canonicalOwner = canonical(owner, geometry);
        if (!canonicalOwner.equals(owner))
            throw new IllegalStateException("server Create track BE owner is not canonical: " + owner);
        return normalizeConnections(owner, sources, geometry, false);
    }

    public static Map<BlockPos, BezierConnection> normalizeCanonicalConnections(
            BlockPos owner, Iterable<BezierConnection> sources, RingGeometry geometry) {
        return normalizeConnections(owner, sources, geometry, false);
    }

    public static Map<BlockPos, BezierConnection> normalizeClientConnections(
            BlockPos owner, Iterable<BezierConnection> sources, RingGeometry geometry) {
        return normalizeConnections(owner, sources, geometry, true);
    }

    private static Map<BlockPos, BezierConnection> normalizeConnections(
            BlockPos owner, Iterable<BezierConnection> sources,
            RingGeometry geometry, boolean presentation) {
        Map<BlockPos, BezierConnection> result = new LinkedHashMap<>();
        for (BezierConnection source : sources) {
            Owners owners = owners(source);
            BlockPos firstCanonical = canonical(owners.first(), geometry);
            BlockPos secondCanonical = canonical(owners.second(), geometry);
            if (!firstCanonical.equals(canonical(owner, geometry))) {
                throw new IllegalStateException(
                        "Create curve first owner does not match its TrackBlockEntity");
            }
            BlockPos first = presentation
                    ? image(firstCanonical, owner.getX(), geometry) : firstCanonical;
            BlockPos second = presentation
                    ? image(secondCanonical, first.getX(), geometry) : secondCanonical;
            double canonicalFirstStart = geometry.wrapX(source.getPosition(0.0).x);
            double canonicalSecondStart = geometry.wrapX(source.getPosition(1.0).x);
            double firstStartImage = geometry.nearestImageX(canonicalFirstStart, first.getX());
            double secondStartImage = geometry.nearestImageX(canonicalSecondStart, firstStartImage);
            RingTrackCurveNormalization.Normalized normalized =
                    RingTrackCurveNormalization.normalize(
                            model(source), firstStartImage, secondStartImage,
                            geometry.circumferenceBlocks());
            BezierConnection converted = nativeCurve(
                    normalized.curve(), source, first, second);
            if (!converted.getKey().equals(second))
                throw new IllegalStateException("Create curve key changed during normalization");
            BezierConnection previous = result.put(second, converted);
            if (previous != null)
                throw new IllegalStateException(
                        "Create curve connection keys collapse to one periodic image: " + second);
            requireRoundTrip(converted);
        }
        return result;
    }

    public static void requireCounterpart(
            BlockPos owner, BezierConnection forward,
            BlockPos counterpartOwner, BezierConnection reverse) {
        Owners forwardOwners = owners(forward);
        Owners reverseOwners = owners(reverse);
        if (!forwardOwners.first().equals(owner)
                || !forwardOwners.second().equals(counterpartOwner)
                || !reverseOwners.first().equals(counterpartOwner)
                || !reverseOwners.second().equals(owner)
                || !forward.secondary().equalsSansMaterial(reverse)
                || !reverse.secondary().equalsSansMaterial(forward)) {
            throw new IllegalStateException("Create curve forward/secondary pair is inconsistent");
        }
    }

    private static void requireRoundTrip(BezierConnection curve) {
        BezierConnection roundTrip = curve.secondary().secondary();
        if (!curve.equalsSansMaterial(roundTrip))
            throw new IllegalStateException("Create curve secondary round-trip is inconsistent");
    }

    private static RingTrackCurveNormalization.Curve model(BezierConnection source) {
        CompoundTag encoded = source.write(BlockPos.ZERO);
        BlockPos firstOwner = readPosition(encoded, 0);
        BlockPos secondOwner = readPosition(encoded, 1);
        Vec3 firstStart = source.getPosition(0.0);
        Vec3 secondStart = source.getPosition(1.0);
        RingTrackCurveNormalization.Point zero =
                new RingTrackCurveNormalization.Point(0.0, 0.0, 0.0);
        return new RingTrackCurveNormalization.Curve(
                point(firstStart), point(secondStart),
                point(firstOwner), point(secondOwner),
                zero, zero, zero, zero, null, null,
                source.primary, source.hasGirder, source.getMaterial().id.toString());
    }

    private static BezierConnection nativeCurve(
            RingTrackCurveNormalization.Curve normalized, BezierConnection source,
            BlockPos first, BlockPos second) {
        double shiftValue = normalized.startFirst().x() - source.getPosition(0.0).x;
        if (!Double.isFinite(shiftValue) || shiftValue != Math.rint(shiftValue)
                || shiftValue < Integer.MIN_VALUE || shiftValue > Integer.MAX_VALUE)
            throw new IllegalStateException("Create curve whole-image shift is not an integer block offset");
        int shift = (int) shiftValue;
        CompoundTag encoded = source.write(new BlockPos(-shift, 0, 0));
        ListTag positions = new ListTag();
        positions.add(position(first));
        positions.add(position(second));
        encoded.put("Positions", positions);
        return new BezierConnection(encoded, BlockPos.ZERO);
    }

    private static RingTrackCurveNormalization.Point point(Vec3 point) {
        return new RingTrackCurveNormalization.Point(point.x, point.y, point.z);
    }

    private static RingTrackCurveNormalization.Point point(BlockPos point) {
        return new RingTrackCurveNormalization.Point(point.getX(), point.getY(), point.getZ());
    }

    private static CompoundTag position(BlockPos value) {
        return NbtUtils.writeBlockPos(value);
    }

    private static BlockPos readPosition(CompoundTag source, int index) {
        ListTag positions = source.getList("Positions", CompoundTag.TAG_COMPOUND);
        if (positions.size() != 2)
            throw new IllegalStateException("Create curve must have exactly two block owners");
        return readOwner(positions.getCompound(index));
    }

    static BlockPos readOwner(CompoundTag entry) {
        CompoundTag tag = entry;
        for (String axis : new String[]{"X", "Y", "Z"})
            if (!tag.contains(axis, net.minecraft.nbt.Tag.TAG_INT))
                throw new IllegalStateException("Invalid track endpoint " + axis);
        return NbtUtils.readBlockPos(tag);
    }

    private static Owners owners(BezierConnection source) {
        CompoundTag encoded = source.write(BlockPos.ZERO);
        return new Owners(readPosition(encoded, 0), readPosition(encoded, 1));
    }

    private record Owners(BlockPos first, BlockPos second) { }

    private static BlockPos canonical(BlockPos position, RingGeometry geometry) {
        int x = geometry.wrapBlockX(position.getX());
        return x == position.getX()
                ? position : new BlockPos(x, position.getY(), position.getZ());
    }

    private static BlockPos canonical(
            BlockPos position, RingTrackCompatibilitySchema schema) {
        int x = Math.floorMod(position.getX(), schema.circumferenceBlocks());
        return x == position.getX()
                ? position : new BlockPos(x, position.getY(), position.getZ());
    }

    private static BlockPos image(
            BlockPos position, double referenceX, RingGeometry geometry) {
        double x = geometry.nearestImageX(position.getX(), referenceX);
        if (!Double.isFinite(x) || x < Integer.MIN_VALUE || x > Integer.MAX_VALUE)
            throw new IllegalStateException("Create curve presentation owner is out of range");
        int imageX = (int) x;
        return imageX == position.getX()
                ? position : new BlockPos(imageX, position.getY(), position.getZ());
    }
}
