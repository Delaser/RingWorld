# Hexlands Overworld for Minecraft 1.21.1

This optional data pack adds the `ringworld:hexlands` world preset. Install RingWorld and Hexlands 6.0.0 before creating a **new world**. Keep the pack and mods installed when reopening it. The preset leaves the Nether and End generators unchanged. It does not convert an existing world.

1. Choose a circumference divisible by 2,048 in the RingWorld configuration. The 2,048, 16,384 and 32,768 block sizes all fit.
2. Copy the `ringworld-hexlands` directory into the new world's `datapacks` directory before first generation. The directory must directly contain `pack.mcmeta`.
3. On a dedicated server, add `file/ringworld-hexlands` to the existing `initial-enabled-packs` list and set `level-type=ringworld:hexlands` in `server.properties`. Keep the loader's default packs enabled.

Each 2,048 blocks spans 17 pairs of hex columns. The preset uses a radius of 2,048 / 51 and biome scale 33. Setting both border heights to 64 avoids separate height rolls for copies of a border on opposite sides of the join. Biomes, features and natural terrain can still differ across adjacent columns.

The preset uses a named copy of the vanilla Overworld biome parameter list so RingWorld can request the first height before caching climate. This lets Hexlands install its noise functions first. Existing worlds using the normal parameter list retain their original sampling order.

The example stays outside the mod JAR. Ordinary RingWorld worlds do not require Hexlands.
