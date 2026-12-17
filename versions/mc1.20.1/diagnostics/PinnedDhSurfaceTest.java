package dev.ringworld.client.compat;

import com.google.gson.JsonParser;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class PinnedDhSurfaceTest {
    @BeforeAll static void bootstrap() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Standalone bootstrap creates the registries. A game normally binds tags during data reload.
        var water = new ArrayList<Holder<Fluid>>();
        try (var stream = PinnedDhSurfaceTest.class.getResourceAsStream("/data/minecraft/tags/fluids/water.json")) {
            assertNotNull(stream);
            var values = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("values");
            for (var value : values) {
                var key = ResourceKey.create(Registries.FLUID, new ResourceLocation(value.getAsString()));
                water.add(BuiltInRegistries.FLUID.getHolderOrThrow(key));
            }
        }
        BuiltInRegistries.FLUID.bindTags(Map.of(FluidTags.WATER, water));
    }

    private static DhApiTerrainDataPoint span(BlockState state, int bottom, int top, int light) {
        var wrapper = (IDhApiBlockStateWrapper) Proxy.newProxyInstance(PinnedDhSurfaceTest.class.getClassLoader(),
                new Class<?>[]{IDhApiBlockStateWrapper.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWrappedMcObject" -> state;
                    case "isAir" -> state.isAir();
                    default -> throw new AssertionError(method);
                });
        return DhApiTerrainDataPoint.create((byte)0, light, 15, bottom, top, wrapper, null);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 4, 8, 16})
    void samplesTheGlobalCellCentresAcrossBothHalfChunkRims(int step) {
        var geometry = new RingGeometry(144, 2048);
        var atlas = new RingTerrainAtlas(geometry, 7, step);
        var water = span(Blocks.WATER.defaultBlockState(), 62, 64, 3);
        var air = span(Blocks.AIR.defaultBlockState(), 64, 80, 15);
        var stone = span(Blocks.STONE.defaultBlockState(), 40, 62, 0);
        for (int cz = geometry.minChunkZ(); cz <= geometry.maxChunkZ(); cz++) {
            var data = new DhApiTerrainDataPoint[16][16][];
            for (int x = step / 2; x < 16; x += step) {
                for (int bz = geometry.minWidthZ() + step / 2; bz <= geometry.maxWidthZ(); bz += step) {
                    if ((bz >> 4) == cz) data[x][bz & 15] = new DhApiTerrainDataPoint[]{air, water, stone};
                }
            }
            assertTrue(DhSurfaceReader.readChunk(atlas, 0, cz, data));
        }
        assertEquals(16 / step * (144 / step), atlas.presentCount());
        for (int row = 0; row < atlas.rows(); row++) {
            assertEquals(64, atlas.cellHeight(0, row));
            assertEquals(3, atlas.cellBlockLight(0, row));
            assertEquals(15, atlas.cellWaterCoverage(0, row));
        }
    }

    @Test
    void retriesSparseColumnsUntilTheSurfaceExists() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 3, 16);
        var data = new DhApiTerrainDataPoint[16][16][];
        assertFalse(DhSurfaceReader.readChunk(atlas, 0, 0, data));
        data[8][8] = new DhApiTerrainDataPoint[]{span(Blocks.AIR.defaultBlockState(), -64, 320, 15)};
        assertFalse(DhSurfaceReader.readChunk(atlas, 0, 0, data));
        assertEquals(0, atlas.presentCount());
        data[8][8][0] = span(Blocks.STONE.defaultBlockState(), -64, -40, 0);
        assertTrue(DhSurfaceReader.readChunk(atlas, 0, 0, data));
        assertEquals(-40, atlas.cellHeight(0, 4));
    }
}
