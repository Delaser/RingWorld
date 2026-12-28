package dev.ringworld.client.chart;

import dev.ringworld.world.RingChartShift;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.decoration.painting.Painting;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChartAttachmentTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

    @Test void delayedVariantKeepsTheOriginalAnchorOffsetFromTheProjectedCentre() {
        var anchor = new BlockPos(2047, 75, 4);
        // For a two-block-wide painting the centre may be over the next block.
        var spawn = RingChartShift.forSpawn(RING, 2048, 4.03125, 1, 4);
        anchor = ChartParticipant.shiftAnchor(anchor, spawn);
        assertEquals(new BlockPos(-1, 75, 4), anchor);
        assertEquals(2048 + spawn.dx(), anchor.getX() + 1);
    }

    @Test void torusCornerAndSubsequentRebaseTranslateTheAnchorOncePerAxis() {
        var anchor = new BlockPos(2047, 75, 1023);
        var torus = RING.netherTorus();
        int lap = 34 * 2048;
        var spawn = RingChartShift.forSpawn(torus, 2047.5, 1023.5, lap + 1, -lap - 1);
        anchor = ChartParticipant.shiftAnchor(anchor, spawn);
        assertEquals(new BlockPos(lap - 1, 75, -lap - 1), anchor);
        anchor = ChartParticipant.shiftAnchor(anchor, RingChartShift.plan(torus, lap + 1, -lap - 1, 17));
        assertEquals(new BlockPos(-1, 75, -1), anchor);
    }

    @Test void attachmentVariantsInheritTheSameAnchor() throws ReflectiveOperationException {
        assertEquals(BlockPos.class, BlockAttachedEntity.class.getDeclaredField("pos").getType());
        for (Class<?> type : new Class<?>[]{Painting.class, ItemFrame.class, GlowItemFrame.class,
                LeashFenceKnotEntity.class}) {
            assertTrue(BlockAttachedEntity.class.isAssignableFrom(type), type.getName());
        }
    }
}
