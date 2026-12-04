#!/usr/bin/env bash
set -euo pipefail

bash .github/scripts/fetch_upstream_v160.sh --mindustry --server-jar --arc
base=https://github.com/Anuken/Mindustry/releases/download/v160.8
curl --fail --silent --show-error --location --retry 3 "$base/assets.jar" -o "$RUNNER_TEMP/assets.jar"
curl --fail --silent --show-error --location --retry 3 "$base/Mindustry.jar" -o "$RUNNER_TEMP/desktop.jar"
printf '%s  %s\n' \
  2728b63d309c27a405744c8b5440d90a65387a41e2c4339b630a239f79f6bd17 "$RUNNER_TEMP/assets.jar" \
  6dd6da921d5021a84823456e05b477ee8de8511990d40de850b37dd0905152f2 "$RUNNER_TEMP/desktop.jar" |
  sha256sum --check

gradle_log="$RUNNER_TEMP/gradle-generate.log"
for attempt in 1 2 3; do
  if bash "$RUNNER_TEMP/Mindustry/gradlew" -p research/upstream-runtime --no-daemon --console=plain \
      "-PupstreamCheckout=$RUNNER_TEMP/Mindustry" "-PreferenceJar=$RUNNER_TEMP/server-release.jar" \
      "-ParcCheckout=$RUNNER_TEMP/Arc" -Pprobe=unified runStockHostPacketCodecJvm generateC 2>&1 | tee "$gradle_log"; then
    break
  fi
  if [ "$attempt" -eq 3 ] || ! grep -Eq '429|Could not resolve' "$gradle_log"; then
    exit 1
  fi
  echo "Gradle dependency resolution was rate-limited; retrying (attempt $((attempt + 1))/3)" >&2
  sleep $((attempt * 15))
done

stock_jar="$RUNNER_TEMP/server-release.jar"
inventory_check="$RUNNER_TEMP/inventory-check"
runtime=research/upstream-runtime
stock_modules="$runtime/build/upstream-src/unified/mindustry/world/modules"
mkdir -p "$inventory_check/reference" "$inventory_check/staged"
javac -cp "$stock_jar" -d "$inventory_check/reference" \
  "$runtime/host/UpstreamItemInventoryReference.java" \
  "$runtime/host/UpstreamLiquidInventoryReference.java"
javac -cp "$stock_jar" -d "$inventory_check/staged" \
  "$stock_modules/ItemModule.java" "$stock_modules/LiquidModule.java"
for inventory in Item Liquid; do
  main="Upstream${inventory}InventoryReference"
  stock_log="$inventory_check/${inventory}-stock.log"
  staged_log="$inventory_check/${inventory}-staged.log"
  java -cp "$inventory_check/reference:$stock_jar" "$main" > "$stock_log"
  java -cp "$inventory_check/reference:$inventory_check/staged:$stock_jar" "$main" > "$staged_log"
  diff -u "$stock_log" "$staged_log"
done
test "$(wc -l < "$inventory_check/Item-stock.log")" -eq 2101
test "$(wc -l < "$inventory_check/Liquid-stock.log")" -eq 2100
grep -Fx 'UPSTREAM_STOCK_ITEM_SUBCLASS array=preserved' "$inventory_check/Item-staged.log"
printf 'UPSTREAM_STOCK_LIQUID_REFERENCE steps=%s\n' "$(wc -l < "$inventory_check/Liquid-staged.log")"

history_check="$RUNNER_TEMP/power-history-check"
mkdir -p "$history_check/reference" "$history_check/staged"
javac -cp "$stock_jar" -d "$history_check/reference" "$runtime/host/UpstreamPowerHistoryReference.java"
javac -cp "$stock_jar" -d "$history_check/staged" \
  "$runtime/build/upstream-src/unified/mindustry/world/blocks/power/PowerGraph.java"
java -cp "$history_check/reference:$stock_jar" UpstreamPowerHistoryReference > "$history_check/stock.log"
java -cp "$history_check/reference:$history_check/staged:$stock_jar" UpstreamPowerHistoryReference > "$history_check/staged.log"
test "$(wc -l < "$history_check/stock.log")" -eq 182
diff -u "$history_check/stock.log" "$history_check/staged.log"
echo "UPSTREAM_STOCK_POWER_HISTORY states=182"

