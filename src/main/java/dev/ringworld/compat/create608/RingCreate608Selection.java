package dev.ringworld.compat.create608;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import com.simibubi.create.content.trains.track.BezierTrackPointLocation;

/** Read the 1.20.1 stack without creating or changing any targeting data. */
public final class RingCreate608Selection {
    private RingCreate608Selection() { }

    public static BlockPos owner(ItemStack stack) {
        var tag = stack.getTag();
        return tag == null || !tag.contains("SelectedPos", Tag.TAG_COMPOUND)
                ? null : NbtUtils.readBlockPos(tag.getCompound("SelectedPos"));
    }

    public static BezierTrackPointLocation curve(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains("Bezier", Tag.TAG_COMPOUND)) return null;
        var curve = tag.getCompound("Bezier");
        return new BezierTrackPointLocation(NbtUtils.readBlockPos(curve.getCompound("Key")), curve.getInt("Segment"));
    }
}
