# Medium Atlas reference vectors

The prior JAR `d3c2a43ef11c0ce08b106d4003d40b060ce1f597cf0f5f7203aee9701a8a2efc`
produced the two `*-golden-v1.csv` files. They retain the 1.4 expectations.
In mainline commit `725a7a049e9f4be31678f7547de240d85e2e0d43` the Medium
reconstruction moved to the captured block centre, 1.5 blocks into a two-block
cell. The frozen 1.5 vectors were generated from `9abac63d124b1941bab1117cdc6d0030cd526b5c`.

## Reproduction

Use Python 3, Git, a Java 21 JDK and the mapped 1.21.1 compiler classpath.
Write the classpath to a UTF-8 file as one line with absolute entries and
the host's path separator. From the repository root run the following command
with a new or empty output directory.

```sh
python src/test/fixtures/medium-reference/generate.py --java-home <jdk> --classpath-file <file> --output <directory>
```

The generator reads the Atlas, mesh, geometry, LOD quality, render profile and
water-colour sources from the pinned Git object. The classpath supplies the
remaining RingWorld and Minecraft types. The existing v1 files supply the input
coordinates, case definitions and comparison hashes. The generator reconstructs
the 128 by 2,048 fixture with world hash 42, then runs the reference sampler at
all 1,024 step-2 inputs. The mesh uses reference height 64, rim thickness 5,
both density settings, both detail settings and wall tops 64 and 128.

The `commonStreamSha256` column covers the reference's emitted physical XYZ,
UVs and material callbacks. The 1.21.1 renderer also consumes intrinsic XYZ
immediately before each physical vertex. To generate that expectation, the
reference emitter exposes the height it had before conversion to physical
floats. The observer derives the canonical X lattice column from the angle
of the emitted physical XY with `atan2(x, -y)`, folds the final column to zero
and takes Z from the physical vertex. Its full-stream digest includes the
ordered intrinsic callback. The six common-stream digests also matched a
separate run with the unmodified reference emitter.

The generated file checksums use UTF-8 and LF newlines.

| File | SHA-256 |
| --- | --- |
| `atlas-sampling-step2-9abac63.csv` | `b8f253081df1cb390b136541baea998fe5010de58863dbd066174e6a3af8e452` |
| `surface-mesh-step2-9abac63.csv` | `68b454f546602b71b4843fca879bf7f7857ac8ad1df52d3f2296da1eb27b480f` |

## 1.21.1 results

At production commit `5dc2ff5`, the unchanged 1.4 expectations gave 35 passes
and eight failures. See [the standalone JUnit output](legacy-junit.txt) for
all six pairs of mesh digests and both first differing height bit patterns.
The dense case at X = -0.5, Z = -65 changed from 100.25 to 155.0. The sparse
case at X = -0.5, Z = 0 changed from 26.75 to -19.25. Only step 2 differed,
on 512 of 512 dense sample rows and 483 of 512 sparse rows. The new step-2
sample table includes the 29 rows on which both references agree.

Candidate and pinned reference matched on all 4,096 sample rows across the
four source steps and all 32 common mesh-stream digests and vertex counts.
The reusable sampler matched the same 4,096 rows bit for bit. An isolated
control changed only the Medium centre to 0.5 cell and recovered 43/43
passes against the original JAR expectations, including intrinsic coordinates.

With the pinned Medium expectations, both frozen classes and
`RingLodQualityTest` passed 46/46 in the standalone Java 21 runner.
These checks cover both edges of the band, the seam and a negative lap.
