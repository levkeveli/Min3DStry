#!/usr/bin/env bash
set -euo pipefail
: "${DEVKITARM:?Set DEVKITARM with devkitPro's 3dsvars.sh}"
: "${DEVKITPRO:?Set DEVKITPRO with devkitPro's 3dsvars.sh}"
if [[ $# -lt 2 || $# -gt 4 ]]; then
    echo "Usage: $0 <TeaVM generated C directory> <new output directory> [--network|--singleplayer|--unified|--save-rows|--campaign-background] [terrain assets directory]" >&2
    exit 2
fi
arm11_opt="${M3DS_ARM11_OPT:--Os}"
case "$arm11_opt" in
    -O0|-O1|-O2|-O3|-Os|-Og) ;;
    *)
        echo "Unsupported M3DS_ARM11_OPT: $arm11_opt (use -O0, -O1, -O2, -O3, -Os, or -Og)" >&2
        exit 2
        ;;
esac
if [[ ${3:-} == --unified && ($# != 4 || $4 == --save-rows || ! -d $4) ]]; then
    echo "Unified builds require a terrain assets directory after --unified" >&2
    exit 2
fi
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
output="$2"
python3 "$root/prepare.py" "$1" "$output"
shift 2
native_network=()
native_input=()
stack_flags=()
title="Min3DStry Terrain"
subtitle="Mindustry v160.8 Glacier"
mode=${1:-}
if [[ $mode == --network || $mode == --unified ]]; then
    title="Min3DStry"
    repo="$root/../../.."
    native_network=(-I"$root" -I"$repo/include" -I"$repo/src/platform/3ds"
        "$root/m3ds_net_bridge.c" "$root/m3ds_live_audio.c" "$repo/src/net/mindustry_net.c" "$repo/src/platform/3ds/net_3ds.c")
fi
if [[ $mode == --singleplayer || $mode == --unified ]]; then
    title="Min3DStry"
    subtitle="Mindustry v160.8 Ground Zero"
    native_input=(-DM3DS_SINGLEPLAYER -I"$root" "$root/m3ds_input.c")
fi
if [[ $mode == --unified ]]; then
    subtitle="Mindustry v160.8"
    native_input+=("$root/m3ds_server_address.c")
fi
if [[ $mode == --network || $mode == --singleplayer || $mode == --unified ]]; then
    shift
elif [[ $mode == --campaign-background ]]; then
    # The simulation probe serializes the same stock campaign as the graphical game.
    stack_flags=(-DM3DS_SINGLEPLAYER)
    shift
fi
save_rows_flags=()
save_rows_sources=()
if [[ ${1:-} == --save-rows ]]; then
    repo="$root/../../.."
    save_rows_flags=(-I"$root" -I"$repo/include")
    save_rows_sources=("$root/m3ds_save_rows.c"
        "$repo/src/platform/world_rows.c" "$repo/src/platform/msav_world.c")
    shift
fi
terrain_flags=()
terrain_sources=()
terrain_libraries=()
package_flags=()
if [[ $# -gt 0 ]]; then
    if [[ $# -ne 1 || ! -d "$1" ]]; then
        echo "Expected one terrain assets directory" >&2
        exit 2
    fi
    if [[ ${#native_input[@]} -gt 0 && ! -d "$1/maps/default" ]]; then
        echo "Prepare singleplayer terrain assets with --singleplayer to include the original Custom Game maps" >&2
        exit 2
    fi
    if [[ ${#native_input[@]} -gt 0 &&
          ( ! -s "$1/maps/serpulo/groundZero.msav" || ! -s "$1/maps/erekir/onset.msav" ) ]]; then
        echo "Prepare singleplayer terrain assets with --singleplayer to include the original campaign maps" >&2
        exit 2
    fi
    if [[ ${#native_input[@]} -gt 0 && ! -s "$1/contributors" ]]; then
        echo "Prepare singleplayer terrain assets with --singleplayer to include the original credits" >&2
        exit 2
    fi
    if [[ ${#native_input[@]} -gt 0 && ! -s "$1/planets/serpulo.json" ]]; then
        echo "Prepare singleplayer terrain assets with --singleplayer to include the original planet data" >&2
        exit 2
    fi
    if [[ ( ${#native_network[@]} -gt 0 || ${#native_input[@]} -gt 0 ) &&
          ( ! -f "$1/bundles/bundle.properties" || ! -d "$1/world-atlas" || ! -f "$1/block_colors.png" ) ]]; then
        echo "Prepare multiplayer or singleplayer terrain assets to include the original bundles, atlas and block palette" >&2
        exit 2
    fi
    if [[ ( ${#native_network[@]} -gt 0 || ${#native_input[@]} -gt 0 ) &&
          ( ! -s "$1/logicids.dat" || ! -s "$1/logic-font.dat" ) ]]; then
        echo "Prepare multiplayer or singleplayer terrain assets to include the original logic IDs and font" >&2
        exit 2
    fi
    if [[ ${#native_input[@]} -gt 0 && ( ! -f "$1/sprites.aatls" || ! -f "$1/maps/groundZero.msav" ) ]]; then
        echo "Prepare singleplayer terrain assets with --singleplayer to include sprites.aatls and maps/groundZero.msav" >&2
        exit 2
    fi
    if [[ ( ${#native_input[@]} -gt 0 || ${#native_network[@]} -gt 0 ) && \
          ( ! -s "$1/weather/noiseAlpha.t3x" || ! -s "$1/weather/fog.t3x" ) ]]; then
        echo "Prepare multiplayer or singleplayer terrain assets to include both original weather textures" >&2
        exit 2
    fi
    terrain_flags=(-DM3DS_TERRAIN_RENDERER -I"$root" -I"$1")
    terrain_sources=("$root/m3ds_terrain_renderer.c")
    terrain_libraries=(-lcitro2d -lcitro3d)
    mkdir "$output/romfs"
    if [[ ${#native_network[@]} -gt 0 && -f "$1/sound-index.h" && -d "$1/audio" ]]; then
        terrain_flags+=(-DM3DS_LIVE_AUDIO)
        terrain_sources+=("$repo/src/audio/audio_mixer.c" "$repo/src/audio/audio_registry.c"
            "$repo/src/audio/audio_stream.c" "$repo/src/platform/3ds/ndsp_backend.c"
            "$repo/src/platform/3ds/ndsp_stream_backend.c")
        if [[ -f "$1/audio/music-manifest.json" ]]; then
            portlibs="$DEVKITPRO/portlibs/3ds"
            terrain_flags+=(-DM3DS_LIVE_MUSIC -I"$portlibs/include" -L"$portlibs/lib")
            terrain_sources+=("$repo/src/audio/audio_vorbis_stream.c"
                "$repo/src/platform/3ds/tremor_stream_source.c")
            terrain_libraries+=(-lvorbisidec -logg)
        fi
        cp -R "$1/audio" "$output/romfs/audio"
    fi
    cp "$1/sprites.t3x" "$output/romfs/terrain.t3x"
    if [[ -f "$1/sprites.aatls" ]]; then
        cp "$1/sprites.aatls" "$output/romfs/sprites.aatls"
    fi
    if [[ -d "$1/maps" ]]; then
        cp -R "$1/maps" "$output/romfs/maps"
    fi
    if [[ -d "$1/planets" ]]; then
        cp -R "$1/planets" "$output/romfs/planets"
    fi
    if [[ -f "$1/contributors" ]]; then
        cp "$1/contributors" "$output/romfs/contributors"
    fi
    if [[ -d "$1/bundles" ]]; then
        cp -R "$1/bundles" "$output/romfs/bundles"
    fi
    if [[ -f "$1/block_colors.png" ]]; then
        cp "$1/block_colors.png" "$output/romfs/block_colors.png"
    fi
    if [[ -f "$1/logicids.dat" ]]; then
        cp "$1/logicids.dat" "$output/romfs/logicids.dat"
    fi
    if [[ -f "$1/logic-font.dat" ]]; then
        cp "$1/logic-font.dat" "$output/romfs/logic-font.dat"
    fi
    if [[ -d "$1/catalog" ]]; then
        cp -R "$1/catalog" "$output/romfs/catalog"
    fi
    if [[ -d "$1/fonts" && -d "$1/icons" ]]; then
        cp -R "$1/fonts" "$1/icons" "$output/romfs/"
        portlibs="$DEVKITPRO/portlibs/3ds"
        terrain_flags+=(-DM3DS_STOCK_FONT -I"$portlibs/include/freetype2" -I"$portlibs/include" -L"$portlibs/lib")
        terrain_sources+=("$root/m3ds_stock_font.c" "$root/m3ds_stock_text.c")
        terrain_libraries+=(-lfreetype -lpng -lbz2 -lz)
    fi
    if [[ -d "$1/world-atlas" ]]; then
        terrain_flags+=(-DM3DS_WORLD_ATLAS)
        "$DEVKITPRO/tools/bin/picasso" -o "$output/m3ds_quad.shbin" "$root/m3ds_quad.v.pica"
        "$DEVKITPRO/tools/bin/bin2s" -a 4 -H "$output/nativeinclude/m3ds_quad_shbin.h" \
            "$output/m3ds_quad.shbin" > "$output/m3ds_quad_shader.s"
        terrain_sources+=("$output/m3ds_quad_shader.s")
        cp -R "$1/world-atlas" "$output/romfs/world-atlas"
    fi
    if [[ -d "$1/planet-meshes" ]]; then
        terrain_flags+=(-DM3DS_CAMPAIGN_PLANETS)
        "$DEVKITPRO/tools/bin/picasso" -o "$output/m3ds_planet.shbin" "$root/m3ds_planet.v.pica"
        "$DEVKITPRO/tools/bin/bin2s" -a 4 -H "$output/nativeinclude/m3ds_planet_shbin.h" \
            "$output/m3ds_planet.shbin" > "$output/m3ds_planet_shader.s"
        terrain_sources+=("$root/m3ds_planet_mesh.c" "$output/m3ds_planet_shader.s")
        "$DEVKITPRO/tools/bin/picasso" -o "$output/m3ds_atmosphere.shbin" "$root/m3ds_atmosphere.v.pica"
        "$DEVKITPRO/tools/bin/bin2s" -a 4 -H "$output/nativeinclude/m3ds_atmosphere_shbin.h" \
            "$output/m3ds_atmosphere.shbin" > "$output/m3ds_atmosphere_shader.s"
        terrain_sources+=("$root/m3ds_planet_atmosphere.c" "$output/m3ds_atmosphere_shader.s")
        cp -R "$1/planet-meshes" "$output/romfs/planet-meshes"
        if [[ -d "$1/planet-icons" && -d "$1/world-atlas" ]]; then
            terrain_flags+=(-DM3DS_CAMPAIGN_PLANET_MARKERS)
            terrain_sources+=("$root/m3ds_planet_markers.c")
            cp -R "$1/planet-icons" "$output/romfs/planet-icons"
        fi
    fi
    if [[ -d "$1/weather" ]]; then
        cp -R "$1/weather" "$output/romfs/weather"
    fi
    if [[ -d "$1/cubemaps/stars" && -d "$1/planet-meshes" ]]; then
        portlibs="$DEVKITPRO/portlibs/3ds"
        terrain_flags+=(-DM3DS_CAMPAIGN_SKYBOX -I"$portlibs/include" -L"$portlibs/lib")
        terrain_sources+=("$root/m3ds_campaign_skybox.c" "$root/m3ds_campaign_skybox_image.c")
        terrain_libraries+=(-lpng -lz)
        cp -R "$1/cubemaps" "$output/romfs/cubemaps"
    fi
    "$DEVKITPRO/tools/bin/smdhtool" --create "$title" "$subtitle" \
        "Min3DStry Contributors" "$DEVKITPRO/libctru/default_icon.png" "$output/upstream-probe.smdh"
    package_flags=(--smdh="$output/upstream-probe.smdh" --romfs="$output/romfs")
fi
# TODO: remove once TeaVM 0.16 C generates matching object-reference casts.
# Scoped opt-in: only probes that need it set M3DS_RELAX_POINTER_TYPES=1.
# Never set it globally; unrelated probes must keep the pointer-type diagnostic.
pointer_flags=()
if [[ "${M3DS_RELAX_POINTER_TYPES:-0}" == "1" ]]; then
    pointer_flags=(-Wno-error=incompatible-pointer-types)
fi
compiler="$DEVKITARM/bin/arm-none-eabi-gcc"
arch_flags=(-march=armv6k -mtune=mpcore -mfpu=vfp -mfloat-abi=hard -mtp=soft)
compile_flags=(-std=gnu11 -g "$arm11_opt" -fwrapv -D__3DS__ -mword-relocations
    "${arch_flags[@]}" -I"$output/nativeinclude" -I"$DEVKITPRO/libctru/include"
    "${terrain_flags[@]}" "${save_rows_flags[@]}" "${pointer_flags[@]}" "${stack_flags[@]}")
# Keep the original compiler layout for stock JSON writes. A split unified
# ROM exhausted the 3DS stack during the Ground Zero save replay.
case "$mode" in
    --unified|--singleplayer|--campaign-background) default_jobs=1 ;;
    *) default_jobs= ;;
esac
# The generated Java unit is far larger than one method. Thumb-1 conditional
# branches are only a few hundred bytes and ARM-mode calls are also distance
# limited, so build this unit as ARM with long calls: conditional branches then
# reach the whole address space and calls go through the literal pool.
# The runtime keeps hot accessors (instanceof, checkcast, bounds checks, class
# init, the GC write barrier) as static inline helpers across several headers.
# In the very large generated functions GCC stops inlining them and emits
# direct calls to the single out-of-line copies at the end of the unit, beyond
# the ARM11 branch range. Force every teavm_ inline helper inline; they are
# small by construction.
for header in "$output"/*.h; do
    sed -i -E 's/^(static inline|inline static) ([A-Za-z0-9_* ]+ )?(teavm_[A-Za-z0-9_]+)\(/\1 __attribute__((always_inline)) \2\3(/' \
        "$header"
done
# Partial inlining leaves .part.0 copies, and sibling-call optimization turns
# returns into plain b instructions; both can exceed ARM11 range. Long calls
# route the remaining extern/libc calls through the literal pool.
teavm_opt_flags=(-mlong-calls -fno-optimize-sibling-calls -fno-partial-inlining
    -fno-inline-functions-called-once)
teavm_sources=("$output/all.c")
if [[ "${M3DS_TEAVM_JOBS:-$default_jobs}" != 1 ]]; then
    python3 "$root/compile_teavm.py" "$output/all.c" "$output/objects" "$compiler" \
        "${compile_flags[@]}" "${teavm_opt_flags[@]}"
    teavm_sources=("$output"/objects/*.o)
else
    echo "UPSTREAM_TEAVM_FLAGS opt=${teavm_opt_flags[*]}"
    # Keep the assembly so an oversized Thumb-1 function reports its generated name.
    if ! "$compiler" -v "${compile_flags[@]}" "${teavm_opt_flags[@]}" -c "$output/all.c" \
        -o "$output/all.o" -save-temps=obj 2> "$output/teavm-compile.log"; then
        grep -m 1 -n -E '^[[:space:]]*\.(arm|thumb|code)' "$output/all.s" || true
        grep -m 1 'COLLECT_GCC_OPTIONS' "$output/teavm-compile.log" || true
        python3 "$root/report_branch_range.py" "$output/all.s" "$output/teavm-compile.log" || true
        cat "$output/teavm-compile.log" >&2
        exit 1
    fi
    teavm_sources=("$output/all.o")
fi
"$compiler" "${compile_flags[@]}" -L"$DEVKITPRO/libctru/lib" \
    -specs=3dsx.specs "${teavm_sources[@]}" "${native_network[@]}" "${native_input[@]}" \
    "${terrain_sources[@]}" "${save_rows_sources[@]}" \
    "${terrain_libraries[@]}" -lctru -lm -o "$output/upstream-probe.elf"
"$DEVKITPRO/tools/bin/3dsxtool" "$output/upstream-probe.elf" "$output/upstream-probe.3dsx" "${package_flags[@]}"
