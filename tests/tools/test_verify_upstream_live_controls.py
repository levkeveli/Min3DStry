import re
import sys
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
import verify_upstream_live_net as live  # noqa: E402


class LiveControlsTests(unittest.TestCase):
    def verify(self, *, respawn, destroy=True, end_y=318.25882):
        dpad = "UPSTREAM_LIVE_CONTROLS_STOPPED unit=851 input=dpad x=766.35773 y=208.0896\n"
        circle_unit = 1081 if respawn else 851
        circle_x = 648 if respawn else 766.35773
        after = dpad
        if respawn:
            if destroy:
                after += "UPSTREAM_LIVE_UNIT_DESTROY id=851\n"
            after += "UPSTREAM_LIVE_CONTROLS_READY unit=1081 x=648.0 y=248.0\n"
        after += (
            f"UPSTREAM_LIVE_CONTROLS_MOVING unit={circle_unit} input=circle\n"
            f"UPSTREAM_LIVE_CONTROLS_STOPPED unit={circle_unit} input=circle x={circle_x} y={end_y}\n"
        )
        records = (
            "851 0 648 208", "851 165 766.35773 208.0896", "851 168 766.35773 208.0896",
            f"{circle_unit} 320 {circle_x} {end_y}", f"{circle_unit} 322 {circle_x} {end_y}",
        )
        position = re.compile(r"(\d+) (\d+) ([\d.]+) ([\d.]+)")
        server = Mock()
        with (
            patch.object(live.time, "sleep"),
            patch.object(live, "wait_for", side_effect=["ready", dpad, after, "wave=2"]),
            patch.object(live, "server_position", side_effect=[position.fullmatch(record) for record in records]),
        ):
            live.verify_controls(None, None, None, server, 1)
        server.stdin.write.assert_called_once_with("runwave\n")

    def test_ordinary_controls_keep_the_same_unit(self):
        self.verify(respawn=False)

    def test_controls_follow_the_stock_respawn(self):
        self.verify(respawn=True)

    def test_respawn_before_dpad_preserves_replacement_for_circle(self):
        dpad = (
            "UPSTREAM_LIVE_UNIT_DESTROY id=851\n"
            "UPSTREAM_LIVE_CONTROLS_READY unit=1081 x=680 y=248\n"
            "UPSTREAM_LIVE_CONTROLS_MOVING unit=1081 input=dpad\n"
            "UPSTREAM_LIVE_CONTROLS_STOPPED unit=1081 input=dpad x=700 y=248\n"
        )
        circle = dpad + "UPSTREAM_LIVE_CONTROLS_STOPPED unit=1081 input=circle x=700 y=270\n"
        records = ("851 0 648 208", "1081 10 700 248", "1081 11 700 248",
                   "1081 20 700 270", "1081 21 700 270")
        pattern = re.compile(r"(\d+) (\d+) (\d+) (\d+)")
        with (
            patch.object(live.time, "sleep"),
            patch.object(live, "wait_for", side_effect=["ready", dpad, circle, "wave=2"]),
            patch.object(live, "server_position", side_effect=[pattern.fullmatch(record) for record in records]),
        ):
            live.verify_controls(None, None, None, Mock(), 1)

    def test_an_unexplained_unit_change_fails(self):
        with self.assertRaisesRegex(RuntimeError, "without a stock respawn"):
            self.verify(respawn=True, destroy=False)

    def test_respawn_alone_does_not_count_as_movement(self):
        with self.assertRaisesRegex(RuntimeError, "did not settle"):
            self.verify(respawn=True, end_y=248.0)


if __name__ == "__main__":
    unittest.main()
