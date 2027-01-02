# Skyforge Implementation lane state

#1660 — replace the separate SavedData fixture with isolated Anvil records. Each chunk embeds its original rock and planned positions alongside vanilla block sections. Reopen from the region index and decode partial states exclusively from section palettes. No live chunk hooks or crash guarantees.

#1660 — carry detached partial writes and original rock through acceptance-only SavedData. On the second server boot require all affected chunks, exact partial states, rollback, retry and agreement with reopened live sources. This tests a persisted snapshot, not abrupt termination or published early writes.

#1660 — 12,225 local sources qualified across 39 alpine chunks. Compare neighbor pre-carve rock masks for the outer shell only, keeping all immediate faces local. These masks cannot prove neighbors remain sealed after carving.

#1660 — test fully local member 7 sources in detached protochunks before light. Require buried rock and current rock throughout the shell and exclude planned early air. Verify partial placement, restoration, retry and final membership. This does not exercise save interruption, fluid ticks or published early writes.

#1660 — hills (1,390 water, 825 headroom), highlands (dry) and alpine (31,271 water, 3,479 headroom) matched exact positions. Require all three. Trial reuse only for ordered pre-seal water equality on the survey worker. Live drainage, shell checks, placement and rollback remain authoritative.

#1660 — original soil prediction was exact on member 7. Compare staged hills and highlands before arrival, using completed western samples when available. Diagnostic waits count against this experiment, so regional timing is unsuitable for a speedup claim.

#1660 — live veto replay matched both sets. Dirt vetoes directly accounted for 2,912 extra water cells, with 2,915 lost through component checks. Test the original terrain palette on raw candidates before destination arrival, without consulting the live veto map.

#1660 — the full envelope matched 41,445 columns and recovered all water, with 5,827 extra cells. Attribute excess cells to the first live veto per vertical run or subsequent component loss. Require an exact candidate replay before interpreting reasons.

#1660 — compare shaped interior and full-footprint predictions from one shared tile set. Audit envelope endpoints against written columns and compare sealed water sets directly after substituting completed passages. Both forecasts remain diagnostic.

After #1659 — hub acceptance only. Reuse the water forecast's provider samples and projected interior columns to predict dry networks and sealed pools. Compare exact cells against completed geometry, including a separate retrospective seal with final passages. No authority to write earlier or bypass live shell, fluid or persistence checks.

After #1658 — withdrew direct loaded chunk writes after mixed timing and a Level hook compatibility concern. Reuse one scheduling slot per thread and clear position and queue in finally. Preserve vanilla writes, callback totals and peak, client evidence and rollback.

After #1657 — distribute first updates for large aquifers after drainage and live shell checks, counting only water sources in the rotation. Compare against the previous interior-only schedule. Preserve physical writes, later updates, and normal placement for small pools. Player edits during the initial 15 ticks of added delay and interrupted saves remain untested.

After #1656 — 163 of 164 samples in the longest two arrival ticks included CatSpawner.tick. Vanilla checks chunk tickets before a synchronous spawn column read. Skip only the current attempt if that column is unavailable in the alpha Overworld. Preserve vanilla placement rules and future attempts. Sampling cannot prove absence of other stalls.

After #1655 — opt in to bounded stack sampling during exploration on two connected runs. Exclude the return audit. Compare placement counts against saved aquifer counts and preserve client, timing, water and reopen checks. Trace samples show observed locations only. Pauses can also prevent the sampler from running.

After #1654 — vary the first scheduled source tick by 0–15 ticks only during a large development aquifer interior write. Require six source neighbors in the sealed plan and match queue, position, fluid and due time outside provenance capture. Check the 16-tick window against the original connected route, saved digests and client samples. No changes to later scheduling or to physical commit boundaries.

After #1653 — retain the five longest exploration ticks in two instrumented connected runs. Record server thread CPU, elapsed time before the acceptance handler and JVM collector counter changes. Stop measurement before the return audit. Residual time can include waits, pauses and scheduling delays. Collector counters cannot establish pause duration or causality.

After #1652 — prepare dry shell membership in batches during adaptive site sampling. Invalidate by ground and water identity on replacement or mutation. Keep live material, fluid, collision, daylight and wet shell checks at commit. Compare connected revisions and report actual reuse. The earlier starting bed change was grass becoming dirt under a birch log. Automated travel pauses random ticks and restores them on departure.

After #1651 — withdrew the water index and soil lookup trial after mixed validation timings. Capture server thread CPU for validation, wet writes and the whole commit alongside elapsed time. Fresh acceptance reports the first changed starting bed block. The intermittent bed digest mismatch also occurred on the unchanged control. Preserve strict material checks and synchronous rollback.

After #1650 — trial chunk and column ordering only for pools with at least 32,768 edits. The all-pool trial had a starting riverbed digest mismatch after planting in one connected run. Causality remains open. Keep the existing bed checks. Reuse loaded chunks for validation and undo reads while retaining synchronous server writes, live shell and owner checks, and reverse rollback. Compare both connected runs including finished samples, saved digests and return evidence.

After #1649 — hold the spectator through eastern completion. Compare block identities and biome cells on the stationary 3×3 center and two habitat visits before disconnect, unload, return and reopen. Excludes transient properties, rendering and free exploration.

After #1648 — opt-in loopback client on the hub fixture. Start after western generation, require supported spawn and six sequential client chunk acknowledgments, compare center non-air counts and saved evidence with simulated travel. Server-directed spectator steps and local file signals measure receipt only. Rendering, concurrent players and free exploration remain open.

After #1647 — sample known terrain-independent placement prefixes in 12-origin batches on adaptive server fixtures. Preserve per-origin seeds, defer final biome filtering and support checks, and discard candidates on aquifer veto. Compare habitat counts and all prior saved evidence.

After #1646 — separate completed cave, population, interior and surface work on adaptive server fixtures. Carry only quart coordinates between scan ticks. Recheck the loaded margin, resolve the live palette together and compare surface read counts and biome outcomes. Attribute the longest exploration tick before the return audit. Concurrent player edits during scanning remain untested.

After #1645 — freeze the complete member 7 tile survey and prepare fill positions and bed faces on a worker. Require live choice agreement, full occupancy and ownership checks, and matching installed water counts. Resolve aquatic biome quarts once per plan before any plant writes. Preserve the independent reopen audit.

After #1644 — compare adaptive population on both revisions. Reuse bed geometry during installation, retain live verification and independent reopen audits, and keep exact ownership checks for ambiguous chunks. Measure fill, validation, river fields, materials and bank work separately. Yield only between completed stages.

After #1643 — retain complete server ticks and separately time the moving FakePlayer approach and the window ending before ReturnAudit. Phase totals include nested steps and must not be summed. Test a 30 ms elapsed tick target with one to six complete population origins on staged server fixtures only. Keep fixed scheduling by default and compare saved digests and processed counts.

After #1642 — survey connected source pools once collection closes. Finish sealing on the geometry worker only after dry carvers and entrances are selected. Keep the complete live pool veto and rollback. Compare matched terrain, aquifer hashes, survey overlap and arrival costs in both layouts.

After #1641 — replay source carvers against local dry components and immutable buried rock before LIGHT. Retain the spawn exclusion. Require full selection agreement, equal growth in early cells and reduction in late dry writes, and matching carver evidence on both layouts. Measure wet and dry writes separately.

After #1640 — batch the entire dry and wet shell by chunk during detached planning. Resolve loaded chunks and ownership evidence once per validation call. Preserve the daylight exception only on dry shells and exact checks for ambiguous owners. Measure early air, boundary, dry terrain and aquifer costs separately.

After #1639 — retain all three shell layers for containment. Use only immediate dry neighbours for post-carve soil inspection. Index open passage protection by section, rebuilding from saved dry positions on restore. Compare mantle counts, saved terrain and approach evidence in both layouts.

After #1638 — partition sealed dry passages on the worker. Verify early air per chunk with current ownership and retain the full shell, habitat and saved passages. Journal only wet and remaining dry writes, including separate undo for decoration in pre-carved air. Require unchanged early counts and matched server results. Three WBY screens still report the pre-existing Sable rope failure.

After #1637 — read same-owner buried rock masks across the LIGHT dependency ring while mutating only the target protochunk. Keep the minimum component proof local, defer uncertain runs and verify actual seam pairs. Reuse early dry admission during selection and retain final air, shell and ownership checks. Compare both layouts to the independent local-core path.

After #1636 — carve local provider components meeting the existing minimum after geology confirmation on fresh protochunks. Require the complete shell in owned rock with eight blocks of cover. Keep original states in transient ground for full selection. Verify every early cell remains air, belongs to the final dry set and is skipped exactly once. Compare approach solids adjusted for early air and final digests against the base. Server fixture only. A failed final check rejects the disposable world. No crash recovery or production promotion.

