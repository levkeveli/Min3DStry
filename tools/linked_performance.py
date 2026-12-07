#!/usr/bin/env python3
"""Summarize playable linked World timing records from a captured log."""

import argparse
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
import re


RECORD = "UPSTREAM_LINKED_PERF"
FIELD = re.compile(r"(\w+)=([^\s]+)")
AZAHAR_DEBUG = re.compile(r"^\[\s*[\d.]+\] Debug\.Emulated .*?OutputDebugString:\d+: ?(.*)$")
AZAHAR_CHUNK_SIZE = 192


@dataclass(frozen=True)
class Window:
    mode: str
    zoom: float
    frames: int
    elapsed_us: int
    fps_milli: int
    p95_us: int
    max_us: int
    min_linear_free: int
    enemies: int
    turrets: int
    loaded_belts: int

    @classmethod
    def parse(cls, line):
        fields = dict(FIELD.findall(line.partition(RECORD)[2]))
        window = cls(
            mode=fields["mode"],
            zoom=float(fields["zoom"]),
            frames=int(fields["frames"]),
            elapsed_us=int(fields["elapsed_us"]),
            fps_milli=int(fields["fps_milli"]),
            p95_us=int(fields["p95_us"]),
            max_us=int(fields["max_us"]),
            min_linear_free=int(fields["min_linear_free"]),
            enemies=int(fields["enemies"]),
            turrets=int(fields["turrets"]),
            loaded_belts=int(fields["loaded_belts"]),
        )
        if (window.mode not in {"offline", "host", "client"} or window.zoom not in {0.25, 0.5, 1.0, 2.0}
                or window.frames != 120 or not 0 < window.p95_us <= window.max_us <= window.elapsed_us
                or min(window.min_linear_free, window.enemies, window.turrets, window.loaded_belts) < 0):
            raise ValueError("Invalid mode, zoom, interval, or workload count")
        if abs(window.fps_milli - window.frames * 1_000_000_000 // window.elapsed_us) > 1:
            raise ValueError("FPS disagrees with the window duration")
        return window


def read_windows(trace):
    windows = []
    lines = [(number, line) for number, line in enumerate(trace.splitlines(), start=1) if line.strip()]
    for index, (line_number, line) in enumerate(lines):
        if RECORD + " " not in line:
            continue
        # TeaVM writes this ASCII record in 192-byte debug chunks. Azahar logs
        # the next chunk separately, sometimes in the middle of a field.
        first = AZAHAR_DEBUG.fullmatch(line)
        if first and len(first[1]) == AZAHAR_CHUNK_SIZE and index + 1 < len(lines):
            second = AZAHAR_DEBUG.fullmatch(lines[index + 1][1])
            if second and re.fullmatch(r"[a-z_]*=?\d*(?: (?:turrets|loaded_belts)=\d+)*\s*", second[1]):
                line = first[1] + second[1]
        try:
            windows.append(Window.parse(line))
        except (KeyError, ValueError) as error:
            raise ValueError(f"Line {line_number}: invalid linked performance record ({error})") from error
    if not windows:
        raise ValueError("No linked World timing records")
    return windows


def summarize(windows):
    groups = defaultdict(list)
    for window in windows:
        groups[window.mode, window.zoom].append(window)
    rows = [
        "| Mode | Zoom | Windows | Sampled seconds | Min FPS | Worst p95 (ms) | Max interval (ms) "
        "| Min free linear MiB | Peak enemies | Peak turrets | Peak loaded belts |",
        "| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |",
    ]
    for (mode, zoom), samples in sorted(groups.items()):
        duration = sum(sample.elapsed_us for sample in samples) / 1_000_000
        fps = min(sample.fps_milli for sample in samples) / 1_000
        p95 = max(sample.p95_us for sample in samples) / 1_000
        worst = max(sample.max_us for sample in samples) / 1_000
        memory = min(sample.min_linear_free for sample in samples) / (1 << 20)
        enemies = max(sample.enemies for sample in samples)
        turrets = max(sample.turrets for sample in samples)
        belts = max(sample.loaded_belts for sample in samples)
        rows.append(f"| {mode} | {zoom:g}× | {len(samples)} | {duration:.2f} | {fps:.2f} | {p95:.2f} "
                    f"| {worst:.2f} | {memory:.2f} | {enemies} | {turrets} | {belts} |")
    return "\n".join(rows)


def check_cadence(windows):
    """Check the timing thresholds for the offline linked World workload."""
    issues = []
    for zoom in (1.0, 0.25):
        samples = [window for window in windows if window.mode == "offline" and window.zoom == zoom]
        if not samples:
            issues.append(f"{zoom:g}×: missing offline World timing windows")
            continue
        sampled_us = sum(sample.elapsed_us for sample in samples)
        if sampled_us < 300_000_000:
            issues.append(f"{zoom:g}×: {sampled_us / 1_000_000:.2f} sampled seconds, need 300")
        min_fps = min(sample.fps_milli for sample in samples) / 1_000
        if min_fps < 24:
            issues.append(f"{zoom:g}×: slowest window {min_fps:.3f} FPS, need 24")
    return issues


def read_reports(paths, reject_repeated=False):
    windows = []
    sources = {}
    for log in paths:
        try:
            samples = read_windows(log.read_text(encoding="utf-8", errors="replace"))
        except (OSError, ValueError) as error:
            raise ValueError(f"{log}: {error}") from error
        if reject_repeated:
            key = tuple(samples)
            if key in sources:
                raise ValueError(f"{log}: timing windows repeat {sources[key]}")
            sources[key] = log
        windows.extend(samples)
    return windows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", nargs="+", type=Path)
    parser.add_argument("--check-cadence", action="store_true",
                        help="Check sampled duration and minimum FPS for the offline 1× and 0.25× runs")
    args = parser.parse_args()
    try:
        windows = read_reports(args.log, reject_repeated=args.check_cadence)
        print(summarize(windows))
        if args.check_cadence:
            issues = check_cadence(windows)
            if issues:
                parser.exit(1, "\n".join(issues) + "\n")
            print("Linked World timing thresholds met for both zoom levels.")
    except ValueError as error:
        parser.exit(1, str(error) + "\n")


if __name__ == "__main__":
    main()
