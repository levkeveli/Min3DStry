#!/usr/bin/env python3
"""Unit tests for Variant C verification helpers."""

from __future__ import annotations

import struct
import tempfile
import unittest
from pathlib import Path

from tools import verify_hud_variant_c as vh


class VerifyHudVariantCTest(unittest.TestCase):
    def test_parse_frame_perf_averages_window(self) -> None:
        log = (
            "UPSTREAM_SP_READY unit=1 x=1 y=1 copper=0 wave=1\n"
            "UPSTREAM_FRAME_PERF frames=60 from=121,49 to=121,49 "
            "frame_us=960000 terrain_us=540000 bottom_us=120000\n"
        )
        rows = vh.parse_frame_perf(log)
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["frames"], 60)
        self.assertEqual(rows[0]["frame_ms"], 16.0)
        self.assertEqual(rows[0]["terrain_ms"], 9.0)
        self.assertEqual(rows[0]["bottom_ms"], 2.0)

    def test_write_ctm_header_and_nonzero_size(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            ctm = Path(tmp) / "test.ctm"
            vh.write_ctm(
                ctm,
                total_seconds=4,
                taps=((1, (168, 19)),),
                button_windows=((2, 3, vh.KEY_X),),
            )
            data = ctm.read_bytes()
            self.assertGreater(len(data), 256)
            magic = struct.unpack("<4s", data[:4])[0]
            self.assertEqual(magic, b"CTM\x1b")


if __name__ == "__main__":
    unittest.main()