At 0c0172cc2, habitat work took 69/75 ms while publication remained synchronous. Prepare the dry-only passage set separately from headroom and index protected block coordinates as packed longs, preserving saved passage membership.

After #1635 — prepare cave air membership, sorted origins, biome counts and ordered writes from fixed geometry and copied habitat masks. Validate against live blocks and discard rejected aquifer contributions. Restore biome overrides and reverse the write journal on failure. Compare to the base on matched runners. Streaming partial edits still requires a visibility and save boundary.

Matched runs at 0e3df7756 halved cave commit peaks but added 3.5–4.2 s to regional completion. Move only the two fixed coordinate expansions to a background task. Check residency again before joining a completed plan and keep all world operations synchronous.

Dry shell slicing at 5bcaa9d4e matched 144 tracked values per layout. Live validation still took 503/393 ms. Extend the disjoint shell to wet cells with strict solid support, and use full-height chunk candidate bounds to prove exclusive ownership. Retain point classification for ambiguous chunks.

After #1634 — replace overlapping radius-three scans at cave commit with a sliced multi-source expansion of the same Manhattan shell. Keep physical validation, ownership checks, mutation and rollback together. Compare the shell to the original predicate and verify generation against both prior layouts. The pre-unload acceptance audit remains a separate cost.

After #1633 — sample highest-priority Pre through lowest-priority Post and consecutive Pre intervals from first eastern admission through final member completion. Compare both forecast schedules, worker overlap and stage peaks. Include harness work in the measurement. No connected-player or production tick guarantee.

After #1632 — time member 5 admission through member 7 interior and surface completion. Compare forecast launch at 5 and 6 in independent worlds on each layout's runner, reversing order between layouts. The extra replay is scoped to this experiment. Check saved generation digests and report total elapsed time separately from the gate. This remains a staged server workload.

After #1631 — start the eastern massif forecast when member 6 begins requesting chunks. Record worker completion independently of polling. Separate remaining work, time at the readiness gate and time to the first loaded approach chunk. No extra travel delay, new tickets or early tile publication. Compare both islands against the serial reference and retain physical water checks.

After #1630 — run one detached forecast worker per staged massif. Capture provider inputs and geometry references on the server, check completion without waiting and publish only complete results. Cancel between tiles on reset. Compare timings with the synchronous 12.4 s runs and verify all water beds, tile reuse and restart. First approach still waits for readiness. No concurrent player load or sustained tick budget claim.

After #1629 — bypass both provider tile caches for the eastern massif interior. Prepare one complete source tile per advance including cave and geology samples. Publish only after completion, consume once by owner, provider, random state and source coordinates, and require no leftovers. Measure maximum step and wall time. Site selection and auxiliary caches remain warm. Acceptance only, no claim of live tick safety.

Packed formation tiles at 3a242a4a4 missed 33 hub and 2 east beds despite complete east coverage. Use finished provider samples and build detached source chunks only for missing interior tiles. Keep the zero-error gate. This synchronous diagnostic does not establish a live tick budget.

Direct provider column fallback cff9c5755 matched 95/95 missing beds on the hub run but took 103 seconds for 2819 samples. Remove that fallback. Use the existing compact density-stage height and depth tiles alone and require complete interior coverage and exact water floors on both layouts.

Cache-only 7c373f2dd matched 2834/3019 and 4586/4586 beds with zero extras or wrong heights, leaving 3331 and 19 interior samples unknown. Probe missing source coordinates with raw provider noise columns before arrival and report their accuracy and cost separately. Noise omits surface rules and cannot establish containment.

After #1628 — forecast eastern massif wet beds before the approach using the western provider cache and the destination footprint. Track unavailable interior samples separately from dry terrain. Compare floor heights and coordinates with physical selection and distinguish matching beds excluded by the survey. No new tickets, generation on cache miss, writes or cold-source guarantee. The approach still requires absent destination ground before movement.

After #1627 — the western quarter of the footprint recovered 671/3019 and 1446/4586 columns. Test a single-datum detached plan on member 7 during staged arrival. Capture top, provider depth, continuous barrier base and clearance once per available chunk. Require exact ordered fill equality before the original install. This still visits every footprint chunk and leaves material selection, persistence and live writes unchanged. Next investigate obtaining equivalent facts before destination generation.

The first two six-stop runs peaked at 17 and 19 resident chunks out of 183 with nonempty geology and unresolved surface water. Compare resident-only enclosed water columns against the complete landscape at the same datum. Defer writes until containment, persistence, and downstream dependencies are established.

After #1626 — move a server distance source across six chunk centers on the unvisited eastern massif. Require new chunk events, partial residency and physical provider terrain at the center. Record elapsed ticks and wall time independently of the subsequent full-footprint survey. Preserve the complete generation, departure, return and restart checks. Water and dependent population currently await the full survey.

After #1625 — collect generator-only evidence before departure. Drop owner-matched ground and completed surface phases on unload for finished regional satellites. Preserve unfinished neighbors, shared provider caches and persisted data. Require no reconstruction of those ground records on return. Exercise one simulated player via the distance manager before restoring test tickets. This does not model a client or a fresh player approach.

After #1624 — require actual NeoForge unload and existing-chunk load events for all eastern proof chunks, plus absence of the ticket footprint before re-entry. Compare block states and quart biomes in the same process, then perform normal regional checks. No interactive tickets, forced saves or client simulation. This measures chunk lifecycle separately from retained application state.

The alternate eastern layout found a birch root in a meadow at (4608, 295, 393). The meadow selector includes super_birch_bees. Count this separately only when the active biome offers that configured choice. Preserve the required birch forest root evidence and zero unexplained roots. Both initial shell surveys had zero missing bottom blocks and zero disjoint adjacent column envelopes.

After #1623 — compare the hub against an eastern catalog derived from ROOT_SEED + 1 on the same provider. Check written perimeter and bottom envelopes before live travel. Record quiescent cache sizes and JVM heap use around staged arrivals. Heap samples include transient allocations. Only skip provably empty sections in detached provider scans. The accepted hub retains its seed-specific hashes.

After #1622 — independent hub runs varied on members 3 and 6. Vanilla BeehiveDecorator shuffles nest candidates using global randomness during seeded cherry placement. Scope deterministic ordering to active hub vegetation. Compare fresh log and nest positions, roots, climate samples, stored biomes and cave-facing geology across independent processes before attributing the variation to this source.

After #1621 — compare exact column classification with direct scalar evaluation. Reuse only nodes independent of Y on the same thread and bit-identical X/Z. Retain per-height occupancy decisions. Measure terrain.realize.materialize and check all eight passage hashes. Audit falling sediment stacks on wet faces during hub acceptance only. Do not change placement without a failing specimen.

After #1620 — reuse provider carver starts within one random state, generator and seed. Preserve order and replay successful predicates before carving each detached target. Require all 289 visits per target to be accounted for, with more hits than misses, alongside existing passage, water and geology checks. Compare stage timings against #1620 before drawing speed conclusions.

After #1619 — measure shared provider cache reuse in regional review with the same 512-entry limit. Collect soil touching newly carved passages, then repair buried dirt after decoration. Early replacement changed the forest moss layout. Preserve the shallow soil layer, protected banks and non-dirt blocks. Verify all eight dry cave shells and pin eastern meadow passage, water and mineral/rock layouts.

After #1618 the regional fixture derives eastern geometry and placement from the catalog seed. Keep profiles and provider windows 2–4. Translate climate controls between corresponding member centers. Initially warm only western terrain. Verify each eastern destination is absent, request at most eight chunks per tick for one destination and finish it before requesting the next. No interactive tickets. Reopen repeats staged loads with generation disabled.

SF-IMP-1526 after #1617 — opt-in regional pair. Replan the same hub 4096 blocks east, publish its three mixed members under unique volume identities 5–7, and reuse profiles 2–4. Keep source windows and geometry seeds matched. Compare each eastern land sample against western temperature and humidity at fixed local relief, exposure and river distance. The server hub fixture covers both clusters on generation and reopen. This is bounded development evidence.

SF-IMP-1526 after #1616 — development-only climate trial. Sample destination Minecraft climate at the island water datum per quart column. Combine humidity and warmth with relative height, normalized rim exposure and nearest retained river distance. The sampler and site cache are transient per member. Rebuild from the saved mask on reopen and compare climate fingerprints and neutral-climate differences. No change to authored ecology meaning or live atmosphere.

