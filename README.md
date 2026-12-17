# Ecohaven

A Fabric mod for Minecraft 26.3 that reshapes the overworld's natural environment. Ecohaven is the environment half of a two-mod ecosystem: [Ecology](https://github.com/ivaninnocent3-droid/Ecology) simulates the animals, and Ecohaven builds and maintains the landscapes they live in.

**Requires:** Minecraft 26.3, Fabric Loader 0.20.1+, Fabric API, Java 25 and [Ecology](https://github.com/ivaninnocent3-droid/Ecology).

## Features

- **Template-based trees.** Vanilla tree features are replaced, biome by biome, with hand-built NBT tree templates. Each biome profile chooses weighted tree families (oak, birch, spruce) and size buckets (small to mega).
- **Woodland floors.** Ground under a canopy becomes Ecology's patched grass or dirt, so forest floors look different from open meadows.
- **Ground objects.** Fallen logs, stumps, wood piles, rocks and boulders are scattered across the overworld. Generic templates are recoloured to match the biome: one wood per object, and a weighted mix of stone types per block, keeping every slab, stair and wall shape.
- **Ground details.** Moss, mushrooms, coarse soil, mud, clay and orchids, weighted by biome and checked against local shade and moisture.
- **Biome-aware vegetation.** Plants are chosen by how well they suit the local shade, moisture and terrain exposure. Flowers form loose patches, and established plants spread.
- **Living vegetation.** After world generation, short grass keeps establishing itself near players, and existing plants spread, including into leaf litter.

New tree, log or rock designs need no code: save an NBT template with the right filename and run datagen. See [Mod design.md](Mod%20design.md) for the full architecture.

## Building

Ecohaven compiles against a locally built Ecology JAR, so build Ecology first:

```powershell
# in ../Ecology
.\gradlew.bat build

# in Ecohaven
.\gradlew.bat runDatagen   # regenerate worldgen JSON after changing profiles or templates
.\gradlew.bat build
```

Changes to world generation only affect newly generated chunks.

To log every biome's generation features at server start, launch with `-Decohaven.debugBiomeFeatures=true`.

## License

CC0-1.0
