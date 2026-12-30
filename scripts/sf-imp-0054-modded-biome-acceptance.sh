#!/usr/bin/env bash
set -euo pipefail

server_dir="skyforge-neoforge-1211/run-sf-imp-0054-modded-biome-server"
acceptance_dir="skyforge-neoforge-1211/build/acceptance/sf-imp-0054-modded-biome"
server_result="$acceptance_dir/server.properties"
reopen_result="$acceptance_dir/reopen.properties"
reopen_summary="$acceptance_dir/reopen-summary.properties"
server_task_log="sf-imp-0054-modded-biome-server-task.log"
reopen_task_log="sf-imp-0054-modded-biome-reopen-task.log"
server_pid=""
export ORG_GRADLE_PROJECT_sfFiveLandscapes=false
export ORG_GRADLE_PROJECT_sfSummitScale=false
export ORG_GRADLE_PROJECT_sfNaturalCluster=false
case "${SF_BIOME_FIXTURE:-paired}" in
  paired) export ORG_GRADLE_PROJECT_sfAlphaCluster=false ;;
  cluster) export ORG_GRADLE_PROJECT_sfAlphaCluster=true ;;
  landscapes) export ORG_GRADLE_PROJECT_sfAlphaCluster=true ORG_GRADLE_PROJECT_sfFiveLandscapes=true ;;
  summits) export ORG_GRADLE_PROJECT_sfAlphaCluster=true ORG_GRADLE_PROJECT_sfFiveLandscapes=true ORG_GRADLE_PROJECT_sfSummitScale=true ;;
  hub|east) export ORG_GRADLE_PROJECT_sfAlphaCluster=true ORG_GRADLE_PROJECT_sfFiveLandscapes=true ORG_GRADLE_PROJECT_sfSummitScale=true ORG_GRADLE_PROJECT_sfNaturalCluster=true ORG_GRADLE_PROJECT_sfRegionalPair=true ;;
  *) echo "Unknown biome fixture" >&2; exit 2 ;;
esac

mkdir -p "$server_dir" "$acceptance_dir"
rm -f "$server_result" "$reopen_result" "$reopen_summary"
printf 'eula=true\n' > "$server_dir/eula.txt"
cat > "$server_dir/server.properties" <<'EOF'
level-name=sf-imp-0054-modded-biome
level-seed=592850352
level-type=skyforge:development
online-mode=false
enforce-secure-profile=false
spawn-protection=0
gamemode=creative
difficulty=peaceful
view-distance=2
simulation-distance=3
max-tick-time=0
max-players=1
server-port=25565
server-ip=127.0.0.1
EOF

cleanup() {
  status=$?
  set +e
  if [[ -n "$server_pid" ]]; then
    kill -TERM -- "-$server_pid" 2>/dev/null || true
    sleep 2
    kill -KILL -- "-$server_pid" 2>/dev/null || true
    wait "$server_pid" 2>/dev/null || true
  fi
  if [[ "$status" -ne 0 ]]; then
    if [[ -n "${SF_CONNECTED_ROUTE:-}" ]]; then
      ls -l "$SF_CONNECTED_ROUTE"
      grep -E 'Connected route signal|CLIENT FAIL|Disconnected|Description:' sf-imp-0054-connected-client.log || true
    fi
    for log in "$server_task_log" "$reopen_task_log" "$server_dir/logs/latest.log" sf-imp-0054-connected-client.log; do
      if [[ -f "$log" ]]; then echo "--- $log ---"; tail -n 180 "$log"; fi
    done
  fi
  return "$status"
}
trap cleanup EXIT

launch_server() {
  local task="$1"
  local task_log="$2"
  local limit=28m started=$SECONDS next_sample=1200 pid
  # Independent native sites lose the shared summit's source chunk reuse.
  # Keep reopen and the other fixtures on their original deadlines.
  if [[ "$ORG_GRADLE_PROJECT_sfSummitScale" == true && "$task_log" == "$server_task_log" ]]; then
    limit=40m
  fi
  setsid bash -c 'exec timeout "$2" ./gradlew "$1" --no-daemon --stacktrace' _ "$task" "$limit" \
    >"$task_log" 2>&1 &
  server_pid=$!
  while kill -0 "$server_pid" 2>/dev/null; do
    if [[ -n "${SF_CONNECTED_ROUTE:-}" && -f "$SF_CONNECTED_ROUTE/ready" && ! -f "$SF_CONNECTED_ROUTE/launched" ]]; then
      touch "$SF_CONNECTED_ROUTE/launched"
      echo "Joining the generated hub before regional travel"
      (
        until [[ -f "$SF_CONNECTED_ROUTE/landing" ]]; do sleep 1; done
        sleep 15
        if [[ ! -f "$SF_CONNECTED_ROUTE/complete" ]]; then
          for jvm in $(jcmd -l | awk '/BootstrapLauncher|DevLaunch|ModLauncher/ {print $1}'); do
            timeout 8s jcmd "$jvm" Thread.print | grep -A40 '"Server thread"' || true
          done
        fi
      ) >"$acceptance_dir/route-threads.log" 2>&1 &
      sampler=$!
      (cd "$client_root" && LIBGL_ALWAYS_SOFTWARE=1 timeout 12m xvfb-run -a ./gradlew \
        :skyforge-neoforge-1211:runModdedBiomePopulationJoinClient --no-daemon --no-configuration-cache --stacktrace) \
        >sf-imp-0054-connected-client.log 2>&1 || { cat "$acceptance_dir/route-threads.log"; kill "$sampler" || true; return 1; }
      kill "$sampler" 2>/dev/null || true
      cp "$client_root/$acceptance_dir/client.properties" "$acceptance_dir/client.properties"
      cat "$acceptance_dir/client.properties"
      grep -Fxq 'status=PASS' "$acceptance_dir/client.properties"
      grep -Fxq 'connectedStops=6' "$acceptance_dir/client.properties"
      grep -Fxq 'clientFinishedChunks=11' "$acceptance_dir/client.properties"
    fi
    if [[ "$limit" == 40m ]] && (( SECONDS - started >= next_sample )); then
      echo "Summit generation at ${next_sample}s"
      ps -C java -o pid,etime,time,rss,pcpu || true
      while read -r pid; do
        timeout 10s jcmd "$pid" Thread.print > "$acceptance_dir/threads-$next_sample-$pid.txt" || true
        grep -E 'Server thread|io.github.nidaba.skyforge' "$acceptance_dir/threads-$next_sample-$pid.txt" | head -n 30 || true
      done < <(jcmd -l | awk '/BootstrapLauncher|DevLaunch|ModLauncher/ {print $1}')
      next_sample=$((next_sample + 420))
    fi
    if grep -Eq 'ReportedException: Exception generating new chunk|SKYFORGE AUTOMATED ACCEPTANCE SERVER FAIL' "$task_log"; then
      echo "Fatal server failure during $task" >&2
      return 1
    fi
    sleep 5
  done
  if ! wait "$server_pid"; then
    cat "$task_log"
    return 1
  fi
  server_pid=""
}