#1616 bank correction — the first mixed taiga run changed the final bank fingerprint despite unchanged water, sand and clay. At 30ae14adb all five protected face maps matched their measurements immediately after aquatic placement. Prior end-of-population fingerprints on 0, 2 and 4 included later writes. Pin the hydrology outputs on both boots and compare before/after on generation. Retain the original water masks, clay/sand totals, mineral and passage fingerprints.

SF-IMP-1526 habitat trial after #1615 — derive a six-quart radius around each member's retained provider river columns. Rebuild per member from saved masks on reopen. Trial birch terraces and high meadow on taiga, and flower forest away from the river on birch hills. Keep existing underground, ore, water and surface zoom checks. These development thresholds are provisional.

After #1614 — opt the meadow field into position-aware surface population. Keep primary feature order, append biome-filtered secondary occurrences missing from the primary, and resolve native checks within the origin chunk. Neighbor reads retain the original domain fallback. Verify rooted cherries against the saved local biome on both boots. Features without native biome checks remain primary-only.

SF-IMP-1526 natural cluster — follow seeded biome zoom after member population and repair supplier cells for dry ground through eight blocks above it. Respect other volumes and retained river reads. Compare actual block-position reads on both boots. This bounded development review does not define the eventual sky transition.

SF-IMP-1526 after #1613 — owner reported improved cave contents. Trial a meadow and cherry grove transition on member 3 using the lowered terrain surface at each quart center relative to island water. Preserve retained water reads and underground overrides. Keep the established ore recipe separate. Compare live dry heights, stored biome samples and rooted cherry logs across both boots. Measure roots outside the grove since surface feature selection still samples once per chunk.

SF-IMP-1526 after #1612 — discover local modifications and underground decoration from the resolved biome registry by feature type. Run dry large formations and clusters in passage air only. Select lush vegetation patches through the same ordered registry reader. Check connected supports, actual route clearance and reviewed entrance. Exclude fluid writes and shell replacement. Other feature types require compatible adapters.

SF-IMP-1526 after #1611 — use the zoom-selected biome's registered seagrass placement and check both origin and displaced plant positions. Keep unsafe feature types out of the water buffer. Check bed materials separately from vegetation and retain water and geological gates. Feeder streams retain their existing path.

SF-IMP-1526 after #1610 — map retained surface water through Minecraft's seeded biome zoom before compiling caves. Reserve the selected owner cells for the island land default or an admitted river core. Check all retained water positions on both boots. This excludes feeders, cascades and underground pools.

SF-IMP-1526 — inventory final biome generation steps across stored exposed land samples and player biome queries in retained water and dry passages. Preserve registration order and duplicates. The inventory describes available content only. Execution still needs per-position biome checks, one shared attempt per feature occurrence and origin, and existing phase, ownership and fluid constraints.

SF-IMP-1526 — #1608 shows repeatable geology on the server. Native ore features directly edit section palettes after chunks can already be visible. Capture accepted candidate states, group real differences by destination section, mark changed chunks dirty and publish section packets to tracking players. Server packet replay verifies contents only. In-game visibility requires client observation. Full dripstone clusters, floor/ceiling formations and geological transitions remain future integration work.

SF-IMP-1526 — use registered lush vegetation patch features on connected buried lush cave cells. Skyforge selects broad faces and limits the write buffer to existing air and immediate non-mineral rock. Check support, plant states and moss positions on reopen. No clay pools or new water.

SF-IMP-1526 after #1606 — translate provider lush and dripstone identity into buried cave quarts and use river quarts in retained provider river cores. Keep owner land defaults at shores. Run native placement modifiers in source space before island-specific scans and clearance checks. Audit player biome samples and per-island rock and ore exposures across reopen. Modded cave palettes, surface subregions and ore balance remain open.

SF-IMP-1526 — owner accepted #1605 aquifers after CI and all five server configurations passed. Capture three feature flags per provider biome quart. Skyforge samples eligible cave and pool air, uses registered lichen and blossom settings and bounds native pointed dripstone to ceilings with clearance. Check support, states and masks on reopen. This does not publish new F3 biomes or run unrestricted decoration.

SF-IMP-1526 — owner accepted #1604 dry carvers after five server configurations passed. The next trial transfers roofed provider source water and headroom within solid island shells. Reject pools draining into accepted air, compare wet masks on reopen and preserve the five reviewed dry hashes. No lava or retrofits.

SF-IMP-1526 after #1603 — run biome-configured AIR carvers on detached provider terrain after snapshot capture. Transfer dry rock cuts through the island datum and buffered shell. Count additions, crossing components, contacts and net joins on write. Compare passage hashes on reopen and retain the previous water, terrain and reviewed entrance checks. Wet cavities and ore balance remain deferred.

SF-IMP-1526 — owner found sparse visible ores and little granite at 10c615d95.
Exercise native granite, diorite, andesite and tuff alongside registered ores.
Admit solid rock hosts on owned outer layers while protecting water contacts.
Compare material hashes and directional exposure counts on write and reopen.

SF-IMP-1526 — after the #1601 cave review, run vanilla registered ore features
on eligible fresh hub hosts before vegetation. Retain the established frame
outside the hub. Check all five masks, water, mineral hashes and coal in every
member, plus deep ore presence across the cluster. No Create or custom features.

SF-IMP-1526 — retain dry provider components across each loaded island footprint.
Remove the four-system and 16,384-cell limits. A 32-cell floor removes isolated
noise. Accessibility is a review measurement except for the accepted shrubland
route. Check larger connected systems, dry containment, persisted masks and geology.
Carving still follows water resolution and precedes vegetation.

SF-IMP-1526 — expand #1599 from a cave shell to the natural cluster's authored
shallow interior and deep mass. Preserve the projected mantle, original cave host
roles and physical admission. Check initial writes and compare mineral positions
and identities on reopen, alongside the approved passage and water baselines.
Resource distribution from placed features remains outside this experiment.

SF-IMP-1526 — owner accepted the 732fe605e entrance. Preserve the five passage
masks, mouth, beds and water. Test direct post-surface rock transfer in the
existing three-block cave shell, using the same translation as the dry runs.
Require real changes on write and stable shell fingerprints on reopen.
Placed ore features and island-wide geological replacement remain separate.

SF-IMP-1526 — owner saw convincing chambers at c8a8b41bc, with exploration
and resources still limited. Test natural daylight intersections of the same
provider runs with dry slopes. Require a reversible floor route below cover
on write and reopen. No forced entrance on every island.

SF-IMP-1526 — owner accepted #1597 for starter cluster coherence. The next
review isolates dry noise cavities from each member's own source. Require
at least two members with connected floors, intact shells on write and reopen,
and unchanged #1597 water, bed and central terrain fingerprints. No retrofit.
Owner found the 44aecc776 single pockets too small. Require two members with
at least 2,000 air cells each and a connected walk of 50 steps or more each.

## Natural cluster

For #1514 use the existing Hub planner with a tableland anchor and four
satellites. Align each native source to the nearest chunk origin to the
planned center. Keep local water elevations through save/reopen, verify
dry anchor footing and sample stored surface biomes. The fixture has
disjoint horizontal footprints and one land biome per island. Stacked
water columns and survival traversal are outside this comparison.

## Native river habitat and generation cost

For #1514, retain #1595 center hashes and water layouts. Cache source biome
samples per detached surface build. Preserve river identity for retained
water in the summit development fixture. Sample registered disk radii on
supported wet floors and test natural salmon candidates and local placement
on generation and reopen. No global spawn policy or land biome change.
The accepted CI baseline spent 777 s building provider surfaces and 1,364 s
warming the test footprint. Runner times do not measure live server throughput.

## Native landscape selection — 2026-12-23

For #1514, build on #1594 with a bounded survey of height, rim relief and
nearby slopes. Use one shared 41×41 grid and 24 refinement samples. Check
distinct source centers, mean absolute adjustment of at most 20 blocks per
33×33 center and summit, ordered interior peaks with room for foothills and
full depth on wet core columns. Natural peaks can be off center. Control
water digests remain pinned. New source sites have their own water layouts.
The initial height-only selection exceeded the 65,536-cell native mask limit.
Estimate submerged volume from sampled depths before ranking upland sites.
The exact connected water check and persistence limit remain authoritative.
No drainage simulation or production seed coverage is implied.

## Island landscape profiles — 2026-12-23

For #1514, extend #1593's accepted clearance policy across the summit fixture.
Preserve all water digests and full-depth counts. Check the shared source
heights over 33 by 33 blocks before comparing the three final center heights.
Cover equal-radius policy differences separately in unit tests. The client
comparison varies radius and requested relief together. Broader source
selection, arbitrary footprints and production configuration remain open.

