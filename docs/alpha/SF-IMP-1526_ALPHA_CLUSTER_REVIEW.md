# SF-IMP-1526 Alpha Cluster Review

Eastern meadow cave — inspect the existing mouth near 3685 231 209 and follow it inward. Shallow soil near daylight is intentional. Look for continuous buried soil bands below the surface.

For the independently planned east use /tp @s 4480 280 -64 for birch hills, /tp @s 3648 280 176 for meadow and /tp @s 4128 315 -496 for taiga. Allow the terrain and vegetation pass to finish after each jump.

Regional pair — use -PsfRegionalPair=true with the alpha cluster review client. Create a fresh Skyforge Development world with seed 592850352 and commands. The previous fixed-offset saves are incompatible. Compare western birch, meadow and taiga centers at (224, -352), (-48, 464), (432, 240) with member5–7 CenterX and CenterZ from server evidence. The eastern plan has independent shapes and elevations but shares terrain source windows with the west. The staged ticket sweep runs only in the server test.

Climate trial — the same mixed palettes now respond to local warmth, humidity, relief, rim exposure and distance from the retained river. Compare the three mixed members at walking height. Terrain and rivers should retain their previous shapes. Rim distance approximates exposure for this trial.

Habitat trial — compare the taiga member around /tp @s 432 250 240 with the birch hills around /tp @s 224 335 -352. Look for birch terraces near the river below the high meadow on taiga, and flower forest on raised ground farther from water on the birch member. Check at walking height after vegetation loads.

Mixed meadow and grove chunks now use local candidate checks for native vegetation. Machine checks cover cherry trunks rooted on dirt, saved quart identity and zoomed surface cave leakage. No separate client review requested for this correction.

Use a fresh natural cluster for the surface correction. Once trees have loaded, check F3 on foot and up to eight blocks above the meadow and grove, then in an underground chamber. The surface should stop reporting dripstone caves. Higher flight is outside this trial.

Meadow uplands — start above member 3 at /tp @s -48 255 464. Follow the high ground down to the water and look for cherry trees giving way to open meadow. Check for square borders, misplaced trunks and an unchanged river. F3 uses zoomed biome reads and may differ near the boundary. Other members retain their original land palettes.

Interior recipes — inspect DecorPillarAt and DecorRisingAt in spectator mode. Check floor and ceiling attachment, passage clearance and transitions to ordinary cave walls. Compare the forest lush patch and inspect river coverage. The first dry adapters preserve existing rock and water.

Geology visibility — use a fresh world and check nearby cave faces during the first visit, before reloading. Compare the same locations after reopening if rocks are missing. The owner saw improvement in the lush treatment. Dripstone biome identity and small tips do not establish a fully populated dripstone cave.

Lush cave trial — inspect member0DecorGroundAt and member0DecorVinesAt in a fresh natural cluster. Follow the patch toward bare rock and check floor and ceiling continuity, access and water separation.

For the biome field trial use FieldLushAt, FieldDripAt and FieldRiverAt on a fresh natural cluster. Inspect nearby F3 transitions and compare them with exposed land, rock and actual water. Lush identity does not yet include a full vegetation pass. Report missing geology by island and position.

Owner accepted the #1605 aquifers. Use a fresh natural cluster for cave habitat review. Inspect Decor witnesses in spectator mode, initially with night vision off to see glow lichen. Check attachment, density, clearance and waterlines. Feature availability follows the original provider biome quart, independent of the player-facing biome label.

The owner accepted dry carvers at c5eb9bc8d. For aquifers use a fresh natural cluster and inspect member AquiferAt witnesses with spectator and night vision. Look at the waterline, space above it, and whether the chambers fit nearby dry caves. These pools can be sealed.

Native carver trial — use a fresh hub world. Inspect the largest new cuts at the server report's member CarverAt coordinates in spectator mode. Follow their branches into older chambers and watch for abrupt stops at chunk edges, water breaches or openings to the void. Some systems can remain inaccessible. Ore visibility is deferred.

Use fresh seed 592850352 for the rock exposure pass. Inspect cave walls and
the outside of islands for continuous formations and mineral outcrops.
VolumeRock and VolumeOre counts distinguish cave air from other adjacent
air by face direction. A single block may have several exposed faces.
Witness coordinates point at air, not necessarily a walkable landing.

