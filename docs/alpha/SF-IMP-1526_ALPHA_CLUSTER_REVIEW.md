# SF-IMP-1526 Alpha Cluster Review

## Launch

From the `skyforge-alpha-cluster` checkout, run:

```powershell
.\gradlew.bat :skyforge-neoforge-1211:runAlphaClusterBiomePopulationReviewClient --no-configuration-cache
```

Create a **new** world with seed `592850352`, Creative mode and commands enabled. Select
**Skyforge Development (SF-IMP-0043)** as its world type. The run uses the pinned
Tectonic and Biomes O' Plenty review stack. Spawn is placed on the Rocky Shrubland member. Fly toward
the other island to compare the Forest member.

## What this review is checking

- Two islands are placed side by side by the Skyforge archipelago/group planners and carry stable
  group/member identities.
- Massif and Basin members have visibly different suspension elevations while retaining clear void
  separation.
- Tectonic shapes the island-local terrain under the Skyforge-owned footprint, body, underside, and
  exact-volume boundary.
- Forest and Biomes O' Plenty Rocky Shrubland produce visibly distinct native vegetation.
- The player spawn lands on the generated island rather than in open sky.

Please call out missing islands, island overlap, an incorrect spawn, apparent ground crossing the
void gap, or vegetation that does not read as distinct.

## Basin water and subsurface

The owner accepted the lake on [#1559](https://github.com/ni-da-ba/skyforge/pull/1559).
In creative flight, use `/tp @s 389 320 -34 0 90` and allow the surrounding chunks to load.
Check for a level pool between the hills at Y260 with terrestrial vegetation on land.
The fixed seed matters. Existing saves are not upgraded for this experiment.

The cave experiment uses native carvers in a bounded part of Basin. It retains the dry
under-lake pocket and a separate passage. Neither has a surface entrance. Use spectator
mode and the current cluster server check's
`caveStandingSpace` coordinates to inspect the dry cavity. Verify the roof separates
it from the lake and look for accidental exposure to the void. The Massif remains a control.
This does not exercise aquifers, player breaches, general drainage or other seeds.