## Valley relief comparison — 2026-12-23

For #1514, build on #1592 with a development-only policy on summit member 1.
Use distance to actual unsupported columns across its bounded footprint, local
water elevation, radius and depth. Compare the previous and adjusted heights
on the same adjacent pairs within 32 blocks of the rim. Require fewer than half
as many steps of five or more blocks, unchanged low banks and water digests,
and all 3,376 previously matched full-depth columns. Review for contour rings
and lost ridge detail before extending to other islands or providers.

## Summit placement and scale — 2026-12-23

The opt-in summit review samples provider heights on a bounded grid and refines a high point. Remap whole detached source chunks before surface projection, excluding live destination structure influence. Three Massif specimens share elevation, Taiga, source coordinates and linear upland scaling. Compare their common 33 by 33 interior and increasing footprint. Keep the lowland and river controls at native scale. Scope excludes general seed selection, structure and cave relocation, and production search performance.

## Proportional relief — 2026-12-22

Owner review found the full-scale mountains disproportionate. Keep the five-landscape flag, seed, water and low banks. Apply a smooth upland profile tied to nominal radius, underside depth and review group after rim blending and before the final height clamp. Restore the standard vertical reservation. Retain raw height evidence separately from profile compliance, compare all five water digests to 2ba555f9c and review upper slope detail, plateauing and silhouette. Landscape selection remains open.

## Five native landscapes — 2026-12-18

The opt-in sfFiveLandscapes fixture transfers all five local provider surfaces, using each suspension elevation plus twelve for water. Spine keeps its approved component. Other members retain all closed supported components. Compare actual depth and core elevation with each detached source, and check the Spine water digest on both boots. Keep the fixed Basin cave, streams and their acceptance gates in the original cluster. No automatic cave relocation or new terrain selection in this comparison.

## Native landscape transfer — 2026-12-18

Spine only. Translate post-surface heights relative to generator sea level minus one. Keep the interior at full scale from 28 blocks inward, retain the authored rim and taper the submerged bed into dry ground. Fill the largest sealed provider component with no feeder. Require owned walls, empty space and a supported floor. Compare all core heights and wet depths against the detached provider after population. Retain earlier saves and independent island controls. This experiment transfers topography only, with existing cluster biome and decoration policy. No outlet, provider cave transfer, or new seed search.

## Provider river profile — 2026-12-18

Reuse the detached noise fill and surface rules. Require matching native water elevations across the Spine route and flood laterally from level reaches within owned grade and support limits. Keep falls and the terminal basin under local control. Spine alone admits up to 8192 stream cells to avoid truncating a provider sheet. Compare native coverage, exact depth and persisted feeder evidence. No general river classification, new fluid simulation or arbitrary seed support.

## Spine river — 2026-12-18

Use a bounded mouth search upstream of the previous rim contact. Prefer wet ground and small cuts during reverse cost search. Form connected shelves and a receiving basin subject to owned support. Reuse feeder persistence, fluid fencing, valley shaping and native aquatic features. Old single-cascade saves retain their stored geometry. The earlier drainage metric now observes modified ground during support checks.

## Spine cascade — 2026-12-18

Bounded development specimen for seed 592850352 only. Select a local provider-wet approach upstream of the #1585 rim witness. Require an owned five-block floor, bank containment and open headroom before cutting. Record the fixed geometry by lip coordinate and check source, falling water and pool ticks on fresh and reopen. No retrofits or exterior water.

## Spine drainage continuity — 2026-12-18

At dd35b869c, 4,533 of 4,555 wet columns could reach a rim by grade, but none of 72 contacts passed full floor support. Measure one, two and four terminal thin columns separately. No interior gaps permitted and no discharge authorized.

Owner observed no obvious defects on #1584. Measure cardinal wet-bed connectivity to exact footprint edges on the fresh server. Compare nonascending paths with drops up to two blocks before and after shaping. Check the formed path again with six owned solid samples per column. Report the longest shortest descent to a rim contact. This does not establish lateral bank clearance or safe discharge into the void.

## Spine drainage relief — 2026-12-17

Previous cuts retained 1,219 of 2,712 provider wet lows on Spine versus 1,543 before cutting. Weight cardinal wet bed pairs within a one-block water level difference using the existing 15×15 halo. Preserve the five-block cut limit, shell, datum, rim fade and single voxelization. Compare complete rings, scoring, steep wet edges and the independent flood survey. Local adjacency does not establish an outlet or full watershed.

## Provider hydrology attribution — 2026-12-17

Fresh server only. Match detached pre-surface water depth, bed biome tags, provider material, projected cap and final motion-blocking surface without leaves. Count four-connected plain dirt patches (large at 64 columns) and compare source and island lows at least one block below eight neighbors at offsets of eight blocks. Exclude incomplete rings from relief comparisons. River and ocean tags describe the source biome at bed height, not flow. This diagnostic does not change terrain.

## Cluster feeder coverage — 2026-12-17

Server generation and reopen at 06efa4476 preserved the 118-step Lobed route with 48 provider-wet steps, 480 water cells and nine blocks of descent. Tableland has 185 lake cells without a stream and Spine is dry. The Lobed route is below the majority-wet threshold for valley shaping. Visual fit remains open.

Use the satellite's existing ground survey and accepted pool before decoration. Route and verify streams by member identity, including fluid ownership, valley floors and reload within the surveyed window. Keep the original pair's cave and water regression checks. This remains a fixed archipelago specimen. Multi-seed runtime, structure siting and province distribution are separate work.

## Cluster-wide surface rollout — 2026-12-16

Fresh server c6375837c retained the full passage, pool, shore and spring. The cave mouth moved to (343, 263, -5). Forest lake area grew from 320 to 372, with a 102-column feeder and 32 valley columns. Pin both feeder footprints exactly and retain the shared 96-column minimum. Basin area is 849 with a 187-column feeder.

Select the tick probe from the connected lake instead of assuming a shoreline coordinate stays wet. Preserve the pre-rollout uncut height reference for rigid cave translation only. The smoothed and eroded terrain still controls actual shell, ownership and water checks.

Apply the accepted continuous projection to every alpha member. Keep Forest free of early bank cuts. Treat grass as a cap and substitute dirt for buried grass in projected profiles and side skins. Check adjacent grass on both boots. The Basin remains anchored at Y 260 with a connected surface, continuous water columns, bounded depth and volume. Exact specimen counts belong in acceptance.

## Cluster surface scoring — 2026-12-16

The first paired projection comparison on 82,823 columns found 710 legacy four-sided pits, zero after continuous projection and 38 after discrete bank cuts. Carry the fraction through erosion too and use the same weighted bed neighborhood for shoulder relief with a local cliff veto. Require final pits, grooves and peaks each below half their legacy pre-cut count per new member for this fixed specimen. This is a regression guard for scoring, not a universal natural-terrain criterion.

In expanded cluster review only, combine the fractional upper boundary and filtered provider relief before discretization for members 2–4. Keep density-limited tops, footprint, vertical clamps and subsequent water cuts authoritative. Fresh acceptance compares authored, legacy projection, composed projection and formed heights across chunk boundaries. Pits have four higher cardinal neighbors, grooves have an opposing higher pair and peaks have an opposing lower pair. These counts include natural extrema. Reopen checks stored results independently.

## Five-member cluster — 2026-12-16

Keep the original two-member controls and extend their planner arc to five. Use per-member elevation limits for early formation on the additional islands. Survey a nine-chunk-wide central window before vegetation and retain at most one closed provider-backed pool per new island. Check stored biome coverage, water and vegetation across reopen. Streams and cave placement remain confined to the original pair. Multi-seed tests cover planning only.

## Early water integration — 2026-12-16

Derive rigid cave translation from pre-erosion relief. Validate shells, ownership and vegetation against finished terrain. The first coupled trial failed cave component validation. With the reference surface separated, the original cave digests returned. The new cap moves the stored biome boundary and stream footprint. Keep the previous Forest, lake and cave controls.

Carry density-stage water depth and bed elevation across the provider height halo. In the alpha Basin only, soften mixed wet/dry shoulders before claims, strata and block writes. Limit cuts to five blocks, taper at the footprint edge and retain clearance above the lake and cap floor. Keep physical pool and channel checks downstream. Native wet margins can include lakes and oceans. This trial does not assign river identities.

## Valley shoulders — 2026-12-15

Require a provider-wet majority along the selected centerline. Scattered wet edges alone triggered four unwanted cuts on the dry Forest reference in the first run.

