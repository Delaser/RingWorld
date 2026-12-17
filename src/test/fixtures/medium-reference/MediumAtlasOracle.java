package dev.ringworld.world;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

/** Runs only against the pinned source extracted by generate.py. */
final class MediumAtlasOracle {
    private static final RingGeometry GEOMETRY = new RingGeometry(128, 2048);
    private static final int STEP = 2;

    public static void main(String[] args) throws Exception {
        Path inputs = Path.of(args[1]), output = Path.of(args[2]);
        var oldSamples = Files.readAllLines(inputs.resolve("atlas-sampling-golden-v1.csv"));
        var oldMeshes = Files.readAllLines(inputs.resolve("surface-mesh-streams-golden-v1.csv"));
        String provenance = "# referenceCommit=" + args[0] + "\n";
        var samples = new StringBuilder(provenance).append(oldSamples.get(3)).append('\n');
        var meshes = new StringBuilder(provenance)
                .append("# step,dense,detailed,wallTop,vertexCount,fullStreamSha256,commonStreamSha256\n");
        for (boolean dense : new boolean[]{true, false}) {
            var atlas = fixture(dense);
            String prefix = STEP + "," + dense + ",";
            for (String line : oldSamples) {
                if (!line.startsWith(prefix)) continue;
                String[] fields = line.split(",");
                var value = atlas.sample(coordinate(fields[2]), coordinate(fields[3]));
                samples.append(prefix).append(fields[2]).append(',').append(fields[3]).append(',')
                        .append(hex(value.height())).append(',').append(value.color()).append(',')
                        .append(hex(value.blockLight())).append(',').append(hex(value.coverage())).append(',')
                        .append(hex(value.waterCoverage())).append(',').append(value.present()).append('\n');
            }
            for (String line : oldMeshes) {
                if (!line.startsWith(prefix)) continue;
                String[] fields = line.split(",");
                var mesh = RingSurfaceMesh.build(GEOMETRY, atlas, Boolean.parseBoolean(fields[2]),
                        64.0, Integer.parseInt(fields[3]), 5);
                var stream = new Streams(mesh.segments());
                mesh.emitTriangles(stream);
                if (stream.pending || stream.count != Integer.parseInt(fields[4])
                        || stream.count != mesh.vertexCount()) throw new AssertionError(line);
                String full = HexFormat.of().formatHex(stream.full.digest());
                if (full.equals(fields[5])) continue;
                meshes.append(String.join(",", List.of(fields).subList(0, 5))).append(',')
                        .append(full).append(',').append(HexFormat.of().formatHex(stream.common.digest())).append('\n');
            }
        }
        Files.writeString(output.resolve("atlas-sampling-step2-9abac63.csv"), samples);
        Files.writeString(output.resolve("surface-mesh-step2-9abac63.csv"), meshes);
    }

    private static RingTerrainAtlas fixture(boolean dense) {
        var atlas = new RingTerrainAtlas(GEOMETRY, 42L, STEP);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            if (!dense && Math.floorMod(x * 31 + z * 17, 11) == 0) continue;
            atlas.putCell(x, z, (x * 37 + z * 19) % 384 - 64, (x * 1103515245 + z * 12345) ^ 0x12abcd,
                    (x ^ z) & 15, 0xabcdef, (x + 3 * z) & 15);
        }
        return atlas;
    }

    private static double coordinate(String bits) { return Double.longBitsToDouble(Long.parseUnsignedLong(bits, 16)); }
    private static String hex(double value) { return Long.toHexString(Double.doubleToRawLongBits(value)); }

    private static final class Streams implements RingSurfaceMesh.VertexConsumer {
        final MessageDigest full = sha256(), common = sha256();
        final DataOutputStream withIntrinsic = data(full), physical = data(common);
        final int segments;
        boolean pending;
        float height;
        int count;

        Streams(int segments) { this.segments = segments; }

        @Override public void height(float value) {
            if (pending) throw new AssertionError("Two heights for one vertex");
            pending = true;
            height = value;
        }

        @Override public void vertex(float x, float y, float z, float u, float v) {
            if (!pending) throw new AssertionError("Missing height");
            pending = false;
            count++;
            // Recover the lattice column from the physical direction, independently of the
            // old renderer. The fixture has positive radii and an exactly periodic seam.
            int column = Math.floorMod(Math.round(Math.atan2(x, -y) * segments / (2 * Math.PI)), segments);
            float canonicalX = (float)((double)column * GEOMETRY.circumferenceBlocks() / segments);
            try {
                withIntrinsic.writeByte(2);
                withIntrinsic.writeFloat(canonicalX);
                withIntrinsic.writeFloat(height);
                withIntrinsic.writeFloat(z);
                vertex(withIntrinsic, x, y, z, u, v);
                vertex(physical, x, y, z, u, v);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }

        @Override public void sideColor(int rgb) {
            try {
                withIntrinsic.writeByte(1);
                withIntrinsic.writeInt(rgb);
                physical.writeByte(1);
                physical.writeInt(rgb);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }

        private static void vertex(DataOutputStream out, float x, float y, float z, float u, float v) throws IOException {
            out.writeByte(0);
            out.writeFloat(x);
            out.writeFloat(y);
            out.writeFloat(z);
            out.writeFloat(u);
            out.writeFloat(v);
        }

        private static MessageDigest sha256() {
            try { return MessageDigest.getInstance("SHA-256"); }
            catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
        }

        private static DataOutputStream data(MessageDigest digest) {
            return new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
        }
    }
}
