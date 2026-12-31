package dev.ringworld.net;

import dev.ringworld.world.RingAtlasResume;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingTerrainNoiseMapping;
import dev.ringworld.world.RingTerrainPreview;
import dev.ringworld.world.RingTerrainPreviewStage;
import dev.ringworld.world.RingWallStyle;
import dev.ringworld.world.RingWorldSettings;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RingProtocolCodecTest {
    @Test
    void resumeOfferAndReplyUseBoundedArraysAndKeepTheFinalEmptyMarker() {
        var offer = new byte[RingAtlasResume.MAX_OFFER];
        offer[0] = 1;
        offer[8] = -1;
        var request = new RingAtlasResumePayload(Long.MIN_VALUE, 1, 32768, 512, offer);
        var requestCodec = RingAtlasResumePayload.CODEC;
        var wire = encode(requestCodec, request);
        var decoded = decode(requestCodec, wire);
        assertEquals(Long.MIN_VALUE, decoded.worldHash());
        assertEquals(1, decoded.sampleStep());
        assertEquals(32768, decoded.columns());
        assertEquals(512, decoded.rows());
        assertArrayEquals(offer, decoded.offer());
        assertTruncatedRejected(requestCodec, request);

        var resultCodec = RingAtlasResumeResult.CODEC;
        for (int length : new int[]{0, RingAtlasResume.MAX_GROUPS}) {
            byte[] groups = new byte[length];
            if (length > 0) groups[length - 1] = 1;
            var reply = new RingAtlasResumeResult(Long.MIN_VALUE, Long.MAX_VALUE, -17L, groups);
            var received = decode(resultCodec, encode(resultCodec, reply));
            assertEquals(Long.MIN_VALUE, received.worldHash());
            assertEquals(Long.MAX_VALUE, received.revision());
            assertEquals(-17L, received.contentFingerprint());
            assertArrayEquals(groups, received.groups());
            assertTruncatedRejected(resultCodec, reply);
        }
    }

    @Test
    void resumeOfferAndReplyRejectExcessLengthsBeforeInstallation() {
        var fields = buffer();
        try {
            fields.writeLong(1L);
            fields.writeVarInt(1);
            fields.writeVarInt(32768);
            fields.writeVarInt(512);
            fields.writeByteArray(new byte[RingAtlasResume.MAX_OFFER + 1]);
            assertThrows(RuntimeException.class, () -> RingAtlasResumePayload.CODEC.decode(fields));
            fields.clear();
            fields.writeLong(1L);
            fields.writeVarLong(2L);
            fields.writeLong(3L);
            fields.writeByteArray(new byte[RingAtlasResume.MAX_GROUPS + 1]);
            assertThrows(RuntimeException.class, () -> RingAtlasResumeResult.CODEC.decode(fields));
        } finally {
            fields.release();
        }
    }

    @Test
    void settingsV7RoundTripsInTheDocumentedFieldOrder() {
        RingWallStyle wall = RingWallStyle.custom(
                9, RingWallStyle.Palette.INDUSTRIAL, RingWallStyle.Pattern.HYBRID, 35);
        RingSkyProfile sky = new RingSkyProfile(
                RingSkyProfile.Backdrop.NIGHT, RingSkyProfile.LightSource.LARGE,
                RingSkyProfile.FORMAT_VERSION);
        RingWorldSettings settings = new RingWorldSettings(
                640, 4_096, 0x1020304050607080L, 192, (int) RingGeometry.SURFACE_Y,
                RingTerrainNoiseMapping.CURRENT, wall,
                dev.ringworld.world.RingWorldGenerationSettings.DEFAULT
                        .withAtlasFidelity(dev.ringworld.world.RingAtlasFidelity.HIGH)
                        .withLayout(dev.ringworld.world.RingWorldLayout.ARCHIPELAGO)
                        .withContinuousRiver(true).withMoreStructures(true),
                RingWorldSettings.FORMAT_VERSION);
        RingSettingsPayload payload = RingSettingsHandshake.payloadFor(settings, sky);

        byte[] encoded = encode(RingSettingsPayload.CODEC, payload);
        RegistryFriendlyByteBuf fields = wrapped(encoded);
        try {
            assertEquals(payload.width(), fields.readVarInt());
            assertEquals(payload.circumference(), fields.readVarInt());
            assertEquals(payload.seed(), fields.readLong());
            assertEquals(payload.wallHeight(), fields.readVarInt());
            assertEquals(payload.surfaceReferenceY(), fields.readVarInt());
            assertEquals(payload.terrainNoiseMapping(), fields.readVarInt());
            assertEquals(wall.thicknessBlocks(), fields.readVarInt());
            assertEquals(wall.palette().id(), fields.readVarInt());
            assertEquals(wall.pattern().id(), fields.readVarInt());
            assertEquals(wall.decayPercent(), fields.readVarInt());
            assertEquals(wall.formatVersion(), fields.readVarInt());
            assertEquals(sky.backdrop().id(), fields.readVarInt());
            assertEquals(sky.lightSource().id(), fields.readVarInt());
            assertEquals(sky.formatVersion(), fields.readVarInt());
            assertEquals(payload.generationSettings().atlasFidelity().id(), fields.readVarInt());
            assertEquals(payload.generationSettings().layout().id(), fields.readVarInt());
            assertEquals(payload.generationSettings().continuousRiver(), fields.readBoolean());
            assertEquals(payload.generationSettings().moreStructures(), fields.readBoolean());
            assertEquals(payload.generationSettings().formatVersion(), fields.readVarInt());
            assertEquals(payload.formatVersion(), fields.readVarInt());
            assertEquals(payload.fingerprint(), fields.readLong());
            assertEquals(0, fields.readableBytes());
        } finally {
            fields.release();
        }

        RingSettingsPayload decoded = decode(RingSettingsPayload.CODEC, encoded);
        assertEquals(payload, decoded);
        assertTruncatedRejected(RingSettingsPayload.CODEC, payload);
    }

    @Test
    void settingsV7RejectsInvalidNestedAndGeometryValues() {
        RingSkyProfile sky = RingSkyProfile.DEFAULT;
        assertThrows(IllegalArgumentException.class, () -> new RingSettingsPayload(
                64, 2_048, 1L, 160, (int) RingGeometry.SURFACE_Y,
                RingTerrainNoiseMapping.CURRENT, RingWallStyle.LEGACY, sky,
                RingWorldSettings.FORMAT_VERSION, 1L));

        RegistryFriendlyByteBuf unknownPalette = buffer();
        try {
            unknownPalette.writeVarInt(256);
            unknownPalette.writeVarInt(2_048);
            unknownPalette.writeLong(1L);
            unknownPalette.writeVarInt(160);
            unknownPalette.writeVarInt((int) RingGeometry.SURFACE_Y);
            unknownPalette.writeVarInt(RingTerrainNoiseMapping.CURRENT);
            unknownPalette.writeVarInt(5);
            unknownPalette.writeVarInt(99);
            assertThrows(IllegalArgumentException.class,
                    () -> RingSettingsPayload.CODEC.decode(unknownPalette));
        } finally {
            unknownPalette.release();
        }
    }

    @Test
    void skyProfileV1RoundTripsAndRejectsUnknownValues() {
        RingSkyProfile profile = new RingSkyProfile(
                RingSkyProfile.Backdrop.VOID, RingSkyProfile.LightSource.NONE,
                RingSkyProfile.FORMAT_VERSION);
        RingSkyProfilePayload payload = RingSkyProfilePayload.from(profile);
        byte[] encoded = encode(RingSkyProfilePayload.CODEC, payload);

        RegistryFriendlyByteBuf fields = wrapped(encoded);
        try {
            assertEquals(profile.backdrop().id(), fields.readVarInt());
            assertEquals(profile.lightSource().id(), fields.readVarInt());
            assertEquals(profile.formatVersion(), fields.readVarInt());
            assertEquals(0, fields.readableBytes());
        } finally {
            fields.release();
        }
        assertEquals(payload, decode(RingSkyProfilePayload.CODEC, encoded));
        assertEquals(profile, payload.profile());
        assertThrows(IllegalArgumentException.class,
                () -> new RingSkyProfilePayload(99, 0, RingSkyProfile.FORMAT_VERSION));
        assertThrows(IllegalArgumentException.class,
                () -> new RingSkyProfilePayload(0, 99, RingSkyProfile.FORMAT_VERSION));
        assertThrows(IllegalArgumentException.class,
                () -> new RingSkyProfilePayload(0, 0, 99));
        assertTruncatedRejected(RingSkyProfilePayload.CODEC, payload);
    }

    @Test
    void terrainPreviewV2ValidatesStageBodyHashAndCompressedLimit() throws Exception {
        long worldHash = 0x1122334455667788L;
        RingTerrainPreview preview = new RingTerrainPreview(
                worldHash, 4, 1,
                new int[] {0x102030, 0x405060, 0x708090, 0xA0B0C0},
                new short[] {48, 64, 72, 96});
        RingTerrainPreviewPayload payload = new RingTerrainPreviewPayload(
                worldHash, RingTerrainPreviewStage.HIGH.wireValue(), preview.encode());
        byte[] encoded = encode(RingTerrainPreviewPayload.CODEC, payload);

        RegistryFriendlyByteBuf fields = wrapped(encoded);
        try {
            assertEquals(worldHash, fields.readLong());
            assertEquals(RingTerrainPreviewStage.HIGH.wireValue(), fields.readVarInt());
            assertArrayEquals(payload.data(),
                    fields.readByteArray(RingTerrainPreview.MAX_COMPRESSED_BYTES));
            assertEquals(0, fields.readableBytes());
        } finally {
            fields.release();
        }

        RingTerrainPreviewPayload decoded = decode(RingTerrainPreviewPayload.CODEC, encoded);
        assertEquals(payload.worldHash(), decoded.worldHash());
        assertEquals(payload.stage(), decoded.stage());
        assertArrayEquals(payload.data(), decoded.data());
        assertThrows(IllegalArgumentException.class,
                () -> new RingTerrainPreviewPayload(worldHash, 99, payload.data()));
        assertThrows(IllegalArgumentException.class,
                () -> new RingTerrainPreviewPayload(worldHash ^ 1L, payload.stage(), payload.data()));
        assertThrows(IllegalArgumentException.class,
                () -> new RingTerrainPreviewPayload(worldHash, payload.stage(), new byte[] {1}));

        RegistryFriendlyByteBuf oversized = buffer();
        try {
            oversized.writeLong(worldHash);
            oversized.writeVarInt(RingTerrainPreviewStage.CURRENT.wireValue());
            oversized.writeVarInt(RingTerrainPreview.MAX_COMPRESSED_BYTES + 1);
            assertThrows(RuntimeException.class,
                    () -> RingTerrainPreviewPayload.CODEC.decode(oversized));
        } finally {
            oversized.release();
        }
        assertTruncatedRejected(RingTerrainPreviewPayload.CODEC, payload);
    }

    @Test
    void previewStageAndSettingsAckWireIdentitiesStayStable() {
        assertEquals(0, RingTerrainPreviewStage.CURRENT.wireValue());
        assertEquals(1, RingTerrainPreviewStage.HIGH.wireValue());
        assertEquals(2, RingTerrainPreviewStage.VERY_HIGH.wireValue());
        assertEquals(3, RingTerrainPreviewStage.ULTRA.wireValue());
        assertThrows(IllegalArgumentException.class,
                () -> RingTerrainPreviewStage.fromWireValue(4));

        RingSettingsAckPayload acknowledgement = new RingSettingsAckPayload(4, 0x0102030405060708L);
        byte[] encoded = encode(RingSettingsAckPayload.CODEC, acknowledgement);
        RegistryFriendlyByteBuf fields = wrapped(encoded);
        try {
            assertEquals(4, fields.readVarInt());
            assertEquals(0x0102030405060708L, fields.readLong());
            assertEquals(0, fields.readableBytes());
        } finally {
            fields.release();
        }
        assertEquals(acknowledgement, decode(RingSettingsAckPayload.CODEC, encoded));
        assertTruncatedRejected(RingSettingsAckPayload.CODEC, acknowledgement);
    }

    @Test
    void buildingPolicyCarriesExactLayoutPermissionAndEnabledBits() {
        assertEquals("ringworld:building_settings_v1", RingBuildingSettingsPayload.ID.id().toString());
        for (boolean enabled : new boolean[]{true, false}) {
            for (boolean canControl : new boolean[]{true, false}) {
                var payload = new RingBuildingSettingsPayload(Long.MIN_VALUE, enabled, canControl);
                byte[] bytes = encode(RingBuildingSettingsPayload.CODEC, payload);
                assertEquals(10, bytes.length);
                assertEquals(payload, decode(RingBuildingSettingsPayload.CODEC, bytes));
                assertTruncatedRejected(RingBuildingSettingsPayload.CODEC, payload);
            }
        }
    }

    @Test
    void buildingControlCarriesOnlyTheRequestedPolicyAndLayoutIdentity() {
        assertEquals("ringworld:building_control_v1", RingBuildingControlPayload.ID.id().toString());
        for (boolean enabled : new boolean[]{true, false}) {
            var payload = new RingBuildingControlPayload(Long.MAX_VALUE, enabled);
            byte[] bytes = encode(RingBuildingControlPayload.CODEC, payload);
            assertEquals(9, bytes.length);
            assertEquals(payload, decode(RingBuildingControlPayload.CODEC, bytes));
            assertTruncatedRejected(RingBuildingControlPayload.CODEC, payload);
        }
    }

    @Test
    void atlasMetadataBindsContentWithAnIndependentByteVector() {
        var payload = new RingTerrainAtlasMetadataPayload(0x0102030405060708L, 1, 2048, 128,
                16, 262144, true, 42, 0xFEDCBA9876543210L);
        byte[] bytes = encode(RingTerrainAtlasMetadataPayload.CODEC, payload);
        assertArrayEquals(java.util.HexFormat.of().parseHex(
                "0102030405060708018010800110808010012afedcba9876543210"), bytes);
        assertEquals(payload, decode(RingTerrainAtlasMetadataPayload.CODEC, bytes));
        assertTruncatedRejected(RingTerrainAtlasMetadataPayload.CODEC, payload);
    }

    @Test
    void atlasRequestBindsContentWithAnIndependentByteVector() {
        var payload = new RingTerrainAtlasRequestPayload(0x0102030405060708L, 42, true, 0xFEDCBA9876543210L);
        byte[] bytes = encode(RingTerrainAtlasRequestPayload.CODEC, payload);
        assertArrayEquals(java.util.HexFormat.of().parseHex("01020304050607082a01fedcba9876543210"), bytes);
        assertEquals(payload, decode(RingTerrainAtlasRequestPayload.CODEC, bytes));
        assertTruncatedRejected(RingTerrainAtlasRequestPayload.CODEC, payload);
    }

    private static <T> byte[] encode(
            StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buffer = buffer();
        try {
            codec.encode(buffer, value);
            byte[] encoded = new byte[buffer.readableBytes()];
            buffer.getBytes(buffer.readerIndex(), encoded);
            return encoded;
        } finally {
            buffer.release();
        }
    }

    private static <T> T decode(
            StreamCodec<RegistryFriendlyByteBuf, T> codec, byte[] encoded) {
        RegistryFriendlyByteBuf buffer = wrapped(encoded);
        try {
            T value = codec.decode(buffer);
            assertEquals(0, buffer.readableBytes());
            return value;
        } finally {
            buffer.release();
        }
    }

    private static <T> void assertTruncatedRejected(
            StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        byte[] encoded = encode(codec, value);
        byte[] truncated = Arrays.copyOf(encoded, encoded.length - 1);
        RegistryFriendlyByteBuf buffer = wrapped(truncated);
        try {
            assertThrows(RuntimeException.class, () -> codec.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    private static RegistryFriendlyByteBuf wrapped(byte[] bytes) {
        return new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), RegistryAccess.EMPTY);
    }
}