Translate native dry and wet bed elevations relative to the nearest provider water surfaces. Blend cuts up to four blocks deep across an eight-block shoulder before vegetation. Preserve original biome support and update physical attachment heights. Require three owned support layers, unchanged water masks and stable floor witnesses on reopen. No new fluid writes or generalized watershed claims.

## Hybrid stream depth — 2026-12-15

The first hybrid used depth to guide width but kept level reaches one block deep. Allow up to two extra layers in supported native reaches, bounded by the local lake datum. Use the configured simple seagrass feature only on submerged stream floors. Compare floor and water digests across reopen and pin the Forest water control. Source pools and falling steps remain fenced. Broader valley adaptation and multi-seed coverage remain open.

## Native water geometry — 2026-12-15

Capture continuous provider water depth above each bed before adaptation. Use depth as a route preference and to expand contained shoulders. Execute vanilla seagrass against a buffered lake-only floor view. Require surviving tall plants and measured native widening. Water depth alone cannot distinguish rivers from oceans. Provider valley transplantation, generalized modded features and free flow remain open.

## Stream margins — 2026-12-15

Carry native submerged material keys through the cluster survey. Admit known stable substrates and supported sand or gravel, with local fallbacks. Widen beside single-level sections within confirmed ground. Plant vanilla seagrass in two to four blocks of water with survival and source checks. Native feature placement, evolving flow and general watershed routing remain open. #1573 received a positive route assessment only.

## Surface streams — 2026-12-15

Rank immutable bed snapshots on a worker. Reacquire the loaded window on the server tick, recheck the complete physical pool, and fall back to full physical selection on obstruction. Timers for lake selection now cover the server-side finish only.

Development seed only. Limit placement search to viable depths while keeping full diagnostics. Derive brook elevations from adjacent beds, bound cuts and falls, check support, persist the water mask and exercise its tick fence. Check downhill connectivity and cave continuity across reopen. Existing saves retain their previous water. Dynamic flow and broader seed coverage remain open.

## Two-lake drainage — 2026-12-14

Owner passed #1571. Use the same closed-pool search in two bounded windows. Keep Basin elevation and mask checks for the coupled cave. On new placement only, treat soil floors and deepslate in direct contact with surface water. Compare physical face digests on reopen. Reverse traversal across measured beds reports potential feeder length and drop. It does not establish a catchment or authorize water outside a closed pool. Dry ravine geology, player edits on old saves and generalized rivers stay out of scope.

## Forest lake and trunk protection — 2026-12-14

Keep deterministic virtual feature reads. Check the physical LevelChunk section at leaf commit during vegetation and reject replacement of a tagged log. Audit protected positions after cluster decoration. For the Forest trial, select one closed pool within the loaded western survey window, before vegetation. Require provider majority, depth at most eight, intact walls and two floor blocks. Persist and fence the exact mask separately. These limits belong to this development specimen. Existing saves retain their prior water layout.

## Basin shoreline materials — 2026-12-14

Owner passed the #1569 spring at a7fad3bac. Trial clay on shallow shelves, tuff at the impact and moss on adjacent exposed lips in the development cluster. Replace only confirmed owned stone in the same rollback scope as the cave. Recompute expected materials from saved geometry for dedicated acceptance. No new excavation, water, population replay or changes to existing saves. This palette is a visual trial on one seed.

## Basin spring — 2026-12-14

The owner found the #1568 water natural at 9a8724121. Use the existing cavity to find a roofed vertical run with a continuous rock wall and open opposite side, terminating directly in the accepted pool. Place one source and falling water states. Limit the static tick fence to the saved mask, exercise both fluid types and verify the surrounding air and both dry walks after reopen. No new excavation, dynamic flow simulation, surface lake drain or retrofit. Keep the zigzag entrance redesign open.

## Visible Basin shoreline — 2026-12-13

In the reviewed development cluster, fill the lowest connected two layers of the provider passage where a dry bank and upper walk survive. Distinguish cavity geometry from dry traversal. Water supplies neither footing nor jump clearance. Keep the previous sealed pool, lake and entrance masks and validate source retention after reopen. Access is a fixture check only. Other caves may have no surface access or dry route. Flow, shoreline dressing and entrance redesign remain open.

## Basin underground water — 2026-12-13

At #1566 wider turns helped but the owner still sees the underlying zigzag stairs. Future entrance work should change route selection, with a comparison against natural provider openings. Keep the descent fixed during water trials.

On the development seed only, fill from the lowest cell to halfway up the sealed pocket if its entire footprint lies below lake columns. Require face connectivity and retained air. Persist only the wet subset alongside the original geometry. Exclude the pocket from dry walks and check the shell, sources and tick fence after reopen. Existing dry saves remain dry. This tests static containment only. No hydraulic connection, breach handling or general aquifer behavior is claimed.

## Basin entrance relief — 2026-12-13

Owner accepted the expanded passage on #1565 at 539e32ec6. Preserve its full interior digest 2883260686963591144. Keep the terrain-selected hillside and test flatter bends with asymmetric ledges and variable overhead space. The existing cut remains a fallback if neither radius passes shell and traversal checks. Require the new cut in dedicated acceptance and compare on reopen. Existing saves retain their stored shape.

## Basin passage continuation — 2026-12-13

Extend along connected provider floors at the selected shift, up to 768 additional blocks. Keep complete dry columns. Require eight steps beyond the original reachable floor and verify the path from daylight on reopen. The original cave and entrance hashes remain controls. Preserve existing saves. This tests a continuous passage within one window. Separate cave connections and entrance reshaping remain open.

## Cluster world isolation — 2026-12-13

Owner review of #1563 at fec5df2ea found the provider cave natural and the connection plausible. The descent still feels stair-like. The client opened a vanilla world before the cluster. The saved Forest had very few tree palettes while the Basin retained its vegetation. Preflight could run in a foreign world and retire Forest work without fresh Skyforge ground. Coordinate queues, completion and ground caches survived shutdown. Restrict preflight to the Skyforge generator and clear world state on server stop. The fixed cluster reopen check now requires trunks in at least half the Forest footprint. A fresh dedicated server alone cannot reproduce title-screen transitions. Existing saves are never redecorated.

## Basin provider passage trial — 2026-12-13

