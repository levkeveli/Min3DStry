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
native_hid=()
stack_flags=()
title="Min3DStry Terrain"
subtitle="Mindustry v160.8 Glacier"
mode=${1:-}
if [[ $mode == --network || $mode == --unified ]]; then
    title="Min3DStry"
    repo="$root/../../.."
    native_network=(-I"$root" -I"$repo/include" -I"$repo/src/platform/3ds"
        "$root/m3ds_net_bridge.c" "$root/m3ds_host_net_bridge.c" "$root/m3ds_live_audio.c"
        "$repo/src/net/mindustry_net.c" "$repo/src/net/mindustry_host_transport.c"
        "$repo/src/net/mindustry_host_socket.c" "$repo/src/platform/3ds/net_3ds.c")
fi
if [[ $mode == --singleplayer || $mode == --unified ]]; then
    title="Min3DStry"
    subtitle="Mindustry v160.8 Ground Zero"
    native_input=(-DM3DS_SINGLEPLAYER -I"$root" "$root/m3ds_input.c")
fi
if [[ $mode == --unified ]]; then
    subtitle="Mindustry v160.8"
    native_input+=("$root/m3ds_server_address.c" "$root/m3ds_community_http.c" "$root/m3ds_community_probe.c")
    native_network+=("$repo/src/net/mindustry_srv.c")
fi
if [[ $mode == --network || $mode == --singleplayer || $mode == --unified ]]; then
    native_hid=("$root/m3ds_hid.c")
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
    if [[ $mode == --network || $mode == --singleplayer || $mode == --unified ]]; then
        # Same source revision as the pinned Arc build. Supply a verified local copy for offline builds.
        stb_header="$output/nativeinclude/stb_image.h"
        if [[ -n "${M3DS_STB_IMAGE:-}" ]]; then
            cp "$M3DS_STB_IMAGE" "$stb_header"
        else
            curl --fail --silent --show-error --location --retry 3 \
                https://raw.githubusercontent.com/nothings/stb/013ac3beddff3dbffafd5177e7972067cd2b5083/stb_image.h \
                -o "$stb_header"
        fi
        printf '594c2fe35d49488b4382dbfaec8f98366defca819d916ac95becf3e75f4200b3  %s\n' "$stb_header" | sha256sum -c -
        terrain_sources+=("$root/m3ds_canvas_jpeg.c")
    fi
    mkdir "$output/romfs"
    if [[ $mode == --unified ]]; then
        portlibs="$DEVKITPRO/portlibs/3ds"
        terrain_flags+=(-I"$portlibs/include" -L"$portlibs/lib")
        terrain_libraries+=(-lcurl -lmbedtls -lmbedx509 -lmbedcrypto -lz)
        cp "$repo/data/net/community-ca.pem" "$repo/data/net/community-ca.txt" "$output/romfs/"
    fi
    if [[ ${#native_network[@]} -gt 0 && -f "$1/sound-index.h" && -d "$1/audio" ]]; then
        terrain_flags+=(-DM3DS_LIVE_AUDIO)
        terrain_sources+=("$repo/src/audio/audio_mixer.c" "$repo/src/audio/audio_registry.c"
            "$repo/src/audio/audio_stream.c" "$repo/src/platform/3ds/ndsp_backend.c"
            "$repo/src/platform/3ds/ndsp_stream_backend.c")
        if [[ -f "$1/audio/music-manifest.json" ]]; then
            portlibs="$DEVKITPRO/portlibs/3ds"
            terrain_flags+=(-DM3DS_LIVE_MUSIC -I"$portlibs/include" -L"$portlibs/lib")
            terrain_sources+=("$repo/src/audio/audio_vorbis_stream.c"
                "$repo/src/platform/3ds/tremor_stream_source.c"
                "$repo/src/audio/audio_mp3_stream.c")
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
code_layout_flags=()
debug_flags=(-g)
if [[ $mode == --unified ]]; then
    # Keep generated calls relocatable so the linker can insert ARM branch veneers.
    code_layout_flags=(-ffunction-sections)
    # The unified C unit needs line tables for diagnostics. Full local-variable
    # DWARF makes cc1 exceed the hosted runner's memory before it can link.
    debug_flags=(-g1 -fno-var-tracking -fno-var-tracking-assignments)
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
compile_flags=(-std=gnu11 "${debug_flags[@]}" "$arm11_opt" -fwrapv -D__3DS__ -mword-relocations
    "${arch_flags[@]}" -I"$output/nativeinclude" -I"$DEVKITPRO/libctru/include"
    "${terrain_flags[@]}" "${save_rows_flags[@]}" "${pointer_flags[@]}" "${stack_flags[@]}" "${code_layout_flags[@]}")
# Keep the original compiler layout for stock JSON writes. A split unified
# ROM exhausted the 3DS stack during the Ground Zero save replay.
case "$mode" in
    --unified|--singleplayer|--campaign-background) default_jobs=1 ;;
    *) default_jobs= ;;
esac
# Let the linker place veneers between functions when the unified C
# translation unit grows past the ARM branch range.
if [[ "$mode" == --unified ]]; then
    compile_flags+=(-ffunction-sections)
fi
teavm_sources=("$output/all.c")
if [[ "${M3DS_TEAVM_JOBS:-$default_jobs}" != 1 ]]; then
    python3 "$root/compile_teavm.py" "$output/all.c" "$output/objects" "$compiler" "${compile_flags[@]}"
    teavm_sources=("$output"/objects/*.o)
fi
"$compiler" "${compile_flags[@]}" -L"$DEVKITPRO/libctru/lib" \
    -specs=3dsx.specs "${teavm_sources[@]}" "${native_network[@]}" "${native_input[@]}" "${native_hid[@]}" \
    "${terrain_sources[@]}" "${save_rows_sources[@]}" \
    "${terrain_libraries[@]}" -lctru -lm -o "$output/upstream-probe.elf"
"$DEVKITPRO/tools/bin/3dsxtool" "$output/upstream-probe.elf" "$output/upstream-probe.3dsx" "${package_flags[@]}"