link_check="$RUNNER_TEMP/power-link-check"
mkdir -p "$link_check/reference" "$link_check/staged"
javac -cp "$stock_jar" -d "$link_check/reference" "$runtime/host/UpstreamPowerLinkReference.java"
javac -cp "$stock_jar" -d "$link_check/staged" "$runtime/build/upstream-src/unified/mindustry/world/modules/PowerModule.java"
java -cp "$link_check/reference:$stock_jar" UpstreamPowerLinkReference > "$link_check/stock.log"
java -cp "$link_check/reference:$link_check/staged:$stock_jar" UpstreamPowerLinkReference > "$link_check/staged.log"
test "$(wc -l < "$link_check/stock.log")" -eq 45
diff -u "$link_check/stock.log" "$link_check/staged.log"
echo "UPSTREAM_STOCK_POWER_LINKS states=45"

export M3DS_SMOKE_DEVKIT_IMAGE=devkitpro/devkitarm@sha256:116afba8df8453961de2936ffab20dd441edf4d682856c1ec8b0e53d7ed0bbf5
cat > "$RUNNER_TEMP/smoke-tex3ds" <<'WRAPPER'
#!/usr/bin/env bash
set -euo pipefail
exec docker run --rm -u "$(id -u):$(id -g)" -v "$PWD:$PWD" -w "$PWD" \
  "$M3DS_SMOKE_DEVKIT_IMAGE" /opt/devkitpro/tools/bin/tex3ds "$@"
WRAPPER
chmod +x "$RUNNER_TEMP/smoke-tex3ds"
# Asset conversion creates temporary PNGs that must be visible inside Docker.
export TMPDIR="$PWD/build/smoke-scratch"
mkdir -p "$TMPDIR" build/unified-smoke
python3 research/upstream-runtime/arm11/prepare_terrain_assets.py \
  --assets "$RUNNER_TEMP/assets.jar" --server "$RUNNER_TEMP/server-release.jar" \
  --desktop "$RUNNER_TEMP/desktop.jar" --output-dir build/smoke-assets \
  --tex3ds "$RUNNER_TEMP/smoke-tex3ds" --singleplayer --live-audio
python3 tools/verify_live_stock_audio.py build/smoke-assets
servers_check="$RUNNER_TEMP/saved-servers-check"
mkdir -p "$servers_check/classes" "$servers_check/settings"
javac -cp "$stock_jar" -d "$servers_check/classes" \
  "$runtime/src/unified/java/UpstreamServerAddress.java" \
  "$runtime/src/unified/java/UpstreamSavedServers.java" \
  "$runtime/src/unified/host/UpstreamSavedServersReference.java"
java -cp "$servers_check/classes:$stock_jar" UpstreamSavedServersReference "$servers_check/settings"

globe_reference="$RUNNER_TEMP/campaign-globe-reference"
mkdir -p "$globe_reference"
javac -cp "$RUNNER_TEMP/desktop.jar" -d "$globe_reference" \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignGlobe.java \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignSystem.java \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignSectorOverlay.java \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignGrid.java \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignArcs.java \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignStroke.java \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignSurface.java \
  research/upstream-runtime/src/singleplayer/java/UpstreamCampaignMarkers.java \
  research/upstream-runtime/src/singleplayer-campaign-host/java/UpstreamCampaignGlobeReference.java
surface_samples="$PWD/build/smoke-assets/planet-meshes/serpulo.m3ps"
(cd "$globe_reference" && java -cp ".:$RUNNER_TEMP/desktop.jar" UpstreamCampaignGlobeReference "$surface_samples")

database_check="$RUNNER_TEMP/core-database-check"
mkdir -p "$database_check"
javac -cp "$stock_jar" -d "$database_check" \
  "$runtime/build/upstream-src/unified/mindustry/world/meta/StatValue.java" \
  "$runtime/build/upstream-src/unified/mindustry/world/meta/StatValues.java" \
  "$runtime/build/upstream-src/unified/mindustry/entities/abilities/"*.java \
  "$runtime/src/content/java/UpstreamCoreDatabase.java" \
  "$runtime/src/singleplayer/java/UpstreamCoreDatabaseStats.java" \
  "$runtime/src/singleplayer/verification/UpstreamCoreDatabaseReference.java"
