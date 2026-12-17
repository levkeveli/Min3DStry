#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"

find_host_cc() {
  if [[ -n "${CC:-}" ]]; then
    command -v "$CC"
  elif command -v cc >/dev/null 2>&1; then
    echo "cc"
  elif command -v gcc >/dev/null 2>&1; then
    echo "gcc"
  elif command -v clang >/dev/null 2>&1; then
    echo "clang"
  else
    return 1
  fi
}

find_host_python() {
  local candidate
  local -a candidates=(python3 python)
  if [[ -n "${PYTHON:-}" ]]; then
    candidates=("$PYTHON")
  fi
  for candidate in "${candidates[@]}"; do
    if "$candidate" -c 'import sys; sys.exit(sys.version_info < (3, 10))' >/dev/null 2>&1; then
      printf '%s\n' "$candidate"
      return
    fi
  done
  echo 'Python 3.10+ is required (set PYTHON to its executable if needed).' >&2
  return 1
}

has_native_devkitarm() {
  if [[ -n "${DEVKITARM:-}" && -f "${DEVKITARM}/3ds_rules" ]]; then
    return 0
  fi
  if [[ -f "/opt/devkitpro/3dsvars.sh" ]]; then
    return 0
  fi
  return 1
}

has_docker_devkitarm() {
  command -v docker >/dev/null 2>&1 &&
    docker info >/dev/null 2>&1 &&
    docker image inspect devkitpro/devkitarm:latest >/dev/null 2>&1
}

ensure_devkitarm_env() {
  if [[ -n "${DEVKITARM:-}" && -f "${DEVKITARM}/3ds_rules" ]]; then
    return 0
  fi
  if [[ -f "/opt/devkitpro/3dsvars.sh" ]]; then
    # shellcheck disable=SC1091
    source /opt/devkitpro/3dsvars.sh
    return 0
  fi
  return 1
}

build_teavm_loader() {
  if ! ensure_devkitarm_env; then
    echo 'loader: devkitARM is unavailable; source devkitPro 3dsvars.sh first.' >&2
    return 1
  fi
  local upstream="${UPSTREAM_MINDUSTRY:-}"
  if [[ -z "$upstream" || ! -d "$upstream" ]]; then
    echo 'loader: set UPSTREAM_MINDUSTRY to the pinned Mindustry checkout.' >&2
    return 1
  fi
  local server="${MINDUSTRY_SERVER_JAR:-$(dirname "$upstream")/server-release.jar}"
  local arc="${ARC_CHECKOUT:-$(dirname "$upstream")/Arc}"
  local gradle="${GRADLE_BIN:-}"
  if [[ -z "$gradle" && -x "$upstream/gradlew" ]]; then
    gradle="$upstream/gradlew"
  fi
  if [[ -z "$gradle" ]] && command -v gradle >/dev/null 2>&1; then
    gradle="$(command -v gradle)"
  fi
  if [[ -z "$gradle" ]]; then
    echo 'loader: set GRADLE_BIN or provide an executable upstream/gradlew.' >&2
    return 1
  fi
  "$gradle" --no-daemon --console=plain -p research/upstream-runtime \
    "-Dorg.gradle.jvmargs=-Xmx3g" \
    "-PupstreamCheckout=$upstream" \
    "-PreferenceJar=$server" \
    "-ParcCheckout=$arc" \
    -Pprobe=save-rows generateC
  bash tools/build_teavm_loader.sh \
    research/upstream-runtime/build/generated/teavm/c build/teavm-loader
}