verify_server_result() {
  local result="$1"
  test -f "$result"
  grep -Eq '^status=PASS$' "$result"
  grep -Eq '^tectonicLoaded=true$' "$result"
  grep -Eq '^lithostitchedLoaded=true$' "$result"
  grep -Fq 'tectonicConfigVerified=true' "$result"
  grep -Fq 'selectedUpperBiome=biomesoplenty\:rocky_shrubland' "$result"
  if [[ "$ORG_GRADLE_PROJECT_sfNaturalCluster" == true ]]; then
    grep -Eq '^hubDrySpawn=' "$result"
    local restored
    restored=$(sed -n 's/^travelChunks=//p' "$result")
    [[ "$restored" =~ ^[1-9][0-9]+$ ]] || return 1
    for field in Unloaded Restored Matched; do
      grep -Fxq "travel${field}=$restored" "$result"
    done
    grep -Eq '^travelUnloadTicks=[1-9][0-9]*$' "$result"
    grep -Eq '^travelReturnTicks=[1-9][0-9]*$' "$result"
    grep -Eq '^travelProximityChunks=[1-9][0-9]*$' "$result"
    grep -Eq '^travelProximityTicks=[1-9][0-9]*$' "$result"
    if [[ "$result" == "$server_result" ]]; then
      grep -Fxq "travelReleasedGround=$restored" "$result"
      grep -Fxq 'approachStops=6' "$result"
      grep -Eq '^approachWaterResident=[1-9][0-9]*$' "$result"
      grep -Fxq 'partialWaterSamples=4' "$result"
      grep -Eq '^partialWaterConfirmed=[0-9]+$' "$result"
      grep -Eq '^partialWaterTotal=[1-9][0-9]*$' "$result"
      grep -Eq '^forecastExact=[1-9][0-9]*$' "$result"
      grep -Eq '^earlyCavePairs=[1-9][0-9]*$' "$result"
      grep -Eq '^earlyCaveCarvers=[1-9][0-9]*$' "$result"
      grep -Eq '^tickPeakmember7WetWriteUs=[1-9][0-9]*$' "$result"
      grep -Eq '^member7PoolSurveyUs=[1-9][0-9]*$' "$result"
      grep -Eq '^member7PoolWaitUs=[0-9]+$' "$result"
      grep -Eq '^member7PoolSealUs=[1-9][0-9]*$' "$result"
      grep -Eq '^earlyCaveSeamCells=[1-9][0-9]*$' "$result"
      awk -F= '/^earlyCaveCells=/ {cells=$2} /^earlyCaveReused=/ {reuse=$2}
               /^earlyCaveCarved=/ {carved=$2} /^member7PassageCells=/ {total=$2}
               /^earlyCaveBatches=/ {batches=$2} /^earlyCaveLateDry=/ {late=$2}
               END {exit !(carved>0 && batches==carved && cells>0 && reuse==cells && late~/^[0-9]+$/ && cells+late==total+0)}' "$result"
      for phase in ReturnAudit member7Search member7Shell member7Install member7Commit member7Validate member7EarlyCheck member7Boundary member7DryCheck member7Write member7Habitat member7Soil member7Plants member7Publish; do
        grep -Eq "^tickPeak${phase}Us=[1-9][0-9]*$" "$result"
      done
      grep -Fxq "regionalLaunch=${SF_FORECAST_START:-5}" "$result"
      for phase in Active Concurrent Interval; do
        for metric in Count P50Us P95Us P99Us P100Us Over50 Over100 Over250 Over1000; do
          grep -Eq "^tick${phase}${metric}=[0-9]+$" "$result"
        done
      done
      grep -Fxq "populationAdaptive=${SF_ADAPTIVE_POPULATION:-false}" "$result"
      grep -Eq '^tickExploreWorstStep=.+' "$result"
      if [[ "${SF_ADAPTIVE_POPULATION:-false}" == true ]]; then
        grep -Eq '^tickPeakmember7SitesUs=[1-9][0-9]*$' "$result"
        for ordinal in 5 6 7; do
          grep -Eq "^member${ordinal}ZoomBatches=[1-9][0-9]*$" "$result"
          for stage in Interiors ZoomScan Palette; do
            grep -Eq "^tickPeakmember${ordinal}${stage}Us=[1-9][0-9]*$" "$result"
          done
        done
      fi
      for phase in WaterCheck WaterFill WaterBiome WaterBed WaterBanks; do
        grep -Eq "^tickPeakmember7${phase}Us=[1-9][0-9]*$" "$result"
      done
      awk -F= '/^tickExploreCount=/ {e=$2} /^tickActiveCount=/ {a=$2} /^tickApproachCount=/ {p=$2}
               /^populationProcessed=/ {n=$2} /^populationBatches=/ {b=$2} /^populationLargest=/ {m=$2}
               /^populationAdaptive=/ {cap=($2=="true"?6:2)}
               END {exit !(a==e && p>0 && p+0<=e+0 && b>0 && m>0 && m+0<=cap && n+0>=b+0 && n+0<=b*m)}' "$result"
      awk -F= '/^tickActiveCount=/ {a=$2} /^tickConcurrentCount=/ {c=$2} /^tickIntervalCount=/ {i=$2}
               END {exit !(a>1 && c>0 && c+0<=a+0 && i+1==a)}' "$result"
      awk -F= '/^regionalFinished5Us=/ {a=$2} /^regionalFinished6Us=/ {b=$2}
               /^regionalDemandUs=/ {d=$2} /^regionalFinished7Us=/ {c=$2}
               END {exit !(a>0 && b+0>a+0 && d+0>=b+0 && c+0>d+0)}' "$result"
      grep -Eq '^forecastMaxStepUs=[1-9][0-9]*$' "$result"
      grep -Eq '^forecastMaxServerUs=[1-9][0-9]*$' "$result"
      for field in Lead Overlap Remaining Spare Gate; do
        grep -Eq "^forecast${field}Us=[0-9]+$" "$result"
      done
      awk -F= '/^forecastLeadUs=/ {lead=$2} /^forecastOverlapUs=/ {overlap=$2}
               /^forecastRemainingUs=/ {remaining=$2} /^forecastSpareUs=/ {spare=$2}
               /^forecastGateUs=/ {gate=$2} /^forecastUs=/ {total=$2}
               /^approachDemandToFirstUs=/ {first=$2}
               END {exit !(overlap>0 && remaining*spare==0 && gate+0>=remaining+0 && first+0>=gate+0 &&
                           lead-overlap-spare>=0 && lead-overlap-spare<=1 &&
                           total-overlap-remaining>=0 && total-overlap-remaining<=1)}' "$result"
      awk -F= '/^forecastServerChecks=/ {checks=$2} END {exit !(checks>2)}' "$result"
      awk -F= '/^forecastGenerated=/ {generated=$2} /^forecastReused=/ {reused=$2}
               /^forecastSteps=/ {steps=$2} /^approachFootprint=/ {all=$2}
               END {exit !(generated>0 && generated+0<=all+0 && reused==generated && steps+0>=generated+0)}' "$result"
      for field in Unknown Missed WrongFloor Extra MatchingBedExcluded; do
        grep -Fxq "forecast${field}=0" "$result"
      done
      awk -F= '/^forecastColumns=/ {pred=$2} /^partialWaterTotal=/ {actual=$2}
               /^forecastExact=/ {hits=$2} /^forecastWrongFloor=/ {wrong=$2}
               /^forecastExtra=/ {extra=$2} /^forecastMissed=/ {missed=$2}
               END {exit !(hits+wrong+missed==actual && hits+wrong+extra==pred)}' "$result"
      grep -Eq '^plannedWaterGeometryUs=[1-9][0-9]*$' "$result"
      grep -Eq '^plannedWaterWaitTicks=[0-9]+$' "$result"
      awk -F= '/^plannedWaterBlocks=/ {planned=$2} /^member7Water=/ {actual=$2}
               END {exit !(planned>0 && planned==actual)}' "$result"
      awk -F= '/^plannedWaterEarly=/ {early=$2} /^plannedWaterTiles=/ {tiles=$2}
               /^approachFootprint=/ {all=$2} /^plannedWaterColumns=/ {planned=$2}
               /^partialWaterTotal=/ {actual=$2}
               END {exit !(early>0 && early+0<tiles+0 && tiles==all && planned==actual)}' "$result"
      for field in Fresh CenterBlocks GeologySamples Ticks Millis; do
        grep -Eq "^approach${field}=[1-9][0-9]*$" "$result"
      done
      awk -F= '/^approachPeak=/ {peak=$2} /^approachFootprint=/ {all=$2}
               END {exit !(peak>0 && peak<all)}' "$result"
      grep -Eq '^travelReleasedPhases=[1-9][0-9]*$' "$result"
    else
      grep -Fxq 'travelReleasedGround=0' "$result"
      if grep -q '^approachStops=' "$result"; then return 1; fi
      grep -Fxq 'travelReleasedPhases=0' "$result"
    fi
    if [[ "$SF_BIOME_FIXTURE" == hub ]]; then
      grep -Fxq 'member6PassageHash=1066002857' "$result"
      grep -Fxq 'member6VolumeHash=7807652546517878820' "$result"
      grep -Fxq 'member6VolumeRockHash=2357237279159924396' "$result"
      grep -Fxq 'member6WaterDigest=377838760886989127' "$result"
      grep -Fxq 'member5PassageHash=127098327' "$result"
      grep -Fxq 'member7PassageHash=994594047' "$result"
    else
      grep -Eq '^member6WaterDigest=[0-9]+$' "$result"
      if grep -Fxq 'member6WaterDigest=377838760886989127' "$result"; then return 1; fi
      grep -Fxq 'member7InventoryMeadowBirch=1' "$result"
    fi
    test "$(grep -Ec '^member[0-7]DeepDirtFaces=0$' "$result")" -eq 8
    test "$(grep -Ec '^member[0-7]BedFallingFaces=[0-9]+$' "$result")" -eq 8
    grep -Eq '^member[0-7]BedFallingFaces=[1-9][0-9]*$' "$result"
    if [[ "$result" == "$server_result" ]]; then
      test "$(grep -Ec '^member[0-7]ShellRim=[1-9][0-9]*$' "$result")" -eq 8
      for field in MissingBottom DisjointEdges; do
        test "$(grep -Ec "^member[0-7]Shell${field}=0$" "$result")" -eq 8
      done
      test "$(grep -Ec '^member[5-7](Before|After)HeapBytes=[1-9][0-9]*$' "$result")" -eq 6
      grep -Eq '^perf\.terrain\.providerSnapshot\.skippedSkyReads\.total=[1-9][0-9]*$' "$result"
    fi
    for member in member5 member6 member7; do
      grep -Fxq "${member}ArrivalCold=true" "$result"
      grep -Eq "^${member}ArrivalTickets=[1-9][0-9]+$" "$result"
      grep -Eq "^${member}ArrivalTicks=[1-9][0-9]*$" "$result"
      for field in Water Logs InventoryLandSamples FieldSurfaceReads PassageCells VolumeMinerals; do
        grep -Eq "^${member}${field}=[1-9][0-9]*$" "$result"
      done
      for field in FieldForeignWater FieldSurfaceCave FieldSurfaceForeign SurfaceBiomeMismatches; do
        grep -Fxq "${member}${field}=0" "$result"
      done
      if [[ "$result" == "$server_result" ]]; then
        before=$(sed -n "s/^${member}BeforePlantsMaterialDigest=//p" "$result")
        [[ "$before" =~ ^[0-9]+$ ]] || return 1
        grep -Fxq "${member}BedMaterialDigest=$before" "$result"
      fi
    done
    test "$(grep -Ec '^member[5-7]InventoryRegionalChanges=[1-9][0-9]*$' "$result")" -eq 3
    for member in member5 member7; do
      grep -Eq "^${member}InventoryRegionalRoots=[1-9][0-9]*$" "$result"
      grep -Fxq "${member}InventoryOutsideRoots=0" "$result"
    done
    grep -Eq '^member6InventoryGroveRoots=[1-9][0-9]*$' "$result"
    grep -Fxq 'member6InventoryMeadowRoots=0' "$result"
    test "$(grep -Ec '^member[36]InventoryCherryHash=[0-9]+$' "$result")" -eq 2
    if [[ "$result" == "$server_result" ]]; then
      grep -Eq '^perf\.cluster\.nestCandidates\.samples=[1-9][0-9]*$' "$result"
    fi
    # Retain the reviewed mouth even if another route is now longer.
    grep -Eq '^member1PassageReviewedWalk=[1-9][0-9]*$' "$result"
    test "$(grep -Ec '^member[0-4]PassageHash=-?[0-9]+$' "$result")" -eq 5
    # Preserve the owner-reviewed #1604 dry caves independently of the wet extension.
    grep -Fxq 'member0PassageHash=469422516' "$result"
    grep -Fxq 'member1PassageHash=744337596' "$result"
    grep -Fxq 'member2PassageHash=-219664565' "$result"
    grep -Fxq 'member3PassageHash=-858253428' "$result"
    grep -Fxq 'member4PassageHash=-342764991' "$result"
    grep -Eq '^member[0-4]AquiferCells=[1-9][0-9]+$' "$result"
    grep -Fxq 'member0AquiferHash=-1732671251' "$result"
    grep -Fxq 'member0AquiferHeadHash=-1588343727' "$result"
    grep -Fxq 'member4AquiferHash=-563522831' "$result"
    grep -Fxq 'member4AquiferHeadHash=-1394332852' "$result"
    test "$(grep -Ec '^member[1-3]AquiferCells=0$' "$result")" -eq 3
    test "$(grep -Ec '^member[0-4]DecorLichen=[1-9][0-9]+$' "$result")" -ge 2
    grep -Eq '^member0DecorMoss=[1-9][0-9]+$' "$result"
    grep -Eq '^member0DecorGround=[1-9][0-9]*$' "$result"
    grep -Eq '^member0DecorVines=[1-9][0-9]*$' "$result"
    for kind in Pillars Rising; do
      grep -Eq "^member[1-4]Decor${kind}=[1-9][0-9]*$" "$result"
      grep -Fxq "member0Decor${kind}=0" "$result"
    done
    awk -F= '/^member[0-4]DecorWalk=/ && $2 >= 50 {n++} END {exit n < 5}' "$result"
    # Sparse biome traversal must preserve the original full scan's plant and moss layouts.
    grep -Fxq 'member0DecorHash=-1896732486' "$result"
    grep -Fxq 'member0DecorMossHash=-386414927' "$result"
    for kind in Moss Vines Ground; do
      test "$(grep -Ec "^member[1-4]Decor${kind}=0$" "$result")" -eq 4
    done
    for habitat in Lush Drip River; do
      grep -Eq "^member[0-4]Field${habitat}=[1-9][0-9]*$" "$result"
    done
    for environment in Land Water Cave; do
      test "$(grep -Ec "^member[0-4]Inventory${environment}Samples=[1-9][0-9]*$" "$result")" -eq 5
    done
    grep -Eq '^member3InventoryLandBiomes=.*cherry_grove.*meadow' "$result"
    grep -Eq '^member3InventoryGroveRoots=[1-9][0-9]*$' "$result"
    grep -Fxq 'member3InventoryMeadowRoots=0' "$result"
    # Compare to neutral temperature and humidity at identical relief and distance.
    test "$(grep -Ec '^member[2-4]InventoryClimateChanges=[1-9][0-9]*$' "$result")" -eq 3
    grep -Eq '^member2InventoryLandBiomes=.*birch_forest.*flower_forest' "$result"
    grep -Eq '^member4InventoryLandBiomes=.*birch_forest.*meadow.*taiga' "$result"
    for member in member2 member4; do
      grep -Eq "^${member}InventoryRegionalRoots=[1-9][0-9]*$" "$result"
      grep -Fxq "${member}InventoryOutsideRoots=0" "$result"
    done
    for metric in Cave Foreign; do
      test "$(grep -Ec "^member[0-4]FieldSurface${metric}=0$" "$result")" -eq 5
    done
    test "$(grep -Ec '^member[0-4]FieldSurfaceReads=[1-9][0-9]*$' "$result")" -eq 5
    test "$(grep -Ec '^member[0-4]FieldForeignWater=0$' "$result")" -eq 5
    test "$(grep -Ec '^member[0-4]FieldRiver=[1-9][0-9]*$' "$result")" -eq 5
    grep -Eq '^clusterRegistry\..*\.VEGETAL_DECORATION=' "$result"
    for exposure in OreCave RockCave; do
      test "$(grep -Ec "^member[0-4]Volume${exposure}=[1-9][0-9]*$" "$result")" -eq 5
    done
    # Native carvers change topology. Compare all five new passage hashes on reopen.
    if [[ "$result" == "$server_result" ]]; then
      # Verify work avoided independently of runner speed. Each target visits 17 x 17 origins.
      awk -F= '/^perf\.terrain\.providerSnapshot\.carverOriginHits\.total=/ {hits=$2}
               /^perf\.terrain\.providerSnapshot\.carverOriginMisses\.total=/ {misses=$2}
               /^perf\.terrain\.providerSnapshot\.carvers\.calls=/ {targets=$2}
               END {exit !(misses>0 && hits>misses && hits+misses==289*targets)}' "$result"
      test "$(grep -Ec '^member[0-4]CarverAdded=[1-9][0-9]*$' "$result")" -ge 2
      grep -Eq '^member[0-4]CarverCrossings=[1-9][0-9]*$' "$result"
      grep -Eq '^member[0-4]CarverContacts=[1-9][0-9]*$' "$result"
    fi
    awk -F= '/^member[0-4]PassageLargest=/ && $2>16384 {large++}
             /^member[0-4]PassageSystems=/ && $2>4 {many++}
             END {exit !(large && many)}' "$result"
    test "$(grep -Ec '^member[0-4]GeologyHash=[0-9]+$' "$result")" -eq 5
    test "$(grep -Ec '^member[0-4]VolumeHash=[0-9]+$' "$result")" -eq 5
    # Preserve the complete tracked mineral and rock layouts from the #1608 hub.
    grep -Fxq 'member0VolumeHash=9885986314307464855' "$result"
    grep -Fxq 'member0VolumeRockHash=4239796028507115789' "$result"
    grep -Fxq 'member1VolumeHash=12945861012645280973' "$result"
    grep -Fxq 'member1VolumeRockHash=4445960329179154989' "$result"
    grep -Fxq 'member2VolumeHash=12103748921168896444' "$result"
    grep -Fxq 'member2VolumeRockHash=3645983411262000107' "$result"
    grep -Fxq 'member3VolumeHash=4359515384819613454' "$result"
    grep -Fxq 'member3VolumeRockHash=1983703595486828904' "$result"
    grep -Fxq 'member4VolumeHash=16361608486372339054' "$result"
    grep -Fxq 'member4VolumeRockHash=8504163090619839995' "$result"
    if [[ "$result" == "$server_result" ]]; then
      for type in Rock Ore; do
        test "$(grep -Ec "^member[0-4]Sync${type}=[1-9][0-9]*$" "$result")" -eq 5
      done
    fi
    test "$(grep -Ec '^member[0-4]VolumeCoal=[1-9][0-9]*$' "$result")" -eq 5
    grep -Eq '^member[0-4]VolumeDeepOres=[1-9][0-9]*$' "$result"
    for field in Granite Diorite Andesite Tuff RockCave OreBottom OreSide; do
      grep -Eq "^member[0-4]Volume${field}=[1-9][0-9]*$" "$result"
    done
    awk -F= '/^member[0-4]VolumeMinerals=/ {volume+=$2}
             /^member[0-4]GeologyMinerals=/ {shell+=$2}
             END {exit (volume <= shell || volume <= 5)}' "$result"
    if [[ "$result" == "$server_result" ]]; then
      test "$(grep -Ec '^member[0-4]SourceChanges=[1-9][0-9]*$' "$result")" -eq 5
    fi
    grep -Eq '^member[0-4]PassageEntryWalk=[1-9][0-9]+$' "$result"
    # Preserve the five accepted #1597 water masks, beds and central terrain profiles.
    # At least two islands must exceed the old single-pocket scale in both size and walking distance.
    awk -F= '/^member[0-4]PassageCells=/ {n[substr($1,1,7)]=$2}
             /^member[0-4]PassageWalk=/ {walk[substr($1,1,7)]=$2}
             END {for (i in n) if (n[i]>=2000 && walk[i]>=50) good++; exit (good<2)}' "$result"
    grep -Fxq 'member0BedClay=142' "$result"
    grep -Fxq 'member0BedFaces=9816' "$result"
    grep -Fxq 'member0BedSand=640' "$result"
    grep -Fxq 'member0WaterDigest=14057252965838393528' "$result"
    grep -Fxq 'member1BedClay=137' "$result"
    grep -Fxq 'member1BedFaces=6160' "$result"
    grep -Fxq 'member1BedSand=575' "$result"
    grep -Fxq 'member1WaterDigest=8931505505398796139' "$result"
    grep -Fxq 'member2BedClay=30' "$result"
    grep -Fxq 'member2BedFaces=1119' "$result"
    grep -Fxq 'member2BedSand=20' "$result"
    grep -Fxq 'member2WaterDigest=18433593810830480965' "$result"
    grep -Fxq 'member3BedClay=0' "$result"
    grep -Fxq 'member3BedFaces=1092' "$result"
    grep -Fxq 'member3BedSand=12' "$result"
    grep -Fxq 'member3WaterDigest=8211007389389722374' "$result"
    grep -Fxq 'member4BedClay=157' "$result"
    grep -Fxq 'member4BedFaces=6986' "$result"
    grep -Fxq 'member4BedSand=446' "$result"
    test "$(grep -Ec '^member[0-4]BedSeagrass=[1-9][0-9]*$' "$result")" -ge 2
    # Pin the finished hydrology faces before tree soil writes. The earlier
    # end-of-population samples on 0, 2 and 4 included terrestrial edits.
    if [[ "$result" == "$server_result" ]]; then
      for i in 0 1 2 3 4; do
        before=$(sed -n "s/^member${i}BeforePlantsMaterialDigest=//p" "$result")
        [[ "$before" =~ ^[0-9]+$ ]] || return 1
        grep -Fxq "member${i}BedMaterialDigest=$before" "$result"
      done
    fi
    grep -Fxq 'member0BedMaterialDigest=2180502987891551916' "$result"
    grep -Fxq 'member1BedMaterialDigest=11503224034879192652' "$result"
    grep -Fxq 'member2BedMaterialDigest=1102156816658694714' "$result"
    grep -Fxq 'member3BedMaterialDigest=9650931386497206763' "$result"
    grep -Fxq 'member4BedMaterialDigest=14807124197537861244' "$result"
    grep -Fxq 'member4WaterDigest=1829191284716532908' "$result"
    if [[ "$result" == "$server_result" ]]; then
      grep -Fxq 'member0CenterHash=1006989198' "$result"
      grep -Fxq 'member1CenterHash=1613147714' "$result"
      grep -Fxq 'member2CenterHash=-1269795440' "$result"
      grep -Fxq 'member3CenterHash=1734457590' "$result"
      grep -Fxq 'member4CenterHash=1659410691' "$result"
    fi
    for island in forest shrubland member2 member3 member4; do
      grep -Eq "^${island}SurfaceBiomeMatches=[1-9][0-9]*$" "$result"
      grep -Fxq "${island}SurfaceBiomeMismatches=0" "$result"
    done
    for i in 0 1 2 3 4; do
      grep -Eq "^member${i}Water=[1-9][0-9]*$" "$result"
      if [[ "$result" == "$server_result" ]]; then
        grep -Eq "^member${i}Core=[1-9][0-9]*$" "$result"
        local wet
        wet=$(sed -n "s/^member${i}CoreWet=//p" "$result")
        [[ "$wet" =~ ^[0-9]+$ ]] || return 1
        grep -Fxq "member${i}FullDepth=$wet" "$result"
      fi
    done
    grep -Eq '^member1FishCells=[1-9][0-9]*$' "$result"
    if [[ "$result" == "$server_result" ]]; then
      test "$(grep -E '^member[0-4]WaterY=[0-9]+$' "$result" | cut -d= -f2 | sort -u | wc -l)" -ge 3
      test "$(grep -E '^member[0-4]SourceCenterHash=-?[0-9]+$' "$result" | cut -d= -f2 | sort -u | wc -l)" -eq 5
    fi
  elif [[ "$ORG_GRADLE_PROJECT_sfSummitScale" == true ]]; then
    for island in forest shrubland member2 member3 member4; do
      grep -Eq "^${island}SurfaceBiomeMatches=[1-9][0-9]*$" "$result"
      grep -Fxq "${island}SurfaceBiomeMismatches=0" "$result"
    done
    grep -Eq '^member1Water=[1-9][0-9]+$' "$result"
    # Same native sites and water layout as the accepted #1595 comparison.
    local summit_water=(13001614194153406061 17413905655049758127 9867642214430652832 1901573659804438499 12099208221982708336)
    local centers=(1006989198 1962845732 -1860964382 1808764313 -632661605)
    for i in 0 1 2 3 4; do
      grep -Fxq "member${i}WaterDigest=${summit_water[i]}" "$result"
      grep -Eq "^member${i}FishCells=[1-9][0-9]*$" "$result"
      if [[ "$result" == "$server_result" ]]; then
        grep -Fxq "member${i}CenterHash=${centers[i]}" "$result"
      fi
    done
    grep -Eq '^member1BedClay=[1-9][0-9]*$' "$result"
    grep -Eq '^member1BedSand=[1-9][0-9]*$' "$result"
    if [[ "$result" == "$server_result" ]]; then
      grep -Fxq 'valleyProtectedChanges=0' "$result"
      grep -Eq '^perf\.terrain\.providerSnapshot\.emptyFootprint\.samples=[1-9][0-9]*$' "$result"
      grep -Eq '^perf\.terrain\.exactMaterialization\.provenAirSkippedVoxels\.total=[1-9][0-9]*$' "$result"
      grep -Fxq 'valleyOldPeakBefore=473' "$result"
      grep -Fxq 'member1FullDepth=3376' "$result"
      local before after
      before=$(sed -n 's/^valleySteepBefore=//p' "$result")
      after=$(sed -n 's/^valleySteepAfter=//p' "$result")
      [[ "$before" =~ ^[0-9]+$ && "$after" =~ ^[0-9]+$ ]] && (( after * 2 < before )) || return 1
      grep -Fxq 'scaleSurveySamples=1705' "$result"
      test "$(sed -n 's/^member1RiverTagged=//p' "$result")" -ge 200
      grep -Fxq 'member1CenterHash=1962845732' "$result"
      grep -Fxq 'member1CoreHigh=272' "$result"
      grep -Fxq 'member0CoreHigh=243' "$result"
      grep -Fxq 'member0FullDepth=3747' "$result"
      grep -Fxq 'member0ProtectedChanges=0' "$result"
      local previous=0 previous_height=244 wet change peak clearance
      test "$(grep -E '^member[234]SourceCenterHash=-?[0-9]+$' "$result" | cut -d= -f2 | sort -u | wc -l)" -eq 3
      for member in member2 member3 member4; do
        grep -Fxq "${member}CenterSamples=1089" "$result"
        grep -Fxq "${member}ProtectedChanges=0" "$result"
        wet=$(sed -n "s/^${member}CoreWet=//p" "$result")
        [[ "$wet" =~ ^[0-9]+$ ]] || return 1
        grep -Fxq "${member}FullDepth=$wet" "$result"
        change=$(sed -n "s/^${member}CenterAbsoluteChange=//p" "$result")
        [[ "$change" =~ ^[0-9]+$ ]] && (( change <= 1089 * 20 )) || return 1
        core=$(sed -n "s/^${member}Core=//p" "$result")
        # Independent source landscapes need not peak at the island origin.
        grep -Fxq "${member}PeakSamples=1089" "$result"
        change=$(sed -n "s/^${member}PeakAbsoluteChange=//p" "$result")
        [[ "$change" =~ ^[0-9]+$ ]] && (( change <= 1089 * 20 )) || return 1
        peak=$(sed -n "s/^${member}CoreHigh=//p" "$result")
        clearance=$(sed -n "s/^${member}PeakClearance=//p" "$result")
        low=$(sed -n "s/^${member}CoreLow=//p" "$result")
        (( core > previous && peak >= previous_height + 6 && peak - low >= 8 && peak <= 308 )) || return 1
        (( clearance >= 28 && clearance >= peak - 244 )) || return 1
        previous_height=$peak
        previous=$core
      done
      (( previous_height >= 280 )) || return 1
    fi
  elif [[ "$ORG_GRADLE_PROJECT_sfFiveLandscapes" == true ]]; then
    grep -Fxq 'tectonicMorphologyPair=planned-MASSIF/BASIN-varied-elevation' "$result"
    grep -Eq '^protectedTrunkCells=[1-9][0-9]*$' "$result"
    # Same seed and absolute water positions as the unscaled five-island fixture.
    local digests=(4867342105005685250 12320227621616757982 11830077448399234745 13481717866144155216 1743667838008056444)
    local water_y=(276 288 222 192 219)
    local budgets=(61 36 26 58 43)
    for member in member0 member1 member2 member3 member4; do
      i=${member#member}
      grep -Fxq "${member}StreamCells=0" "$result"
      grep -Eq "^${member}Water=[0-9]+$" "$result"
      grep -Fxq "${member}WaterDigest=${digests[i]}" "$result"
      if [[ "$result" == "$server_result" ]]; then
        core=$(sed -n "s/^${member}Core=//p" "$result")
        exact=$(sed -n "s/^${member}ProfileMatches=//p" "$result")
        peak=$(sed -n "s/^${member}CoreHigh=//p" "$result")
        (( peak > water_y[i] + 8 && peak <= water_y[i] + budgets[i] )) || return 1
        grep -Eq "^${member}Scaled=[1-9][0-9]*$" "$result"
        wet=$(sed -n "s/^${member}CoreWet=//p" "$result")
        full=$(sed -n "s/^${member}FullDepth=//p" "$result")
        [[ "$wet" =~ ^[0-9]+$ && "$full" =~ ^[0-9]+$ ]] || return 1
        (( core >= 3000 && exact * 100 >= 95 * core && wet > 0 && full == wet )) || return 1
      fi
    done
    for island in forest shrubland member2 member3 member4; do
      grep -Eq "^${island}SurfaceBiomeMatches=[1-9][0-9]*$" "$result"
      grep -Fxq "${island}SurfaceBiomeMismatches=0" "$result"
    done
    grep -Fxq 'member3Water=20676' "$result"
    grep -Fxq 'member3WaterDigest=13481717866144155216' "$result"
  elif [[ "$ORG_GRADLE_PROJECT_sfAlphaCluster" == true ]]; then
    grep -Fxq 'tectonicMorphologyPair=planned-MASSIF/BASIN-varied-elevation' "$result"
    grep -E '^(member[0-4]|clusterBiomeDigest|lake|forestLake|cave|forestFeeder|shrubland)' "$result" | sort
    for member in member0 member1 member2 member3 member4; do
      if [[ "$result" == "$server_result" ]]; then
        grep -Eq "^${member}ComposedSamples=[1-9][0-9]*$" "$result"
        grep -Eq "^${member}HydroSamples=[1-9][0-9]*$" "$result"
        samples=$(sed -n "s/^${member}HydroSamples=//p" "$result")
        surveyed=$(sed -n "s/^${member}ComposedSamples=//p" "$result")
        (( samples >= surveyed )) || return 1
        # Fixed five-member seed. Compare identical complete neighborhoods including chunk edges.
        for metric in Pits Grooves Peaks; do
          old=$(sed -n "s/^${member}Legacy${metric}=//p" "$result")
          new=$(sed -n "s/^${member}Formed${metric}=//p" "$result")
          [[ "$old" =~ ^[0-9]+$ && "$new" =~ ^[0-9]+$ ]] && (( new * 2 < old )) || {
            echo "Surface regression $member $metric legacy=$old formed=$new"
            return 1
          }
        done
      fi
      if [[ "$member" == member0 || "$member" == member1 ]]; then continue; fi
      grep -Eq "^${member}Chunks=[1-9][0-9]*$" "$result"
      grep -Eq "^${member}SurfaceBiomeMatches=[1-9][0-9]*$" "$result"
      grep -Fxq "${member}SurfaceBiomeMismatches=0" "$result"
      grep -Eq "^${member}Water=[0-9]+$" "$result"
      grep -Eq "^${member}StreamCells=[0-9]+$" "$result"
    done
    # Compare the closed lake, inland river and natural pool feeder.
    grep -Fxq 'member2Water=185' "$result"
    grep -Fxq 'member2StreamCells=0' "$result"
    grep -Eq '^member3Water=[1-9][0-9]+$' "$result"
    grep -Fxq 'member3StreamCells=0' "$result"
    grep -Fxq 'member4FeederDigest=10511393530119464636' "$result"
    grep -Fxq 'member4FeederDrop=9' "$result"
    grep -Eq '^member4FeederPlants=[1-9][0-9]*$' "$result"
    if [[ "$result" == "$server_result" ]]; then
      # Compare against all native interior samples, including missing wet columns.
      grep -Fxq 'member3HydroWetLow=2712' "$result"
      core=$(sed -n 's/^member3Core=//p' "$result")
      exact=$(sed -n 's/^member3ExactSurface=//p' "$result")
      wet=$(sed -n 's/^member3CoreWet=//p' "$result")
      full=$(sed -n 's/^member3FullDepth=//p' "$result")
      (( core >= 3000 && exact * 100 >= 95 * core && wet >= 500 && full * 100 >= 95 * wet )) || return 1
      test "$(sed -n 's/^member3RiverTagged=//p' "$result")" -ge 500
      grep -Fxq 'member3DrainBeds=4555' "$result"
      grep -Fxq 'member3HydroWetKept=1543' "$result"
      grep -Fxq 'member1HydroWetKeptAfterCut=3226' "$result"
      grep -Fxq 'member4RouteLength=118' "$result"
      grep -Fxq 'member4NativeSpine=48' "$result"
    fi
    # Earlier shoulder shaping moves the island/sky boundary with the physical cap.
    grep -Fxq 'clusterBiomeDigest=15643154322871852664' "$result"
    grep -Fxq 'lakeCells=3424' "$result"
    grep -Fxq 'lakeSurface=849' "$result"
    grep -Fxq 'lakeTickFenced=true' "$result"
    grep -Fxq 'lakeDigest=8539766464521944004' "$result"
    grep -Fxq 'forestLakeSurface=372' "$result"
    grep -Fxq 'forestLakeCells=1529' "$result"
    grep -Fxq 'forestLakeDigest=17384148762453055175' "$result"
    grep -E '^(shore|forestLake)' "$result" | sort
    for member in Basin Forest; do
      grep -Eq "^shore${member}Clay=[1-9][0-9]*$" "$result"
      grep -Eq "^shore${member}Seagrass=[1-9][0-9]*$" "$result"
      grep -Eq "^shore${member}Tall=[1-9][0-9]*$" "$result"
    done
    grep -Eq '^protectedTrunkCells=[1-9][0-9]*$' "$result"
    grep -Eq '^caveCells=[1-9][0-9]*$' "$result"
    grep -Eq '^caveBelowLake=[1-9][0-9]*$' "$result"
    grep -Fxq 'caveSource=provider' "$result"
    grep -Fxq 'caveControlDigest=13992276893674801117' "$result"
    grep -Eq '^caveExtensionSteps=[1-9][0-9]+$' "$result"
    grep -Fxq 'caveDigest=2883260686963591144' "$result"
    grep -Fxq 'caveEntranceDigest=3767779413710655737' "$result"
    grep -Fxq 'cavePoolTickFenced=true' "$result"
    grep -Fxq 'cavePoolDigest=4488870982959492978' "$result"
    grep -Fxq 'caveShoreTickFenced=true' "$result"
    grep -Fxq 'caveShoreDigest=5355937434860635449' "$result"
    grep -Fxq 'caveSpringTickFenced=true' "$result"
    grep -Fxq 'caveSpringSource=387, 239, -19' "$result"
    grep -Fxq 'caveSpringLanding=387, 229, -19' "$result"
    for material in Clay Tuff Moss; do
      grep -Eq "^caveBank${material}=[1-9][0-9]*$" "$result"
    done
    grep -Eq '^caveSpringHeight=([4-9]|1[0-2])$' "$result"
    grep -Eq '^caveShoreCells=[1-9][0-9]+$' "$result"
    grep -Eq '^caveShoreBanks=[1-9][0-9]*$' "$result"
    grep -Eq '^cavePoolCells=[1-9][0-9]*$' "$result"
    grep -Eq '^cavePoolAir=[1-9][0-9]*$' "$result"
    grep -Fxq 'caveEntrance=343, 263, -5' "$result"
    grep -Fxq 'caveJoin=369, 233, -24' "$result"
    grep -Fxq 'caveProviderShift=200' "$result"
    grep -Fxq 'caveWindowEdge=0' "$result"
    grep -Eq '^caveSpan=(1[2-9]|[2-9][0-9]|[1-9][0-9]{2,})$' "$result"
    grep -Eq '^caveEntranceSteps=[1-9][0-9]+$' "$result"
    grep -Eq '^caveEntranceCells=[1-9][0-9]*$' "$result"
    grep -Fxq 'caveComponents=2' "$result"
    grep -E '^cave' "$result" | sort
    grep -E '^(forest|shrubland)SurfaceBiome[A-Za-z]+=' "$result" | sort
    # The regression only appeared above raised terrain. Both islands must still
    # exercise that class and match their configured biome on both boots.
    for island in forest shrubland; do
      grep -Eq "^${island}SurfaceBiomeRaisedSamples=[1-9][0-9]*$" "$result"
      grep -Eq "^${island}SurfaceBiomeMatches=[1-9][0-9]*$" "$result"
      grep -Fxq "${island}SurfaceBiomeMismatches=0" "$result"
    done
    grep -Eq '^lowerIslandVolume=.*/sf-imp-1526-massif-anchor/0/0/[0-9]+$' "$result"
    grep -Eq '^upperIslandVolume=.*/sf-imp-1526-basin-satellite/1/0/[0-9]+$' "$result"
  else
    grep -Fxq 'tectonicMorphologyPair=MASSIF/BASIN' "$result"
    grep -Eq '^lowerIslandVolume=.*/sf-imp-0043-dev-massif/.*$' "$result"
    grep -Eq '^upperIslandVolume=.*/sf-imp-0054-review-basin/.*$' "$result"
  fi
  grep -Fq 'islandBiomeField=biomesoplenty\:rocky_shrubland' "$result"
  grep -Eq '^lowerPersistentTreeEvidence=true$' "$result"
  grep -Eq '^upperPersistentTreeEvidence=true$' "$result"
  grep -Eq '^exteriorNonAirBlocks=0$' "$result"
}

verify_full_surface_coverage() {
  local result="$1"
  local forest_surface provider_surface forest_populated provider_populated field_chunks
  grep -Eq '^surfaceEcologyRoute=VEGETAL_DECORATION/SURFACE_ECOLOGY$' "$result"
  forest_surface=$(sed -n 's/^forestSurfaceChunks=//p' "$result")
  provider_surface=$(sed -n 's/^providerSurfaceChunks=//p' "$result")
  forest_populated=$(sed -n 's/^forestPopulatedChunks=//p' "$result")
  provider_populated=$(sed -n 's/^providerPopulatedChunks=//p' "$result")
  field_chunks=$(sed -n 's/^islandBiomeFieldChunks=//p' "$result")
  test "$forest_surface" -gt 0
  test "$provider_surface" -gt 0
  test "$field_chunks" -gt 0
  test "$forest_surface" -eq "$forest_populated"
  test "$provider_surface" -eq "$provider_populated"
}

verify_reopen_footprint() {
  local result="$1"
  local forest_surface provider_surface scanned
  forest_surface=$(sed -n 's/^forestSurfaceChunks=//p' "$result")
  provider_surface=$(sed -n 's/^providerSurfaceChunks=//p' "$result")
  scanned=$(sed -n 's/^scannedChunks=//p' "$result")
  test "$forest_surface" -gt 0
  test "$provider_surface" -gt 0
  test "$scanned" -eq "$((forest_surface + provider_surface))"
}

# Generate the complete paired specimen before any client is launched. First-time
# Tectonic generation can occupy the server long enough to expire the login handshake.
rm -f "$server_dir/logs/latest.log"
if [[ "${SF_CONNECTED_TEST:-false}" == true ]]; then
  client_root=$(mktemp -d "$RUNNER_TEMP/client.XXXXXXXX")
  git archive HEAD | tar -x -C "$client_root"
  export SF_CONNECTED_ROUTE
  SF_CONNECTED_ROUTE=$(mktemp -d "$RUNNER_TEMP/route.XXXXXXXX")
fi
launch_server ":skyforge-neoforge-1211:runModdedBiomePopulationServer" "$server_task_log"
if [[ -n "${SF_CONNECTED_ROUTE:-}" ]]; then
  unset SF_CONNECTED_ROUTE
  grep -Fxq 'connectedStops=6' "$server_result"
  grep -Fxq 'connectedFinishedChunks=11' "$server_result"
  awk -F= '/^clientCenterBlocks=/ {a=$2} /^approachCenterBlocks=/ {b=$2}
           END {exit !(a>0 && a==b)}' "$acceptance_dir/client.properties" "$server_result"
fi
cat "$server_result"
verify_server_result "$server_result"
verify_full_surface_coverage "$server_result"
if [[ "$ORG_GRADLE_PROJECT_sfAlphaCluster" == true && "$ORG_GRADLE_PROJECT_sfFiveLandscapes" != true ]]; then
  grep -q '^providerCaveMassif=' "$server_result"
  grep -q '^providerCaveBasin=' "$server_result"
  grep -Eq '^perf\.cluster\.vegetationGroundQueries\.samples=[1-9][0-9]*$' "$server_result"
  grep -Eq '^slopeTried=[1-9][0-9]*$' "$server_result"
  grep -Fxq 'slopeSculpted=true' "$server_result"
  grep -Eq '^slopeAlternate=.+' "$server_result"
  grep -Eq '^perf\.cluster\.slopeSearch\.calls=[1-9][0-9]*$' "$server_result"
  for stage in Setup Survey Shell Select Commit; do
    grep -Eq "^perf\.cluster\.cave${stage}\.calls=[1-9][0-9]*$" "$server_result"
  done
  grep -Eq '^forestLogColumnsAtSurface=[1-9][0-9]*$' "$server_result"
  grep -E '^(forest|shrubland)(Feeder|Native|Route)' "$server_result" | sort
  grep -Eq '^(forest|shrubland)NativeWidening=[1-9][0-9]*$' "$server_result"
  grep -Eq '^shrublandFeederSubmerged=[1-9][0-9]*$' "$server_result"
  grep -Eq '^shrublandFeederPlants=[1-9][0-9]*$' "$server_result"
  # The enlarged Forest lake changes the mouth and shortens the connected feeder.
  grep -Fxq 'forestFeederColumns=102' "$server_result"
  grep -Fxq 'forestFeederDigest=13779433329194184507' "$server_result"
  grep -Fxq 'shrublandFeederColumns=187' "$server_result"
  grep -Fxq 'shrublandNativeSpine=39' "$server_result"
  grep -Fxq 'shrublandRouteLength=39' "$server_result"
  grep -E '^(valley|shrublandValley|forestValley)' "$server_result" | sort
  grep -E '^perf\.cluster\.formationCut\.' "$server_result" | sort
  grep -Eq '^perf\.cluster\.formationCut\.samples=[1-9][0-9]*$' "$server_result"
  grep -Fxq 'shrublandFeederDigest=14526653322336817367' "$server_result"
  grep -Fxq 'forestValleyColumns=32' "$server_result"
  grep -Eq '^shrublandValleyColumns=[1-9][0-9]+$' "$server_result"
  for member in forest shrubland; do
    test "$(sed -n "s/^${member}FeederColumns=//p" "$server_result")" -ge 96
    grep -Eq "^${member}FeederDrop=[1-9][0-9]*$" "$server_result"
    grep -Eq "^${member}FeederReeds=[1-9][0-9]*$" "$server_result"
  done
  grep -E '^nativeshore' "$server_result" | sort
  for member in Forest Basin; do
    grep -Eq "^nativeshore${member}Changes=[1-9][0-9]*$" "$server_result"
  done
  grep -Eq '^shrublandLogColumnsAtSurface=[1-9][0-9]*$' "$server_result"
  for island in forest shrubland; do
    grep -Eq "^${island}SurveyColumns=[1-9][0-9]*$" "$server_result"
    for metric in ProviderWaterBeds DepressionColumns WetDepressionColumns MaxSpillDepth BoundedPoolArea ClearPoolArea RejectedPoolLevels; do
      grep -Eq "^${island}${metric}=[0-9]+$" "$server_result"
    done
  done
fi
grep -Fq 'islandBiomeField=biomesoplenty\:rocky_shrubland' "$server_result"
grep -Eq '^islandBiomeFieldMatchesPopulation=true$' "$server_result"
cp "$server_result" "$acceptance_dir/server-initial.properties"
cp "$server_dir/logs/latest.log" "$acceptance_dir/server-initial.log"

rm -f "$server_dir/logs/latest.log"
launch_server ":skyforge-neoforge-1211:runModdedBiomePopulationServerReopen" "$reopen_task_log"
verify_server_result "$reopen_result"
verify_reopen_footprint "$reopen_result"
if [[ "$ORG_GRADLE_PROJECT_sfAlphaCluster" == true ]]; then
  echo "Persisted cluster vegetation and sampled footprint after reopen"
  grep -E '^((lower|upper)(LogChunks|LogBlocks|LeafBlocks)|(forest|provider)SurfaceChunks)=' "$reopen_result" | sort
  grep -Eq '^lowerLogChunks=[1-9][0-9]*$' "$reopen_result"
  grep -Eq '^upperLogChunks=[1-9][0-9]*$' "$reopen_result"
fi
stable_fields='^(protectedTrunkCells|lowerIslandVolume|upperIslandVolume|forestSurfaceChunks|providerSurfaceChunks|clusterBiomeDigest|lakeDigest|forestLake[A-Za-z]+|shore[A-Za-z]+|(forest|shrubland)(Feeder|Valley)[A-Za-z]+|cave[A-Za-z]+)='
stable_fields="$stable_fields|^member[0-4](Digest|Logs|Biome|Height|Chunks|Water|WaterDigest|Anchor|Bed[A-Za-z]+|StreamCells|Feeder[A-Za-z]+|Valley[A-Za-z]+)="
stable_fields="$stable_fields|^spineCascade[A-Za-z]+="
stable_fields="$stable_fields|^member[0-4]Fish(Cells|Witness)="
stable_fields="$stable_fields|^hubDrySpawn="
stable_fields="$stable_fields|^travel(Chunks|Tickets|Matched|Restored|Unloaded)="
stable_fields="$stable_fields|^member[0-4]Geology[A-Za-z]+="
stable_fields="$stable_fields|^member[0-4]Volume[A-Za-z]+="
stable_fields="$stable_fields|^member[0-4]Passage[A-Za-z]+="
stable_fields="$stable_fields|^member[0-4]Aquifer[A-Za-z]+="
stable_fields="$stable_fields|^member[0-4]Decor[A-Za-z]+="
stable_fields="$stable_fields|^member[0-4]Field[A-Za-z]+="
stable_fields="$stable_fields|^member[0-4]Inventory|^clusterRegistry\."
stable_fields="$stable_fields|^member[5-7](ArrivalTickets=|Digest=|Logs=|WaterDigest=|Bed|Volume|Passage|Aquifer|Decor|Field|Inventory|Geology)"
diff <(grep -E "$stable_fields" "$server_result" | sort) \
     <(grep -E "$stable_fields" "$reopen_result" | sort)
grep -Eq '^generationReapplied=false$' "$reopen_result"
test -f "$server_dir/saves/acceptance/level.dat"

printf 'status=PASS\nsameWorldFolder=saves/acceptance\nserverBoots=2\n' > "$reopen_summary"
echo "SF-IMP-0054 paired Tectonic terrain and modded ecology dedicated-server, full-surface, and same-world reopen acceptance PASS."