java -cp "$database_check:$stock_jar" UpstreamCoreDatabaseReference "$PWD/build/smoke-assets/bundles/bundle"

research_tree_check="$RUNNER_TEMP/research-tree-check"
mkdir -p "$research_tree_check"
javac -cp "$RUNNER_TEMP/desktop.jar" -d "$research_tree_check" \
  "$runtime/src/singleplayer/java/UpstreamCampaignResearchTree.java" \
  "$runtime/src/singleplayer/verification/UpstreamCampaignResearchTreeReference.java"
java -cp "$research_tree_check:$RUNNER_TEMP/desktop.jar" UpstreamCampaignResearchTreeReference

select_gesture_check="$RUNNER_TEMP/select-gesture-check"
mkdir -p "$select_gesture_check"
javac -d "$select_gesture_check" \
  "$runtime/src/native-input/java/port/input/SelectGesture.java" \
  "$runtime/src/native-input/java/port/input/LinkedWorldCamera.java" \
  "$runtime/src/native-input/host/SelectGestureReference.java" \
  "$runtime/src/native-input/host/LinkedWorldCameraReference.java"
java -cp "$select_gesture_check" SelectGestureReference
java -cp "$select_gesture_check" LinkedWorldCameraReference

bash "$RUNNER_TEMP/Mindustry/gradlew" -p research/upstream-runtime --no-daemon --console=plain \
  "-PupstreamCheckout=$RUNNER_TEMP/Mindustry" "-PreferenceJar=$RUNNER_TEMP/server-release.jar" \
  "-ParcCheckout=$RUNNER_TEMP/Arc" -Pprobe=unified runBuildingLayersJvm \
  --args="--packaged-graphics $PWD/build/smoke-assets/logic-font.dat $PWD/build/smoke-assets/sprites.aatls"

# The AOT guest must not pull in the script engine or the DataManager repack orchestration;
# docs/development/teavm-mod-support.md records why those are platform exclusions.
teavm_c=research/upstream-runtime/build/generated/teavm/c
for symbol in mindustry_mod_DataManager mindustry_mod_Scripts org_mozilla_javascript; do
  if grep -rq "$symbol" "$teavm_c"; then
    echo "unexpected $symbol in the TeaVM build" >&2
    exit 1
  fi
done

numa=()
[[ -z "${M3DS_DOCKER_CPUSET_CPUS:-}" ]] || numa+=(--cpuset-cpus "$M3DS_DOCKER_CPUSET_CPUS")
[[ -z "${M3DS_DOCKER_CPUSET_MEMS:-}" ]] || numa+=(--cpuset-mems "$M3DS_DOCKER_CPUSET_MEMS")
docker run --rm "${numa[@]}" -u "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  -e M3DS_RELAX_POINTER_TYPES=1 "$M3DS_SMOKE_DEVKIT_IMAGE" \
  bash research/upstream-runtime/arm11/build.sh research/upstream-runtime/build/generated/teavm/c \
    build/smoke-arm11 --unified build/smoke-assets
for face in right left top bottom front back; do
  asset="cubemaps/stars/$face.png"
  unzip -p "$RUNNER_TEMP/desktop.jar" "$asset" | cmp - "build/smoke-arm11/romfs/$asset"
done
cp build/smoke-arm11/upstream-probe.3dsx "$RUNNER_TEMP/server-release.jar" build/smoke-assets/block_colors.png build/unified-smoke/
if unzip -l "$RUNNER_TEMP/assets.jar" | grep -q 'assets/bundles/bundle.properties'; then
  unzip -p "$RUNNER_TEMP/assets.jar" assets/bundles/bundle.properties > build/unified-smoke/bundle.properties
else
  git -C "$RUNNER_TEMP/Mindustry" show HEAD:core/assets/bundles/bundle.properties > build/unified-smoke/bundle.properties
fi
unzip -p "$RUNNER_TEMP/assets.jar" assets/sprites/sprites.aatls > build/unified-smoke/sprites.aatls
