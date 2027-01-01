package dev.ringworld.client.render;

import java.util.regex.Pattern;

/** Ordered handoff for a linked pair of decoded Iris terrain stages. */
public record IrisTerrainCoverage(String vertex, String fragment) {
    private static final String DECODED = "vec4 ringworldProjectLocal(vec4 local) {";
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)\\s*\\{");
    private static final Pattern THRESHOLD = Pattern.compile(
            "(?s)\\bfloat\\s+ring_material_dither_threshold\\s*\\(vec2 pixel\\)\\s*\\{.*?\\n}");

    public static boolean supported(String name) {
        return "sodium_terrain_solid".equals(name) || "sodium_terrain_cutout".equals(name);
    }

    /** Return neither stage if the pack cannot carry the varying directly or owns early depth. */
    public static IrisTerrainCoverage pair(String vertex, String fragment, String material) {
        if (vertex == null || fragment == null || material == null
                || !vertex.contains(DECODED) || fragment.contains("early_fragment_tests")
                || vertex.contains("ringworldCoverage") || fragment.contains("ringworldCoverage")
                || fragment.contains("ring_material_dither_threshold")) return null;

        var entry = MAIN.matcher(fragment);
        var threshold = THRESHOLD.matcher(material);
        if (!entry.find() || !threshold.find()) return null;
        int start = entry.start(), end = entry.end();
        if (entry.find()) return null;

        // Measure the decoded camera-relative point before curvature. A single
        // scalar interpolated across a tall or wide face overestimates distance.
        String vs = vertex.replace(DECODED, "out vec3 ringworldCoveragePoint;\n" + DECODED
                + " ringworldCoveragePoint = local.xyz;");
        String fs = fragment.substring(0, start)
                + "\nin vec3 ringworldCoveragePoint;\nuniform vec4 ringworldCoverageRange;\n"
                + threshold.group() + "\n" + fragment.substring(start, end) + """

                    if (ringworldCoverageRange.x > 0.0) {
                        float ringworldCoverageDistance = max(length(ringworldCoveragePoint.xz), abs(ringworldCoveragePoint.y));
                        if (ringworldCoverageDistance > ringworldCoverageRange.x &&
                            ring_material_dither_threshold(gl_FragCoord.xy) <
                            smoothstep(ringworldCoverageRange.x, ringworldCoverageRange.y, ringworldCoverageDistance)) discard;
                    }
                """ + fragment.substring(end);
        return new IrisTerrainCoverage(vs, fs);
    }
}