[Two boots on #1563](https://github.com/ni-da-ba/skyforge/actions/runs/49159235530) confirmed the median shift of 200, a floor span of 32, 100 connected floor cells and a 76-step modeled walk. The passage and sealed pocket total 835 cells. Lake and biome digests match #1562. The bounded patch can end abruptly inside a wider source cavern. Inspect this visually before generalizing.

The fresh development cluster can select a rigidly translated patch from detached noise fill. Require intact dry columns, a three-block owned shell and a traversable slope. Keep the protected native pocket. If the provider route or slope fails, retain the native carver route. The positive server fixture must demonstrate provider selection and stable cave evidence across reopen. Existing saves retain their cells. Larger networks, other seeds and production admission remain open.

## Provider cave survey — 2026-12-13

Fresh dedicated acceptance observes detached noise fill before surface rules and configured carvers. Five matched vanilla/Tectonic chunks report roofed air by depth, fluids and connected floor span. The separate cluster fixture compares 64×64 windows at chunks (-2,-2) and (22,-4), translating each by its median roof difference and ±16 blocks. Only stone inside the confirmed three-block shell can count. The existing cave, entrance and lake remain protected. Window edges and clipping can create artificial floors, and roofed air includes overhangs. Span measures potential horizontal travel within the sample. It proves neither a safe entrance nor a playable network.

## Automatic Basin access — 2026-12-13

At `1ddb4127b` the [two-boot check](https://github.com/ni-da-ba/skyforge/actions/runs/49140945952) ranked 152 candidates, accepted candidate 61 at (343,262,-6) facing east, and persisted 392 cuts with digest 13841565996924821428. The native passage, biome and lake digests matched #1560. A server-only alternate survey excludes mouths within 16 blocks on both horizontal axes of the winner. It never writes a second tunnel. The search is bounded to the loaded Basin and two native floor endpoints. No viable candidate leaves an interactive world sealed and fails the positive acceptance fixture.

## West entrance traversal accepted — 2026-12-13

The owner confirmed traversal and ordinary-play plausibility at `cd1facae2` on [#1560](https://github.com/ni-da-ba/skyforge/pull/1560). The externally visible regularity of the descent in spectator mode is a deferred comparison point. [Server checks](https://github.com/ni-da-ba/skyforge/actions/runs/49092115453) measured 433 added air cells and a 73-step route from (344,264,-5) to (381,230,-41) across restart, retaining the native cave, lake and biome digests. Keep the authored route as the control. For automatic selection, check the lower boundary as well as the surface, require dry footing and reversible access, and allow no entrance where the shell cannot support one. General placement and lighting quality remain unproved.

## Basin passage — 2026-12-13

[Server evidence](https://github.com/ni-da-ba/skyforge/actions/runs/49081785543) at `779c7be30` found two enclosed components totaling 434 cells, digest 7347758222772247587. The passage connects (370,225,-29) to (381,230,-41) with 74 reachable standing positions and horizontal Manhattan span 23. No cells touch the survey edge. This graph assumes cardinal movement and one-block jumps with clearance. It does not prove player traversal. Keep the 68 submerged-footprint cells dry. Survey access against real slopes and water before permitting an intentional entrance. Keep cursor setup separate from native starts and retain the bounded atomic write for this fixture.

## Dry Basin cavity — 2026-12-13

[Draft #1560](https://github.com/ni-da-ba/skyforge/pull/1560) builds on the accepted lake. [Initial survey](https://github.com/ni-da-ba/skyforge/actions/runs/49073789844) retained the largest enclosed component, 366 cells but none below the pool. [Overlap selection](https://github.com/ni-da-ba/skyforge/actions/runs/49074746856) at `7e043031a` retained a separate 68-cell native component entirely beneath the lake with standing space at (401, 230, -30). Air digest 6676681443942899012 and the lake and stored biome digests survived restart. This proves a dry interior only. Before expanding beyond the fixture, bound the final connectivity and write cost and measure traversable space and window clipping.

## Basin lake and cave integration — 2026-12-12

Owner passed the visual lake placement and vegetation check on [#1559](https://github.com/ni-da-ba/skyforge/pull/1559), seed 592850352. [Two server boots](https://github.com/ni-da-ba/skyforge/actions/runs/49065702634) retained 3,410 static sources in 847 columns at Y260 with mask digest 6091916317942435462 and exposed biome digest 16969913353869300424. Visual underside and player breaches were not independently checked. Preserve both digests when introducing a dry internal native cave before vegetation. Protect confirmed terrain shell and avoid replay on saved chunks. This branch stack does not supersede the general hydrology contracts.

## Earlier cluster review — 2026-12-12

The owner accepted [#1556](https://github.com/ni-da-ba/skyforge/pull/1556) at `6f6c2d32a`. Vegetation and perceived performance improved. The [two-boot server check](https://github.com/ni-da-ba/skyforge/actions/runs/49044252982) matched 3,455 exposed biome samples. Keep this fixed Massif/Basin cluster as the integration baseline. Survey provider water against confirmed pre-decoration ground before considering placement. A height depression cannot establish solid walls, underfloor safety, fluid containment or excavation permission.

Carry these observations into future design reviews without blocking water diagnostics.

- Scale mountain relief and slope against the usable island footprint.
- Inspect rim silhouettes for machined edges when revisiting morphology.
- Check both floors of an ordinary house and flight into open sky when defining local biome transitions. Preserve distinct SkyBiome identity. No cutoff height was chosen.

**Canonical lane:** IMPLEMENTATION  
**Updated:** 2026-10-18 (private-server alpha sequencing override; broader lane inventory below retains its historical milestone detail)
**Repository snapshot observed at migration:** `main@3f300346e598a6bc87a3a1468ec028bdee7eec0b`  
**Highest merged Implementation milestone:** **SF-IMP-0082**  
**SF-IMP-0082 merge:** PR #273, `3c48828924b0cf4ac7f1184c493d60ef605bf84a`

Always verify current `main` before starting work; the snapshot above records the migration point, not a claim that other lanes stopped advancing afterward.

## Owner-approved private-server alpha sequencing — 2026-10-18

Implementation may advance the provider-backed private-server alpha under #1514 without waiting for DR-70 / #754 or completion of the F4 hydrology sequence. The alpha target is a genuinely void Overworld with Skyforge-owned island/cluster/province composition and sky-biome meaning, while vanilla and selected modded providers contribute local terrain and generation inside exact island boundaries.

This is a sequencing exception for the alpha path, not a technical approval of unfinished hydrology or a change to its ownership/safety contract. Keep accepted hydrology and meso-scale semantics available for reuse; defer and classify unfinished F4/multi-reach work against provider evidence. Do not weaken D2, expand excavation/removal authority, delete active work, or close its PRs as part of #1514. Track the provider boundary, void isolation, modded contribution, and classification in that issue.

## Current hydrology boundary — 2026-10-15

Main@9a87e7ecd63ac1ab94106a191aa273d3c91a706b / PR #1489 couples candidate hydraulics into F4A. The owner accepts its F4K specimen only as early proof of concept. Draft PR #1490, under #1452, identifies up to 1.410379951 world units of transverse water-stage distortion introduced by F4E's terrain-relative projection across 55 complete wet cross sections; semantic stage is level. Focused diagnostic run 38828422251 passes. The owner approved a shared world frame on 2026-10-15; the exact-association candidate is now implemented in PR #1490, with initial focused validation passing.

The shared-frame architectural approval is resolved. Integrated run 38830308214 passes bed identity, both integer river connections, no missing centerline samples and 3,928 persisted water voxels. The owner has now approved the distinct ownership-contract change: permit a bounded connected water envelope above old ground, rather than requiring every water cell to replace old solid. The old ceiling clips 219 materialized columns; excavation/normal-capacity correction trials were rejected and archived. PR #1490 now implements exact connected bed-to-stage water intervals above old ground, including non-excavated wet columns, without expanding removal authority. Disconnected peripheral pockets are excluded; foreign compiled-volume envelopes and unrelated solids fail closed. Placement and qualified/read-only tick fencing consume the same water mask. The preceding static-water lifecycle checkpoint passed run 38834808845; expanded-envelope validation is in progress. No new visual handoff yet. Keep exact ownership, removal-only/thickness safety, existing hydraulic benchmark tolerances and dry controls. No backend clamp or solver-special-case patch. See docs/authorship/HYDROLOGY_RIVER_JOIN_CONTINUITY.md. Ignore controller dependencies per owner direction.

## Historical hydrology override — 2026-09-25

DR-70 / #754 is blocked on the hydrology architecture reset in #1084. Do **not** reopen or extend the
retired H6 PR stack.

The latest H6 implementation is preserved at `archive/hydrology-h6-2026-09-25`
(`aa2ac58f15f67c6b64040bea71dfbc4d6a0c43cf`). Its lifecycle, ownership, determinism, and diagnostic
work remain reusable evidence, but its route/footprint-preservation plus backend-reconciliation
strategy is not the active solution.

Implementation must wait for the next Authorship continuous-solution contract, then act as a
discretizer/realizer. Backend correction must be limited to ordinary voxel-quantization-scale
differences; multi-block terrain surgery may not be used to rescue an upstream-invalid river or
basin.

Current authority:
- `docs/authorship/HYDROLOGY_RESET_2026-09-25.md`;
- issue #1084;
- DR-70 product issue #754.

## MERGED / ACCEPTED

The production Minecraft/NeoForge lifecycle has accepted support for:

- adapter/runtime architecture and native surface adaptation;
- exact 3-D terrain ownership and vertically stacked isolation;
- native surface/biome population and idempotent lifecycle;
- native structure candidate admission, support/accommodation, and piece-aware footprints;
- whole-volume physical admission with fail-closed PLANNED/REJECTED behavior;
- non-forcing deferred realization from immutable evidence;
- native + authored cave composition;
- production post-cave interior population: lakes, local modifications, ores, underground decoration, fluid springs;
- generated-fluid provenance/fencing, save/reload, and actual-client reopen;
- current-capability showcase generation and viewer acceptance;
- bounded performance convergence through SF-IMP-0077;
- floating-island native-feature plausibility through SF-IMP-0078/0079.

### Recent accepted performance convergence

SF-IMP-0070 through 0077 established measurement and removed major pathological costs:

- bounded multi-quantum cave catch-up;
- non-candidate terrain fast path;
- exact-volume Y-bounded admission scans;
- admission-aware elimination of doomed direct projection;
- Y-bounded deferred materialization;
- Y-bounded exact first-free/surface queries;
- deferred realization subphase profiling.

The current policy is **do not continue local micro-optimization merely because more milliseconds are available**. Re-profile at realistic exploration scale or when a clear architectural pathology appears.

### Native feature quality: SF-IMP-0078 / 0079

SF-IMP-0078 (PR #228, merge `6e9a5ac87ac1e3599d0598afaab2ce3d530eaf65`) introduced floating-island-aware underground semantics:

- exterior-hidden reads for sensitive underground phases are virtualized as an inert barrier;
- FLUID_SPRINGS use an interior-shell policy while lakes retain broader OWNER_DOMAIN semantics;
- spring descendants cannot escape through the floating-island shell;
- glow-lichen support/exterior-shell plausibility is checked in final world state.

SF-IMP-0079 (PR #236) found the remaining glow-lichen root cause was lifecycle ordering, not density: Minecraft registers multiface growth in VEGETAL_DECORATION, which Skyforge had executed pre-cave. MultifaceGrowthFeature instances are now routed post-cave while preserving original biome feature-list occurrence ordinals.

Accepted stacked evidence recorded:

- final glow lichen lower/upper: 134 / 80;
- max per chunk: 7 / 6;
- unsupported: 0 / 0;
- exterior-shell lichen: 0 / 0;
- pre-cave glow attempts: 0 / 0;
- spring-derived boundary fluid cells: 0 / 0;
- CI, performance, stacked isolation, persistence, and actual-client reopen PASS.

Issue #193 is closed. No arbitrary lichen density cap was required.


### SF-IMP-0080 — legible persistent land-biome ecology

SF-IMP-0080 (PR #248, merge `e721b512d7aaf402d671b8d0c72db802f9bd0912`) is **MERGED / ACCEPTED** and closes issue #194.

The accepted implementation keeps the compact river/dripstone showcase as the technical cave/interior authority and adds a separate human-facing forest/taiga ecology world. The accepted path uses native-surface adaptation, whole-volume physical admission, deferred stable-chunk catch-up, exact-volume native surface population, durable biome presentation, persistence, and mutation-inert actual-client reopen.

Final machine evidence on the accepted land-backed fixture included:

- lower FOREST / upper TAIGA physical admission: **361 / 361 observed and required chunks each**, both ADMITTED;
- lower forest: **172** populated chunks, **1376** feature attempts, **339** successes, **37,684** substrate samples, **27,818** grass samples, **8,224** logs, **74,908** leaves, and **1,881** surface plants;
- upper taiga: **178** populated chunks, **1602** feature attempts, **402** successes, **39,077** substrate samples, **28,941** grass samples, **10,307** logs, **77,023** leaves, and **1,744** surface plants;
- distinct forest/taiga native feature identity: true;
- pending terrain catch-up: **0**;
- pending biome presentation: **0**;
- durable biome presentation: true;
- mutation-inert actual-client reopen: PASS;
- repository CI, existing showcase acceptance, dedicated ecology acceptance, and SF-IMP-0070 performance characterization: PASS on the synchronized integration head before merge.

The required human #194 gate explicitly passed. The reviewer reported that both ecosystems were clearly legible and visually strong, with plausible vegetation attachment, meaningful forest/taiga distinction, and correct persistence across reopen.

A separate non-blocking presentation limitation was observed: moving a short distance away from the terrain can return the client-visible biome to BASE_WORLD ambience. This matches the intentionally narrow SF-IMP-0058 immediate-surface quart contract and is tracked as **issue #261**; it does not reopen #194 or weaken SF-IMP-0080 ecology acceptance.


### SF-IMP-0081 — first exact AUTH-0083 production morphology Minecraft carrier

SF-IMP-0081 (PR #265, merge `bac972eb7e8d772a250d292602e109428d06514a`) is **MERGED / ACCEPTED** as the first issue #214 Minecraft morphology tranche.

The accepted carrier preserves exact AUTH-0083 member `builtin-massif-small-seed-skyforge`: canonical Skyforge seed, SMALL scale, built-in Massif provider, full bounded detail, full provider secondary morphology, and provider-neutral `SkyIslandMorphologySpecCompiler` compilation. Minecraft changes only suspension Y by an integer translation; the adapter proves the translated discrete support is a pure Y shift of the source specimen.

Accepted implementation evidence:

- translated suspension: **Y=216**;
- exact integer support bounds: **X -184..184, Y 96..301, Z -162..162**;
- exact support: **89,859** occupied integer X/Z columns within **281,961** certified scan columns;
- physical admission: **ADMITTED, 528 / 528 observed/required chunks**;
- pending catch-up: **0**;
- sampled top/underside claims: **1,400**;
- stored top / air above: **1,400 / 1,400**;
- stored underside / air below: **1,400 / 1,400**;
- exact height mismatches: **0**;
- land-top samples: **1,343**;
- grass-top samples: **1,014**;
- sampled top range: **Y 217..301**;
- deterministic sampled geometry digest: **11910236061391333683**;
- mutation-inert actual-client reopen reproduced the same samples and identical digest;
- exact synchronized repository build, current showcase, ecology, performance, retained Content/C16 wireless, and dedicated Massif acceptance all PASS.

The first #214 human review explicitly passed the carrier/morphology-system gate: the pure island morphology and underside looked strong and coherent in-engine. This does **not** close issue #214; the broader family/seed/scale/hybrid/regional atlas remains required.

A non-blocking gameplay-quality observation was recorded: this particular Massif felt notably lumpy, with frequent rises and falls that may not feel ideal for on-foot traversal. That is tracked separately as **issue #267** and should be evaluated across seeds/scales/families before retuning. It does not weaken SF-IMP-0081 acceptance.


### SF-IMP-0082 — remaining built-in production morphology atlas

SF-IMP-0082 (PR #273, merge `3c48828924b0cf4ac7f1184c493d60ef605bf84a`) is **MERGED / ACCEPTED** and closes issue #269.

The accepted implementation generalizes the SF-IMP-0081 exact Minecraft carrier across the remaining AUTH-0083 SMALL / seed-skyforge built-ins:

- `builtin-tableland-small-seed-skyforge`;
- `builtin-spine-small-seed-skyforge`;
- `builtin-basin-small-seed-skyforge`;
- `builtin-lobed-small-seed-skyforge`.

The carrier preserves canonical member IDs, seed, SMALL scale, built-in provider identity, full bounded detail, full provider secondary morphology, and provider-neutral production compilation. Minecraft relocation is a proven pure integer-Y translation.

Accepted exact support / persistence evidence:

- Tableland: **440 / 440** admitted chunks, **1,244** sampled claims, **1,244 / 1,244** stored top/underside boundaries before and after actual-client reopen, zero height mismatches, digest **3828864144689447643**;
- Spine: **442 / 442** admitted chunks, **972** sampled claims, identical top/underside persistence, zero height mismatches, digest **724610389118588620**;
- Basin: **440 / 440** admitted chunks, **1,226** sampled claims, identical top/underside persistence, zero height mismatches, digest **8434138988482785295**;
- Lobed: **484 / 484** admitted chunks, **1,291** sampled claims, identical top/underside persistence, zero height mismatches, digest **12532817239739983832**;
- pending catch-up: **0** for every carrier;
- explicit acceptance warmup footprint equals each exact physical-admission footprint;
- repository build, performance characterization, technical showcase, ecology showcase, retained Massif, and retained current Content regressions all PASS on the synchronized merge head.

The tranche also exposed and fixed one concrete backend representation defect. A one-voxel Tableland fringe at **(-163, 160, -19)** could inherit an unsupported falling native surface block and disappear by reopen. Native surface adaptation now copies a `FallingBlock` only when the exact Skyforge materialization has solid support immediately below; otherwise the stable original Skyforge surface representation is retained. This preserves ADR-0041's invariant that native surface adaptation must not erase authoritative Skyforge occupancy without defining a broader beach/shore policy.

The required human #214 review passed. All four new families were coherent and visibly distinguishable in Minecraft; no silhouette or underside blocker was identified.

Two non-blocking tuning questions remain deliberately separate from carrier correctness:

- **#267:** the reviewed Massif has frequent rises/falls and may be too locally lumpy for comfortable traversal;
- **#283:** the reviewed Tableland remains closer to Massif than ideal because both SMALL / seed-skyforge specimens are highly hilly and vertically variant.

Do not tune from one specimen. The next accepted direction is to complete the AUTH-0083 built-in multi-seed/multi-scale matrix first.

## Architectural invariants

- BASE_WORLD generation and Skyforge exact ownership remain distinct domains.
- Physical admission is separate from generation-domain isolation.
- PLANNED exact volumes fail closed; REJECTED volumes do not mutate/populate.
- Exact-volume operations do not borrow stacked/foreign volume terrain.
- Deferred catch-up does not force arbitrary future chunks into generation.
- Mutable generation regions/chunks are not retained as durable deferred evidence.
- Population remains deterministic/idempotent and phase-ordered.
- Native fluids retain provenance and cannot cross unauthorized ownership/boundary policy.
- Minecraft/NeoForge types stay out of backend-neutral modules unless a genuinely neutral abstraction is established first.
- Native Minecraft behavior is reused where plausible, but floating-world topology requires explicit domain-aware read/write semantics.
- Vanilla springs are not authored waterfalls/hydrology.

## Current cross-lane dependencies

Read [CROSS_LANE_CONTRACTS.md](CROSS_LANE_CONTRACTS.md). Most important near-term dependencies:

- Authorship morphology stack must be brought through the production lifecycle rather than beautifying the compact showcase specimen.
- AUTH-0086 is now merged/accepted (PR #241, merge `a55e500c86f0baf910af809985956ac398742706`); authored Minecraft channel/waterfall realization may consume that intent contract when it reaches priority, without inventing a second planner.
- Content structure/progression requirements should use generic realization contracts.

## IN PROGRESS

### SF-IMP-0084 — AAL 0.6.2 pinned-stack adapter feasibility

Issue **#441** has trusted exact released-artifact evidence for AAL `0.6.2`: Modrinth
`maven.modrinth:73ZXeRfx:EgPi4wq9`, SHA-256
`b966fe666212da694ef19b292516643081b402c0af18549f94152dd387cc268e`. Current main retains Minecraft
`1.21.1`, NeoForge `21.1.249`, Create `6.0.10+mc1.21.1`, Sable `2.0.5+mc1.21.1`, and Create
Aeronautics `1.3.2+mc1.21.1`.

SF-IMP-0084 now has an isolated `aalValidation` source set and an ordinary-`check`
`sfImp0084AalValidation` gate. CI must resolve only that source set's AAL plus retained flight
classpath, compile/link it, verify the immutable SHA-256, and verify the exact released class surfaces
reported in issue evidence. AAL remains absent from production and ordinary development runtime
configurations. No generated-route fixture or direct adapter source is present: the trusted handoff
names public types/high-level signatures but does not provide sufficient exact packages and parameter
types to compile direct API calls without guessing.

**Stage 3 remains PROVISIONAL pending CI evidence.** A resolution, compile, checksum, or class-surface
failure is the concrete compatibility boundary. Only a passing CI gate with exact callable signatures
may authorize the next minimal direct-public-API specimen; it must still stop at player-only binding,
unsafe/internal access, or inability to keep canonical Skyforge identity independent. See
[`sf-imp-0084-aal-pinned-stack-feasibility-v0.1.md`](../design-audit/sf-imp-0084-aal-pinned-stack-feasibility-v0.1.md).

SF-IMP-0083/#358 and its morphology gates remain separate.


### SF-IMP-0083 — AUTH-0083 built-in seed/scale Minecraft matrix

Issue **#284** remains a separate morphology milestone; it is not the current alpha routing while #1514 is active.

Complete the remaining **20** built-in AUTH-0083 specimens in Minecraft:

- MEDIUM scale at `seed-min`, `seed-zero`, and `seed-skyforge` for Massif, Tableland, Spine, Basin, and Lobed;
- LARGE scale at `seed-skyforge` for all five families.

The five SMALL / `seed-skyforge` members are already accepted through SF-IMP-0081/0082.

First profile exact integer support bounds and finite chunk footprints for all remaining members before choosing runtime packaging. Prefer evidence-driven grouped atlases or another bounded reusable lifecycle over blindly spawning a 20-client CI matrix.

Preserve exact AUTH-0083 member IDs, seeds, scales, provider identities, full bounded detail, full secondary morphology, provider-neutral compilation, objective admission/persistence gates, and human #214 review.

This tranche is the evidence gate for **#267** and **#283**. Do not retune Massif or Tableland until multiple seeds/scales show whether the observed lumpiness/family similarity is systemic.

## Earlier morphology sequence — retained for later

This sequence remains valid background, but the owner-approved #1514 private-alpha pilot takes routing priority while active.

1. **Production morphology era / #214.** SF-IMP-0081/0082 have accepted all five SMALL / seed-skyforge built-in carriers. SF-IMP-0083 / #284 now completes the remaining 20 built-in AUTH-0083 seed/scale specimens before hybrids/provider composition and AUTH-0084 regional contexts. Preserve reference member/context IDs in Minecraft evidence.
2. Add representative hybrids/provider composition, secondary morphology, bounded local detail, and regional/cluster composition through the current lifecycle.
3. Connect authored materials/geology and then authored hydrology to concrete Minecraft realization.
4. Reintegrate structures into the newest exact-volume lifecycle across surface, embedded, cliff/underside, detached, settlement/network, and structure-seeded modes.
5. Converge on the deterministic Bootstrap Province vertical slice.

Deprioritized performance follow-up: issue #219 (canonical nearest-first surface discovery) is valid but should only be revived if realistic-scale profiling shows surface discovery is again material.

## Known hazards / technical debt

- The compact current showcase is a technical cave/interior specimen and visually poor; do not make it the de facto ecology or production-morphology authority.
- SF-IMP-0080 established that changing the compact specimen's biome/base representation alone is insufficient for legible land ecology; its failed prototype produced soil but no grass/logs/leaves/plants. Reuse a topology that native land ecology can actually inhabit rather than increasing feature density.
- Issue #261 records a non-blocking flight/ambient-presentation limitation: exact-volume biome presentation currently ends close to the owned surface and may fall back to BASE_WORLD ambience a short distance away. Do not solve this by claiming whole native biome columns.
- Surface material mapping in technical fixtures can remain simple (for example generic dirt mantle); production geology/material roles are not yet fully realized.
- Native Minecraft feature assumptions are grounded in ordinary solid worlds; new phases must be audited for floating-domain read/write assumptions as they are introduced.
- README/current-runtime capability prose may lag the current SF-IMP boundary. This state file is canonical for lane status; architecture/review docs remain useful for the specific boundary they describe.
- Production performance has improved greatly in the torture fixture but still needs realistic exploration-scale validation later.
- Structure support was proved earlier but has not yet been fully reintegrated into the newest production exact-volume population lifecycle.
- Underside morphology is a first-class requirement; the SMALL / seed-skyforge review passed across all five built-in families, but multiple seeds/scales must still test whether primary+detail underside vocabulary remains sufficient.
- Issue #267 tracks a non-blocking Massif traversal-quality concern: repeated local rises/falls may be too lumpy for comfortable on-foot exploration. Issue #283 separately tracks Tableland-vs-Massif family separation. Do not retune either family from one specimen; SF-IMP-0083 provides the required multi-seed/multi-scale evidence.

## Verification procedures

Primary automated authorities:

- repository CI workflow;
- `SF-IMP-0070 Performance Characterization` workflow for regression/performance evidence;
- `Skyforge Showcase Acceptance` including persisted actual-client reopen;
- targeted unit tests for the modified lifecycle/domain policy.

Useful local Gradle entry points include:

```text
:skyforge-neoforge-1211:sfImp0070PerformanceVerify
:skyforge-neoforge-1211:showcaseViewerVerify
:skyforge-neoforge-1211:showcaseEcologyPrepareVerify
:skyforge-neoforge-1211:showcaseEcologyViewerVerify
:skyforge-neoforge-1211:launchShowcase
:skyforge-neoforge-1211:launchShowcaseEcology
```

Use `--no-configuration-cache` for the showcase/dev runs where the project marks ModDev orchestration incompatible with configuration cache.

Do not merge behavioral worldgen changes on a stale integration base: verify exact PR head/base and rerun current-main gates when `main` advances.

## MANUAL VERIFICATION REQUIRED

### #214 — production morphology visual atlas

This becomes the principal morphology-quality gate after representative production families reach Minecraft. Required review includes distant silhouette, above/top-down, rim/approach, section, below/underside, and actual flight around/beneath the island.

Do not declare production morphology aesthetically accepted before this human gate.

## Immediate recommended next work — 2026-10-19

Continue the owner-authorized provider-backed alpha pilot in issue #1514. The active implementation stack is #1518 (vanilla void base), #1522 (Tectonic A/B), #1533 (provider surface rules), #1535 (local review client), plus #1519/#1532/#1537 for modded biome contribution and #1525 for SkyBiome persistence.

The Tectonic A/B machine artifact passes, but the owner's latest treatment review still spawned away from the island and found a visually scuffed surface. Keep the local spawn and surface-quality gates open; diagnose from the review-client log before changing generation behavior. The live provider-biome distribution run must also finish with evidence before changing its configured target or search scope.

Preserve the #1514 disposition: exact-volume ownership and accepted hydrology safety invariants remain; provider hydrology is a local proposal subject to Skyforge admission; unfinished F4/multi-reach production work, broad DR-70 completion, and the full morphology atlas are not prerequisites. Do not delete or close those separate work lines. Reassess the smallest next playable-province gap after the provider and SkyBiome acceptance gates yield evidence.
