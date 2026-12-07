import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
from linked_performance import check_cadence, read_reports, read_windows, summarize  # noqa: E402


def record(mode, zoom, fps, elapsed=5_000_000, memory=4_194_304, enemies=24):
    return (
        f"UPSTREAM_LINKED_PERF mode={mode} zoom={zoom} frames=120 fps_milli={fps} "
        f"elapsed_us={elapsed} p95_us=46000 max_us=74000 min_linear_free={memory} "
        f"enemies={enemies} turrets=12 loaded_belts=135"
    )


class LinkedPerformanceTest(unittest.TestCase):
    def test_cadence_does_not_count_a_copied_trace_twice(self):
        with tempfile.TemporaryDirectory() as directory:
            first = Path(directory) / "one.log"
            duplicate = Path(directory) / "copy.log"
            quarter = Path(directory) / "quarter.log"
            sample = record("offline", 1, 24000)
            first.write_text(sample + "\n", encoding="utf-8")
            duplicate.write_text("Copied device trace\n" + sample + "\n", encoding="utf-8")
            quarter.write_text(record("offline", 0.25, 24000), encoding="utf-8")
            self.assertEqual(len(read_reports([first, quarter], reject_repeated=True)), 2)
            for repeated in (first, duplicate):
                with self.subTest(repeated=repeated), self.assertRaisesRegex(ValueError, "timing windows repeat"):
                    read_reports([first, repeated], reject_repeated=True)

    def test_cadence_requires_both_offline_zooms_and_every_window_above_target(self):
        baseline = [record("offline", 1, 24000)] * 60
        quarter = [record("offline", 0.25, 24000)] * 60
        slow = record("offline", 0.25, 20000, elapsed=6_000_000)
        cases = (
            (baseline + quarter, []),
            (baseline + quarter[:-1], ["0.25×: 295.00 sampled seconds, need 300"]),
            (baseline + quarter[:-1] + [slow], ["0.25×: slowest window 20.000 FPS, need 24"]),
            (baseline + [record("client", 0.25, 24000)] * 60, ["0.25×: missing offline World timing windows"]),
        )
        for index, (records, issues) in enumerate(cases):
            with self.subTest(case=index):
                self.assertEqual(check_cadence(read_windows("\n".join(records))), issues)

    def test_group_by_mode_and_zoom_and_use_worst_timing(self):
        reports = "\n".join((
            "BENCH fps=60.0 p95_ms=17",
            "[MIN3DSTRY] " + record("offline", 1, 24000),
            "emulator prefix " + record("offline", 1, 20000, elapsed=6_000_000, memory=2_097_152, enemies=30),
            record("offline", 0.25, 24000),
            record("client", 1, 24000),
        ))
        table = summarize(read_windows(reports))
        self.assertIn("| offline | 1× | 2 | 11.00 | 20.00 | 46.00 | 74.00 | 2.00 | 30 |", table)
        self.assertIn("| offline | 0.25× | 1 | 5.00 |", table)
        self.assertIn("| client | 1× | 1 | 5.00 |", table)

    def test_wrong_duration_or_truncated_record_is_rejected(self):
        for trace in (record("offline", 1, 60000), record("offline", 1, 24000).rsplit(" ", 1)[0]):
            with self.subTest(trace=trace), self.assertRaisesRegex(ValueError, "Line 2: invalid"):
                read_windows("another log line\n" + trace)

    def test_azahar_joins_the_next_debug_chunk(self):
        prefix = "[  40.765761] Debug.Emulated <Debug> svc.cpp:OutputDebugString:1190: "
        trace = record("offline", 1, 24000)
        for field in ("turrets", "loaded_belts", "135"):
            start = trace.index(field) + 1
            padded = trace.replace(" enemies=", " camera=" + "0" * (184 - start) + " enemies=")
            chunked = prefix + padded[:192] + "\n\n" + prefix + padded[192:]
            with self.subTest(field=field):
                window, = read_windows(chunked)
                self.assertEqual((window.turrets, window.loaded_belts), (12, 135))

    def test_legacy_harness_is_not_playable_gameplay_evidence(self):
        with self.assertRaisesRegex(ValueError, "No linked World timing records"):
            read_windows("[MIN3DSTRY] BENCH fps=60.0 p95_ms=17")


if __name__ == "__main__":
    unittest.main()