case "${1:-}" in
  doctor)
    git --version
    bash --version | head -n 1
    if host_python="$(find_host_python)"; then
      "$host_python" --version
    fi
    if host_cc="$(find_host_cc)"; then
      "$host_cc" --version | head -n 1
    else
      echo 'Host C compiler unavailable on PATH.'
    fi
    if command -v arm-none-eabi-gcc >/dev/null 2>&1; then
      arm-none-eabi-gcc --version | head -n 1
    elif has_docker_devkitarm; then
      echo 'ARM toolchain: available via Docker (devkitpro/devkitarm:latest).'
    else
      echo 'ARM toolchain unavailable on PATH (and no local devkitpro/devkitarm:latest Docker image).'
    fi
    if command -v azahar >/dev/null 2>&1; then
      echo "Emulator: $(command -v azahar)"
    elif command -v flatpak >/dev/null 2>&1 && flatpak info org.azahar_emu.Azahar >/dev/null 2>&1; then
      echo 'Emulator: org.azahar_emu.Azahar (Flatpak)'
    else
      echo '3DS emulator (azahar) not installed.'
    fi
    ;;
  loader)
    build_teavm_loader || exit 1
    ;;
  build)
    make_args=()
    M3DS_BUILD_COMMIT="$(git rev-parse --short=12 HEAD 2>/dev/null || echo unknown)"
    M3DS_BUILD_DIRTY=0
    if [[ "$M3DS_BUILD_COMMIT" != "unknown" ]] &&
        ! git diff --quiet --ignore-submodules HEAD 2>/dev/null; then
      M3DS_BUILD_DIRTY=1
    fi
    export M3DS_BUILD_COMMIT M3DS_BUILD_DIRTY
    if [[ -n "${UPSTREAM_MINDUSTRY:-}" && -d "${UPSTREAM_MINDUSTRY:-}" ]] &&
        has_native_devkitarm; then
      ensure_devkitarm_env || {
        echo 'build: devkitARM is unavailable; source devkitPro 3dsvars.sh first.' >&2
        exit 2
      }
      if [[ ! -f build/teavm-loader/libm3dsloader.a ||
            "${M3DS_REBUILD_LOADER:-0}" == "1" ]]; then
        build_teavm_loader || {
          echo 'build: embedded TeaVM loader generation failed; refusing to link a stale or missing archive.' >&2
          exit 1
        }
      fi
      make_args+=("TEAVM_LOADER_DIR=$PWD/build/teavm-loader")
    fi
    if has_native_devkitarm; then
      ensure_devkitarm_env || true
      make "${make_args[@]}"
    elif has_docker_devkitarm; then
      if [[ -f build/teavm-loader/libm3dsloader.a ]]; then
        docker run --rm -u "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
          -e TEAVM_LOADER_DIR=/work/build/teavm-loader \
          -e M3DS_BUILD_COMMIT="$M3DS_BUILD_COMMIT" \
          -e M3DS_BUILD_DIRTY="$M3DS_BUILD_DIRTY" \
          devkitpro/devkitarm:latest bash -lc \
          'source /opt/devkitpro/3dsvars.sh && make TEAVM_LOADER_DIR=/work/build/teavm-loader'
      else
        if [[ -n "${UPSTREAM_MINDUSTRY:-}" ]]; then
          echo 'build: UPSTREAM_MINDUSTRY is set but build/teavm-loader/libm3dsloader.a is missing;' >&2
          echo 'build: the Docker build will link the weak stub without the embedded upstream loader.' >&2
        fi
        docker run --rm -u "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
          -e M3DS_BUILD_COMMIT="$M3DS_BUILD_COMMIT" \
          -e M3DS_BUILD_DIRTY="$M3DS_BUILD_DIRTY" \
          devkitpro/devkitarm:latest bash -lc \
          'source /opt/devkitpro/3dsvars.sh && make'
      fi
    else
      echo 'build: devkitARM is not installed locally and devkitpro/devkitarm:latest is unavailable in Docker.' >&2
      exit 2
    fi
    ;;
  test)
    bash -n dev.sh
    host_python="$(find_host_python)" || exit 1
    host_cc="$(find_host_cc)" || { echo 'test: no host C compiler found (install cc/gcc/clang or set CC).' >&2; exit 1; }
    for file in README.md AGENTS.md CONTRIBUTING.md SECURITY.md docs/architecture.md docs/research/java-to-native.md docs/development/automation-policy.md docs/rendering/citro2d-prototype.md docs/rendering/minimap.md docs/rendering/azahar-atlas-evidence.md docs/testing/parity-harness.md docs/hardware/deployment-and-logs.md docs/hardware/verification-runbook.md docs/hardware/emulator-batch-2026-11-23.md docs/hardware/emulator-batch-2026-11-24.md docs/hardware/emulator-batch-2026-11-24b.md tools/hw_evidence.py tests/tools/test_hw_evidence.py tools/hw_capture.py tests/tools/test_hw_capture.py tools/git_head_sha.sh tests/tools/test_git_head_sha.py docs/hardware/memory-budget.md docs/hardware/worker-scheduling.md docs/audio/ndsp-mixer.md docs/audio/asset-conversion.md docs/audio/azahar-evidence.md docs/net/upstream-protocol.md docs/porting/msav-verification.md docs/porting/campaign-verification.md docs/porting/campaign-progression.md docs/porting/factory-logistics.md docs/porting/production-power-liquids.md docs/porting/sd-storage-paths.md include/platform/save_slot.h src/platform/save_slot.c tests/platform/test_save_slot.c include/platform/msav_inflate.h src/platform/msav_inflate.c include/platform/msav_world.h src/platform/msav_world.c tests/platform/test_msav_world.c include/platform/world_rows.h src/platform/world_rows.c tests/platform/test_world_rows.c docs/porting/world-rows-bridge.md tests/fixtures/glacier-v13.msav tests/fixtures/glacier-v13-decoded.txt tests/fixtures/README.md include/platform/sector_catalog.h src/platform/sector_catalog.c tests/platform/test_sector_catalog.c docs/port-capabilities.json docs/progress-gauge.svg site/index.html .github/scripts/pr_automation.py .github/scripts/test_pr_automation.py .github/workflows/ai-pr-review.yml .github/workflows/upstream-arm11-smoke.yml .github/workflows/full-build.yml Makefile include/audio/audio_mixer.h src/audio/audio_mixer.c tests/audio/test_audio_mixer.c include/audio/audio_registry.h src/audio/audio_registry.c tests/audio/test_audio_registry.c include/audio/audio_events.h src/audio/audio_events.c tests/audio/test_audio_events.c include/audio/audio_ambient.h src/audio/audio_ambient.c tests/audio/test_audio_ambient.c include/net/mindustry_net.h src/net/mindustry_net.c tests/net/test_mindustry_net.c include/render/scene_2d.h src/render/scene_2d.c tests/render/test_scene_2d.c include/render/minimap.h src/render/minimap.c tests/render/test_minimap.c include/render/save_world_preview.h src/render/save_world_preview.c tests/render/test_save_world_preview.c include/sim/parity_scenario.h src/sim/parity_scenario.c tests/sim/test_parity_harness.c tests/parity/starter_copper_defense_v1.json include/platform/memory_budget.h src/platform/memory_budget.c tests/platform/test_memory_budget.c include/platform/frame_stats.h src/platform/frame_stats.c tests/platform/test_frame_stats.c include/platform/worker_pool.h src/platform/worker_pool.c tests/platform/test_worker_pool.c include/platform/worker_benchmark.h src/platform/worker_benchmark.c tests/platform/test_worker_benchmark.c include/platform/sd_paths.h src/platform/sd_paths.c tests/platform/test_sd_paths.c include/platform/settings_store.h src/platform/settings_store.c tests/platform/test_settings_store.c research/upstream-runtime/host/UpstreamSaveBaseline.java research/upstream-runtime/host/UpstreamAudioInventory.java research/upstream-runtime/host/UpstreamProgressionBaseline.java research/upstream-runtime/host/UpstreamCombatBaseline.java research/upstream-runtime/host/UpstreamNetSessionBaseline.java research/upstream-runtime/host/UpstreamCampaignPersistenceBaseline.java research/upstream-runtime/host/UpstreamProductionBaseline.java research/upstream-runtime/host/UpstreamFactoryBaseline.java research/upstream-runtime/host/UpstreamSaveResilienceProbe.java research/upstream-runtime/src/gameplay/java/UpstreamFactoryTickProbe.java research/upstream-runtime/src/gameplay/java/UpstreamProductionTickProbe.java tools/verify_azahar.py tools/check_azahar_report.py tests/tools/test_check_azahar_report.py tests/tools/test_verify_upstream_net.py tools/check_parity.py tools/device_deploy.py tools/check_main_stack.py tests/tools/test_check_main_stack.py tools/hw_capture.py tools/hw_evidence.py tools/port_progress.py tools/gen_content_catalog.py tools/gen_schematics_catalog.py tools/mechanics_parity.py tools/build_audio_assets.py tools/validate_audio_romfs.py tests/tools/test_validate_audio_romfs.py tools/verify_upstream_net.py tests/tools/verify_upstream_sprite_atlas.py tests/tools/test_verify_azahar.py tests/tools/test_check_parity.py tests/tools/test_device_deploy.py tests/tools/test_port_progress.py docs/mechanics-parity.json docs/mechanics-gauge.svg tools/mechanics_parity.py tests/tools/test_mechanics_parity.py tests/tools/test_audio_assets.py audio/upstream-audio-map.json audio/upstream-audio-triggers.json research/upstream-runtime/src/campaign-slot-discovery/java/UpstreamCampaignSlotDiscoveryProbe.java research/upstream-runtime/src/campaign-saves/java/UpstreamCampaignSavesProbe.java research/upstream-runtime/src/campaign-launch/java/UpstreamCampaignLaunchProbe.java research/upstream-runtime/src/campaign-sector-state/java/UpstreamCampaignSectorStateProbe.java research/upstream-runtime/src/campaign-planet/java/UpstreamCampaignPlanetStateProbe.java research/upstream-runtime/src/campaign-sector-info/java/UpstreamCampaignSectorInfoProbe.java research/upstream-runtime/src/campaign-sector-info/java/port/SectorInfoReflectionPolicy.java research/upstream-runtime/src/campaign-slot-meta/java/UpstreamCampaignSlotMetaProbe.java research/upstream-runtime/src/campaign-research/java/UpstreamCampaignResearchStateProbe.java research/upstream-runtime/src/campaign-settings/java/UpstreamCampaignSettingsProbe.java research/upstream-runtime/src/campaign-content/java/UpstreamCampaignContentStateProbe.java research/upstream-runtime/src/campaign-sector/java/UpstreamCampaignSectorProbe.java research/upstream-runtime/build.gradle include/ui/pause_menu.h src/ui/pause_menu.c tests/ui/test_pause_menu.c docs/ui/pause-menu.md include/ui/pause_overlay.h src/ui/pause_overlay.c tests/ui/test_pause_overlay.c include/ui/main_menu.h src/ui/main_menu.c tests/ui/test_main_menu.c docs/ui/main-menu.md include/ui/content_catalog.h src/ui/content_catalog.c include/ui/content_catalog_data.h tests/ui/test_content_catalog.c data/upstream-content.json tools/gen_content_catalog.py include/ui/schematics_catalog.h src/ui/schematics_catalog.c include/ui/schematics_catalog_data.h tests/ui/test_schematics_catalog.c data/upstream-schematics.json tools/gen_schematics_catalog.py include/ui/user_schematics.h src/ui/user_schematics.c tests/ui/test_user_schematics.c research/upstream-runtime/arm11/m3ds_world_fragment.h tests/render/test_world_fragment.c include/ui/touch_controls.h src/ui/touch_controls.c tests/ui/test_touch_controls.c docs/ui/touch-controls.md docs/rendering/asset-pipeline.md tools/verify_upstream_live_net.py tests/tools/test_verify_world_atlas.py research/upstream-runtime/arm11/m3ds_callsites.h research/upstream-runtime/arm11/compact_callsites.py tests/platform/test_callsites.c tests/tools/test_compact_callsites.py tools/verify_hud_variant_b.py tests/tools/test_verify_hud_variant_b.py docs/rendering/hud-comparison-variants.md research/upstream-runtime/src/network-render/java/UpstreamHudDeck.java research/upstream-runtime/src/network-render/host/UpstreamHudDeckReference.java research/upstream-runtime/src/terrain/java/UpstreamHudTarget.java; do
      test -s "$file" || { echo "Missing or empty: $file" >&2; exit 1; }
    done
    "$host_python" -m py_compile .github/scripts/pr_automation.py .github/scripts/test_pr_automation.py research/java-to-native/budget_model.py research/java-to-native/run_poc.py tools/verify_azahar.py tools/check_azahar_report.py tests/tools/test_check_azahar_report.py tests/tools/test_verify_upstream_net.py tools/check_parity.py tools/device_deploy.py tools/check_main_stack.py tests/tools/test_check_main_stack.py tools/hw_evidence.py tools/port_progress.py tools/mechanics_parity.py tools/build_audio_assets.py tools/validate_audio_romfs.py tests/tools/test_validate_audio_romfs.py tools/verify_upstream_net.py tests/tools/verify_upstream_sprite_atlas.py tests/tools/test_verify_azahar.py tests/tools/test_check_parity.py tests/tools/test_device_deploy.py tests/tools/test_port_progress.py tests/tools/test_git_head_sha.py tests/tools/test_mechanics_parity.py tests/tools/test_audio_assets.py research/upstream-runtime/arm11/compact_callsites.py tests/tools/test_compact_callsites.py tools/verify_hud_variant_b.py
    "$host_python" tools/port_progress.py --check
    "$host_python" tools/gen_content_catalog.py --check
    "$host_python" tools/gen_schematics_catalog.py --check
    "$host_python" tools/mechanics_parity.py --check
    "$host_python" -m unittest discover -s .github/scripts -p 'test_*.py'
    "$host_python" -m unittest discover -s tests/tools -p 'test_*.py'
    for file in docs/porting/combat-waves-pathfinding.md research/upstream-runtime/host/UpstreamCombatSimulationBaseline.java research/upstream-runtime/src/gameplay/java/UpstreamCombatTickProbe.java research/upstream-runtime/src/gameplay/java/UpstreamWaveRoutingProbe.java docs/porting/audio-runtime-bindings.md research/upstream-runtime/host/UpstreamAudioBaseline.java research/upstream-runtime/src/gameplay/java/UpstreamAudioTickProbe.java include/audio/audio_stream.h src/audio/audio_stream.c src/platform/3ds/ndsp_stream_backend.h src/platform/3ds/ndsp_stream_backend.c tests/audio/test_audio_stream.c docs/audio/music-streaming.md include/audio/audio_vorbis_stream.h src/audio/audio_vorbis_stream.c src/platform/3ds/tremor_stream_source.h src/platform/3ds/tremor_stream_source.c tests/audio/test_audio_vorbis_stream.c; do
      test -s "$file" || { echo "Missing or empty: $file" >&2; exit 1; }
    done

    mkdir -p build/host
    "$host_cc" -std=c11 -Wall -Wextra -Werror -Itests/platform/hid_mock -Iresearch/upstream-runtime/arm11 \
      research/upstream-runtime/arm11/m3ds_hid.c tests/platform/test_arm11_hid_focus.c \
      -o build/host/test_arm11_hid_focus
    ./build/host/test_arm11_hid_focus

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/render/scene_2d.c src/render/factory_demo.c src/sim/parity_scenario.c \
      tests/render/test_scene_2d.c -lm -o build/host/test_scene_2d
    ./build/host/test_scene_2d

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/render/minimap.c tests/render/test_minimap.c -o build/host/test_minimap
    ./build/host/test_minimap

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iresearch/upstream-runtime/arm11 \
      research/upstream-runtime/arm11/m3ds_planet_atmosphere.c tests/render/test_planet_atmosphere.c \
      -lm -o build/host/test_planet_atmosphere
    ./build/host/test_planet_atmosphere

    cc -std=c11 -Wall -Wextra -Werror -Iresearch/upstream-runtime/arm11 \
      research/upstream-runtime/arm11/m3ds_campaign_skybox.c tests/render/test_campaign_skybox.c \
      -lm -o build/host/test_campaign_skybox
    ./build/host/test_campaign_skybox

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/render/save_world_preview.c tests/render/test_save_world_preview.c \
      -o build/host/test_save_world_preview
    ./build/host/test_save_world_preview

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iresearch/upstream-runtime/arm11 \
      tests/render/test_world_fragment.c -lm -o build/host/test_world_fragment
    ./build/host/test_world_fragment
    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iresearch/upstream-runtime/arm11 \
      tests/render/test_quad_clip.c -lm -o build/host/test_quad_clip
    ./build/host/test_quad_clip
    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iresearch/upstream-runtime/arm11 \
      tests/render/test_unit_build.c -lm -o build/host/test_unit_build
    ./build/host/test_unit_build

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/ui/pause_menu.c tests/ui/test_pause_menu.c -o build/host/test_pause_menu
    ./build/host/test_pause_menu

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/ui/touch_controls.c tests/ui/test_touch_controls.c -o build/host/test_touch_controls
    ./build/host/test_touch_controls

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/ui/pause_overlay.c tests/ui/test_pause_overlay.c -lm -o build/host/test_pause_overlay
    ./build/host/test_pause_overlay

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/ui/main_menu.c src/ui/content_catalog.c src/ui/schematics_catalog.c \
      src/ui/user_schematics.c src/platform/msav_inflate.c \
      tests/ui/test_main_menu.c -o build/host/test_main_menu
    ./build/host/test_main_menu

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/ui/content_catalog.c tests/ui/test_content_catalog.c \
      -o build/host/test_content_catalog
    ./build/host/test_content_catalog

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/ui/schematics_catalog.c tests/ui/test_schematics_catalog.c \
      -o build/host/test_schematics_catalog
    ./build/host/test_schematics_catalog

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/ui/user_schematics.c src/platform/msav_inflate.c \
      tests/ui/test_user_schematics.c -o build/host/test_user_schematics
    ./build/host/test_user_schematics

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/hardware_profile.c tests/platform/test_hardware_profile.c -o build/host/test_hardware_profile
    ./build/host/test_hardware_profile

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/memory_budget.c tests/platform/test_memory_budget.c -o build/host/test_memory_budget
    ./build/host/test_memory_budget

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/frame_stats.c tests/platform/test_frame_stats.c \
      -o build/host/test_frame_stats
    ./build/host/test_frame_stats

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iresearch/upstream-runtime/arm11 \
      tests/platform/test_array_class_pool.c -o build/host/test_array_class_pool
    ./build/host/test_array_class_pool

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iresearch/upstream-runtime/arm11 \
      tests/platform/test_callsites.c -o build/host/test_callsites
    ./build/host/test_callsites

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/sd_paths.c tests/platform/test_sd_paths.c -o build/host/test_sd_paths
    ./build/host/test_sd_paths

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/worker_pool.c src/platform/worker_benchmark.c \
      tests/platform/test_worker_pool.c -pthread -o build/host/test_worker_pool
    ./build/host/test_worker_pool

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/worker_pool.c src/platform/worker_benchmark.c \
      tests/platform/test_worker_benchmark.c -pthread -o build/host/test_worker_benchmark
    ./build/host/test_worker_benchmark

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/sd_paths.c src/platform/settings_store.c \
      tests/platform/test_settings_store.c -o build/host/test_settings_store
    ./build/host/test_settings_store

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/save_slot.c src/platform/msav_inflate.c \
      tests/platform/test_save_slot.c -o build/host/test_save_slot
    ./build/host/test_save_slot

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/msav_inflate.c src/platform/msav_world.c \
      src/platform/world_rows.c tests/platform/test_msav_world.c \
      -o build/host/test_msav_world
    ./build/host/test_msav_world

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/msav_inflate.c src/platform/msav_world.c \
      src/platform/world_rows.c tests/platform/test_world_rows.c \
      -o build/host/test_world_rows
    ./build/host/test_world_rows

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/platform/save_slot.c src/platform/msav_inflate.c \
      src/platform/sector_catalog.c tests/platform/test_sector_catalog.c \
      -o build/host/test_sector_catalog
    ./build/host/test_sector_catalog

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/audio/audio_mixer.c tests/audio/test_audio_mixer.c -lm -o build/host/test_audio_mixer
    ./build/host/test_audio_mixer

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/audio/audio_mixer.c src/audio/audio_registry.c \
      tests/audio/test_audio_registry.c -o build/host/test_audio_registry
    ./build/host/test_audio_registry

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/audio/audio_mixer.c src/audio/audio_registry.c src/audio/audio_events.c \
      tests/audio/test_audio_events.c -o build/host/test_audio_events
    ./build/host/test_audio_events

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/audio/audio_mixer.c src/audio/audio_registry.c src/audio/audio_events.c \
      src/audio/audio_ambient.c tests/audio/test_audio_ambient.c \
      -o build/host/test_audio_ambient
    ./build/host/test_audio_ambient

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/audio/audio_stream.c tests/audio/test_audio_stream.c \
      -o build/host/test_audio_stream
    ./build/host/test_audio_stream

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/audio/audio_stream.c src/audio/audio_vorbis_stream.c \
      tests/audio/test_audio_vorbis_stream.c -o build/host/test_audio_vorbis_stream
    ./build/host/test_audio_vorbis_stream

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/net/mindustry_net.c src/net/mindustry_host_transport.c \
      tests/net/test_mindustry_net.c -o build/host/test_mindustry_net
    ./build/host/test_mindustry_net

    "$host_cc" -std=c11 -Wall -Wextra -Werror -Iinclude \
      src/net/mindustry_srv.c tests/net/test_mindustry_srv.c -o build/host/test_mindustry_srv
    ./build/host/test_mindustry_srv

    "$host_cc" -std=c11 -Wall -Wextra -Werror -O0 -Iinclude \
      src/sim/parity_scenario.c tests/sim/test_parity_harness.c -o build/host/test_parity_harness_o0
    ./build/host/test_parity_harness_o0
    "$host_cc" -std=c11 -Wall -Wextra -Werror -O2 -Iinclude \
      src/sim/parity_scenario.c tests/sim/test_parity_harness.c -o build/host/test_parity_harness_o2
    ./build/host/test_parity_harness_o2
    "$host_python" tools/check_parity.py \
      --fixture tests/parity/starter_copper_defense_v1.json \
      --binary build/host/test_parity_harness_o0 \
      --binary build/host/test_parity_harness_o2

    "$host_python" research/java-to-native/run_poc.py --require-compiler
    git diff --check HEAD
    echo 'All host and bootstrap checks passed.'
    ;;
  emu-test)
    test -s build/min3dstry.3dsx || { echo 'emu-test: build/min3dstry.3dsx missing; run ./dev.sh build first.' >&2; exit 2; }
    if [[ -z "${AZAHAR_BIN:-}" ]] &&
       ! command -v azahar >/dev/null 2>&1 &&
       ! command -v azahar.exe >/dev/null 2>&1 &&
       ! { command -v flatpak >/dev/null 2>&1 && flatpak info org.azahar_emu.Azahar >/dev/null 2>&1; }; then
      echo 'emu-test: no 3DS emulator (azahar) is installed.' >&2
      exit 2
    fi
    host_python="$(find_host_python)" || exit 1
    "$host_python" tools/verify_azahar.py "${@:2}"
    ;;
  run)
    test -s build/min3dstry.3dsx || { echo 'run: build/min3dstry.3dsx missing; run ./dev.sh build first.' >&2; exit 2; }
    if command -v azahar >/dev/null 2>&1; then
      exec azahar build/min3dstry.3dsx
    elif command -v flatpak >/dev/null 2>&1 && flatpak info org.azahar_emu.Azahar >/dev/null 2>&1; then
      exec flatpak run org.azahar_emu.Azahar build/min3dstry.3dsx
    else
      echo 'run: no 3DS emulator (azahar) is installed.' >&2
      exit 2
    fi
    ;;
  poc)
    host_python="$(find_host_python)" || exit 1
    "$host_python" research/java-to-native/run_poc.py --require-compiler
    ;;
  status)
    git status --short --branch
    ;;
  device)
    host_python="$(find_host_python)" || exit 1
    "$host_python" tools/device_deploy.py "${@:2}"
    ;;
  package)
    echo 'package: release packaging is pending.' >&2
    exit 2
    ;;
  *)
    echo 'Usage: ./dev.sh doctor|loader|build|test|emu-test|poc|run|device|package|status' >&2
    exit 2
    ;;
esac
