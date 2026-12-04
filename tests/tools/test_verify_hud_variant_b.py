import struct
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
import verify_hud_variant_b as hvb  # noqa: E402


class HudVariantBCtmTests(unittest.TestCase):
    def test_ctm_header_and_frame_layout(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            ctm = Path(tmp) / "movie.ctm"
            hvb.write_ctm(ctm, seconds=4,
                          buttons_at=[(1, hvb.KEY_X)],
                          taps=[(2, (15, 64))],
                          hold_x_start=True)
            data = ctm.read_bytes()
            magic, _, revision, _, _, _, _, frames, _ = struct.unpack("<4sQ20sQQ32sIQq156x", data[:256])
            self.assertEqual(magic, b"CTM\x1b")
            self.assertEqual(revision, bytes.fromhex("219d743a1e698101fe1ab8bef43e6563126c3c27"))
            self.assertEqual(frames, 4 * hvb.CTM_SAMPLES_PER_SECOND)
            self.assertGreater(len(data), 256 + frames)
            # X is held at boot and pressed again at second 1.
            self.assertIn(struct.pack("<BHhh", 0, hvb.KEY_X, 0, 0), data)
            # The catalog tap lands as a duplicated touch sample.
            self.assertIn(struct.pack("<BHHBx", 1, 15, 64, 1) * 2, data)

    def test_scenes_cover_the_comparison_set(self) -> None:
        self.assertEqual(
            hvb.SCENES,
            ("title", "ground-zero-idle", "build-catalog", "build-selected", "pause", "server-join"),
        )

    def test_sha256_matches_sha256sum(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            blob = Path(tmp) / "blob.bin"
            blob.write_bytes(bytes(range(256)) * 4096)
            import hashlib
            self.assertEqual(hvb.sha256(blob), hashlib.sha256(blob.read_bytes()).hexdigest())


if __name__ == "__main__":
    unittest.main()
