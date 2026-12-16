ECOHAVEN + ECOLOGY WORLDGEN EXPANSION PATCH
=============================================

Targets
-------
Ecohaven: dd2956ed2a188825a2a0134ce115dfb55bc7d0ca
Ecology:  43148453ec6744c4c035a6d49096ed2bdef6454e

This is an incremental patch for the two repositories. It does not replace
either repository or modify GitHub. The scripts deliberately stop if HEAD
does not match the inspected baseline or if an expected source-code anchor
has changed.

INSTALL
-------

1. Extract this ZIP somewhere outside both repositories.

2. Open PowerShell in the Ecohaven repository root:
   Set-ExecutionPolicy -Scope Process Bypass
   ..\path\to\Apply_Ecohaven_Patch.ps1

   Use the actual path to the extracted script. The script makes exact,
   checked replacements in the existing source files.

3. Open PowerShell in the Ecology repository root:
   Set-ExecutionPolicy -Scope Process Bypass
   ..\path\to\Apply_Ecology_Patch.ps1

   The Ecology script keeps a .bak copy of the original mixin.

4. Build Ecology first, then Ecohaven:
   Ecology:
     .\gradlew.bat compileJava
     .\gradlew.bat build

   Copy the resulting Ecology JAR to the local dependency path expected by
   Ecohaven (../Ecology/build/libs/ecology-1.0.0.jar).

   Ecohaven:
     .\gradlew.bat compileJava
     .\gradlew.bat runDatagen
     .\gradlew.bat processResources
     .\gradlew.bat build

   Then test in a new world or unexplored chunks. Existing chunks are not
   retroactively regenerated. These steps are instructions, not a claim
   that the build has already been run.

CHANGES
-------

1. Underwater trees
   Tree placement now requires the feature origin to be air as well as the
   existing ground-survival predicate. This rejects water-filled tree
   placement positions while still allowing trees beside water.

2. Patched grass in shade
   Ecology patched grass can now spread into shaded dirt and dirt in small
   gaps up to six blocks from shaded ground. The search is bounded to eight
   random samples per candidate; it does not scan a full 13x13 area. Vanilla
   grass decay remains cancelled. The patched-grass recovery behaviour is
   unchanged.

3. Forest flowers
   Removed the extra 50% rejection that was applied after a flower species
   had already been selected by the ecological weighting system. Flower
   placement is therefore no longer arbitrarily halved after selection.

4. Player-made natural objects
   Ecohaven's datagen catalog now scans recursively below:
     src/main/resources/data/ecohaven/structure/ground_features/

   Existing fallen-log templates continue to work. Additional families are
   weighted in woodland object spawns:
     small_rock
     large_rock
     boulder
     wood_pile
     stump

   Save NBT templates using the filename convention:
     <family>_<number>.nbt

   Recommended folders and examples:
     ground_features/objects/small_rock_01.nbt
     ground_features/objects/small_rock_02.nbt
     ground_features/objects/large_rock_01.nbt
     ground_features/objects/boulder_01.nbt
     ground_features/objects/wood_pile_01.nbt
     ground_features/objects/stump_01.nbt

   The family prefix determines the weight group. Additional numbered
   variants are discovered automatically during runDatagen; you do not need
   to edit Java for each new template. A family with no NBT file is skipped
   until its first template is added. Keep templates grounded at their
   intended origin and save them without air if you want surrounding terrain
   to remain visible (the registered processor ignores structure air).

   Note: the included default biome weights currently attach these object
   families to the existing temperate woodland ground-object spawns. The
   current oak fallen-log NBT remains the only guaranteed template in the
   repository; the other object types begin generating after you create and
   add their NBT templates.

5. Biome stone weighting and humidity variants
   Each supported biome now has a stone palette with independent integer
   weights for stone, cobblestone, andesite, diorite, granite, tuff, and
   stone bricks. A separate humidity value controls the chance of mossy
   variants. Local nearby water adds a smaller microclimate contribution.
   Mossy cobblestone is placed as its full block because vanilla does not
   provide a mossy cobblestone slab; mossy stone bricks use their slab.

PERFORMANCE NOTES
-----------------

- Stone palette selection is constant-time; the small moisture scan only
  runs after a stone detail has been selected.
- NBT filesystem discovery occurs during datagen, not normal gameplay.
- Patched-grass shade-gap detection is bounded and only runs after the
  source grass wins its random spread roll.

IMPORTANT
---------

- Run the scripts from the correct repository roots.
- Do not run the Ecohaven script on a different commit by bypassing its
  baseline check. If either repository has advanced, the patch needs to be
  rebased against the new source.
- The scripts do not run Gradle and do not claim compilation success.
- The generated worldgen data should be refreshed with runDatagen after
  applying the Ecohaven changes.
