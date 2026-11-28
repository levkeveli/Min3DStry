"""Map Thumb/ARM branch-range assembler errors to the generated function and instruction."""

import bisect
import re
import sys

if len(sys.argv) < 3:
    raise SystemExit("usage: report_branch_range.py <all.s> <compiler.log>")

errors = []
with open(sys.argv[2], encoding="utf-8", errors="replace") as log:
    for line in log:
        match = re.search(r":(\d+): Error: branch out of range", line)
        if match:
            errors.append(int(match.group(1)))

wanted = set(errors[:8])
labels = []
found = {}
with open(sys.argv[1], encoding="utf-8", errors="replace") as asm:
    for number, line in enumerate(asm, 1):
        match = re.match(r"\s*\.type\s+(\S+),\s*%function", line)
        if match:
            labels.append((number, match.group(1)))
        if number in wanted:
            found[number] = line.strip()

lines = [number for number, _ in labels]
seen = set()
for number in errors[:8]:
    index = bisect.bisect_right(lines, number) - 1
    function = labels[index][1] if index >= 0 else "unknown"
    if function in seen:
        continue
    seen.add(function)
    print(f"UPSTREAM_BRANCH_RANGE line={number} function={function} insn={found.get(number, '')}")