For geology use a fresh natural cluster. Eligible interior can inherit
provider rock and naturally present iron or copper vein material. The hub
memberNVolumeWitness identifies a mineral block, potentially buried in solid
rock. Use spectator mode before visiting it. For cave exposures inspect
memberNGeologyDeepAt or memberNGeologyOreAt when present in the hub result.
These are adjacent air cells for spectator inspection. The ore pass runs
registered vanilla OreFeature entries in eligible interior hosts. Inspect
stone and deepslate variants on a fresh save. Earlier chunks are not retrofitted.

The owner accepted the #1597 starter cluster. For the next natural cluster
review use a fresh world. After vegetation appears on the island, enter
spectator mode, enable night vision and teleport to its memberNPassageStart
from the hub server result. Inspect the floor route to memberNPassageEnd,
dry shell, abrupt cuts and relationship to the terrain above. The full
footprint pass retains dry components of at least 32 cells even without a
walkable floor. Short shafts and inaccessible chambers are expected.
The daylight pass allows extra connected provider cells near dry slopes.
Inspect memberNPassageMouth from above and follow the floor toward
memberNPassageInside. Check for sheer cutoffs, water and suspended vegetation.
The test does not require entrances on every island.

## Natural cluster

Run `runAlphaClusterBiomePopulationReviewClient` with `-PsfNaturalCluster=true`.
Use a fresh Creative world with commands, seed 592850352 and Skyforge
Development. Start near the forest tableland at the origin. Fly to the
shrubland basin, birch hills, meadow ridge and taiga mountain. Approach
each center and allow time for its full water and vegetation pass. Judge
sightlines, spacing, local water levels and height changes. This separate
save directory leaves the summit comparison available.

## Summit and scale comparison

Use a new save for river habitat. Check submerged patches of clay and sand,
especially around the river at X 512. Observe natural salmon from a distance
with mob spawning enabled. The server checks verify eligibility, not timing.
The surrounding biome may still appear in F3 over water.

For the landscape profiles use a fresh world. The river at X 512 retains the
accepted valley treatment. Compare hills, highlands and alpine terrain from
east of each summit. Check that increasing height leaves recognizable slopes
and foothills, without a dome tracing the footprint or a wall at the rim.
Each uses a separately selected native landscape. Look for distinctive ridge
lines and valley shapes. Compare with the repeated summit in #1594.

Use `-PsfSummitScale=true` on the review task with a new Creative world, seed 592850352,
Skyforge Development and commands enabled. All centers lie on Z 0. Visit X 0 for the
gentle sample, 512 for the river, then 1024, 1536 and 2048 for the uplands at
nominal radii 64, 104 and 160. Compare ridge shape and visible foothills from the side.
The island outline and vegetation can vary. No fixed cave or constructed outlet is expected.

## Five native landscapes

Create a new save for the proportional relief pass. Compare with 2ba555f9c from the side as
well as overhead. Check mountain height against underside depth, remaining ridge detail,
the change in slope above banks and the transition to the rim.

Use `-PsfFiveLandscapes=true` with the launch task below for a separate game directory.
Create a fresh world with the same seed and preset. Visit X 0, 392, 784, 1176 and 1568
at Z 0 for Forest Massif, Shrubland Basin, Plains Tableland, Taiga Spine and Birch Lobed.
Compare the apparent landforms, vegetation and water, then check the joins to the island rims.
The original fixed cave and feeder checks below apply only without this flag.

Use a fresh world. All five islands use continuous projection. Inspect Forest and Basin at X 0 and 392 near Z 0 for repeated scoring and exposed vertical stacks of grass. Check stream banks, lake containment and the cave entrance after the surface change.

## Launch

From the `skyforge-alpha-cluster` checkout, run:

```powershell
.\gradlew.bat :skyforge-neoforge-1211:runAlphaClusterBiomePopulationReviewClient --no-configuration-cache
```

