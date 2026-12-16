ECOHAVEN - BIOME-AWARE GROUND DETAILS PATCH
============================================

Patch baseline
--------------
Repository: ivaninnocent3-droid/Ecohaven
Branch: main
Commit: a1a16df2b7e5f764671a780330fa031cd5e63bc9
Commit message: trees
Commit date: 2026-12-12

This is a non-destructive source patch. It does not replace the repository,
change tree templates, alter tree profiles, remove fallen logs, or modify the
existing vegetation species registry/growth system.

What this first implementation adds
-----------------------------------
* A dedicated GroundFeature generation feature, separate from VegetationFeature.
* Per-biome ground-detail weights and bounded attempts per chunk.
* Moss carpets and occasional moss-block surface patches in suitable shaded
  or moist places.
* Brown and red mushrooms in suitably shaded/moist places.
* Small stone, andesite and cobblestone bottom-slab details.
* Coarse dirt, podzol and rooted-dirt patches on suitable grass/dirt surfaces.
* Mud and clay patches only where nearby water is detected.
* Blue orchids as a low-weight jungle / sparse-jungle ground detail.
* Profiles for forest, birch forest, flower forest, dappled forest,
  windswept forest, dark forest, old-growth birch forest, jungle,
  sparse jungle, swamp and mangrove swamp.

Design / performance
--------------------
* One placed-feature invocation per chunk; the profile controls a bounded
  number of internal attempts (16-30).
* Shade and water-neighbour checks are only performed for detail types that
  need them, not for every candidate.
* No cross-chunk scans, runtime filesystem scans, or block-entity work.
* Existing vegetation, trees, woodland surface replacement and fallen-log
  template generation remain separate and are left in place.

Not implemented in this first patch
-----------------------------------
Streams, puddles, hollows, mounds, burrows, ivy/vine structures, bamboo
patches, and large rock/boulder/wood-pile templates are deliberately not
faked with unsafe single-block substitutions. They need dedicated terrain
shaping or structure-template placement and should be added as the next stage.
Frogs belong in the Ecology animal-behaviour mod; Ecohaven should generate
appropriate wet habitat for them.

Installation (PowerShell)
-------------------------
1. Make sure your local Ecohaven repository is on the same commit, or at least
   that the three modified source files still match the patch context.
2. Commit or stash any uncommitted local work first.
3. Copy Ecohaven_Ground_Features.patch into the repository root.
4. Check that it applies cleanly:

   git apply --check .\Ecohaven_Ground_Features.patch

5. Apply it:

   git apply .\Ecohaven_Ground_Features.patch

6. Run the build checks from the repository root:

   .\gradlew.bat compileJava
   .\gradlew.bat runDatagen
   .\gradlew.bat processResources
   .\gradlew.bat runClient

7. Inspect the generated files and test a NEW world / unexplored chunks.

Rollback (before committing the patch):
   git apply -R .\Ecohaven_Ground_Features.patch

Important verification note
---------------------------
The patch was checked for clean Git application and whitespace errors against
its fetched baseline source files. Source was statically reviewed. A real
Gradle compile, datagen run and Minecraft launch could not be performed in the
patch-preparation environment (it has Java 21 and no Gradle installation;
this project requires Java 25). Therefore do not treat this ZIP as a confirmed
successful build until the commands above pass in your development setup.
