#!/usr/bin/env python3
"""Compare the pinned Rhino fixture on the JVM and in New 3DS Azahar."""

import argparse
from pathlib import Path
import re

from verify_stock_local_mod_discovery import capture_arm11_log

RESULT = ("UPSTREAM_STOCK_RHINO interpreter=ok module=ok unicode=ok "
          "java=ok proxy=ok slots=thread-safe collation=ok")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jvm-log", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    reference = args.jvm_log.read_text(encoding="utf-8").splitlines()
    if RESULT not in reference:
        raise AssertionError("The pinned Java fixture did not pass")
    args.output.mkdir(parents=True, exist_ok=True)
    (args.output / "stock-jvm.txt").write_text(RESULT + "\n", encoding="utf-8")
    fixture = args.output / "fixture"
    fixture.mkdir()
    capture_arm11_log(args.rom, args.azahar, fixture, args.output,
                      "mod-script-probe", re.escape(RESULT))
    print(RESULT)


if __name__ == "__main__":
    main()