Create a **new** world with seed `592850352`, Creative mode and commands enabled. Select
**Skyforge Development (SF-IMP-0043)** as its world type. The run uses the pinned
Tectonic and Biomes O' Plenty review stack. Spawn is placed on the Rocky Shrubland member. Fly toward
the west to compare the Forest member. Three more islands lie east along Z=0.
Visit Tableland at X=784, Spine at X=1176 and Lobed at X=1568. Fly near the
center of each to load the survey window before judging vegetation and water.

## What this review is checking

For the additional feeder, fly to Lobed with `/tp @s 1611 245 16 0 80` and let the area load.
Follow the stream from (1611, 207, 16) to (1628, 198, 19). Check whether its bends,
short drops and broad pools fit the surrounding slopes. Inspect the banks for spills,
buried trees and suspended plants. Tableland has a closed pool without a feeder near
(843, 217, -46). On Spine use `/tp @s 1176 280 0 0 90`. The water surface is level at
Y192. Compare the interior banks and riverbed with the old stepped descent on #1588.
Check the ends separately for conspicuous closure against the island rim. There is no
constructed feeder, cascade or receiving pool. The detached provider is the machine reference.

For the early water pass, inspect the approach to the Shrubland stream from above
and from the bank. Look for broader hollows, sudden ledges, chunk seams and
vegetation placement along the shoulders. Forest remains a control.

For the valley pass look across Shrubland at eye level. Check the transition from
wet gravel or sediment to vegetated slopes, especially stepped cuts, exposed walls
and unsupported vegetation. Forest keeps the previous profile.

For the formation pass follow Shrubland from `/tp @s 422 290 -61 0 90` toward
`/tp @s 400 280 -33 0 90`. Inspect below the waterline for planted deeper
sections, shallow margins and abrupt cuts. Compare Forest at `/tp @s -87 280 -15 0 90`.

Check whether wider stretches follow the valleys and narrow naturally at drops.
Look for both short and tall vanilla seagrass underwater. Lake elevations and the cave remain controls.

For a new two-lake world, compare Rocky Shrubland near `/tp @s 410 290 -5 0 90` with
Forest near `/tp @s -75 290 -19 0 90`. Look underwater for clay where soil meets shallow
water, dirt on deeper soil floors and stone in place of isolated deepslate against lake water.
Dry walls may still show deep rock. Both waterlines and the cave should remain intact.
Follow each feeder uphill. Compare wider shallows with narrow drops, look for pockets of
seagrass underwater, and inspect mixed sediment, coarse dirt and groups of cane,
and joins at the lake. Look for abrupt cuts, hovering water or vegetation obstructing the brook.

- Five islands are placed side by side by the Skyforge archipelago/group planners and carry stable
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

On the provider passage branch, the connection is selected from surface relief and
the translated provider floor. The native under-lake pocket stays sealed. Wait for Basin vegetation, then use
`/tp @s 343.5 263 -4.5 -90 10` to face east at the opening. The old hand-authored
entrance in existing control saves remains at (344,264,-5). Enable night vision with
`/effect give @s minecraft:night_vision 600 0 true`. Walk and jump down to (369,233,-24),
then follow the provider passage toward the former low endpoint (392,228,-15).
Expect water there. Approach from the dry bank and check whether the level follows
the rock naturally. The upper extension at (383,235,-26) should remain dry.
Look for a narrow wall spring falling into the visible pool. Check where it emerges,
whether it follows the wall, and whether the lower end meets the pool cleanly.
Use `/tp @s 384.5 230 -14.5 -143 10` for the bank. Look for small moss patches
near the water, tuff at the foot of the fall and clay on submerged shelves.
Check whether materials track the rock naturally or form conspicuous bands.
The separate pool directly beneath the surface lake is sealed. No new entrance is expected.
Look for an abrupt transition, a flat cut at the chamber end or any leaking water.
Check the silhouette, exposed soil, vegetation, headroom and any unintended daylight.
The western Forest Massif now has a second lake. In creative flight use
`/tp @s -88 308 -19 -90 65` to look east over the western shore at Y259.
Check the banks and canopy intersections for flooded trunks, cut-off logs
or leaves interrupting trunks. The existing Basin remains the water control.
This does not exercise aquifers, player breaches, general drainage or other seeds.
