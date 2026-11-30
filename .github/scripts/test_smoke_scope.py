#!/usr/bin/env python3
"""Unit tests for smoke_scope.py."""

import json
import sys
import unittest
from unittest.mock import patch
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import smoke_scope  # noqa: E402


class SmokeScopeTests(unittest.TestCase):
    def test_manual_and_unknown_events_run_full_suite(self) -> None:
        for event in ("workflow_dispatch", ""):
            scope = smoke_scope.classify_smoke_scope(["audio/upstream-audio-map.json"], event)
            self.assertTrue(scope["run_all"])
            self.assertTrue(scope["run_probes"])
            self.assertEqual(scope["probes"], smoke_scope.ALL_PROBES)
            self.assertTrue(scope["run_audio"])
            self.assertTrue(scope["run_factory"])
            self.assertTrue(scope["run_research_tree"])

    def test_shared_smoke_support_selects_both_replays(self) -> None:
        for path in (
            ".github/scripts/build_unified_arm11_smoke.sh",
            ".github/scripts/setup_smoke_azahar.sh",
            "tools/verify_azahar.py",
            "tools/UpstreamSpriteAtlas.java",
        ):
            with self.subTest(path=path):
                scope = smoke_scope.classify_smoke_scope(
                    ["tools/verify_offline_stock_audio.py", path], "pull_request"
                )
                self.assertTrue(scope["run_all"])
                self.assertTrue(scope["run_singleplayer"])
                self.assertTrue(scope["run_net"])
                self.assertTrue(scope["run_audio"])

    def test_empty_changed_files_fails_open_to_full_suite(self) -> None:
        scope = smoke_scope.classify_smoke_scope([], "pull_request")
        self.assertTrue(scope["run_all"])
        self.assertEqual(scope["probes"], smoke_scope.ALL_PROBES)

    def test_audio_only_pr_scopes_to_audio_jobs(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["audio/upstream-music-map.json", "tools/stage_music_assets.py"],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertFalse(scope["run_probes"])
        self.assertEqual(scope["probes"], [])
        self.assertTrue(scope["run_audio"])
        self.assertFalse(scope["run_net"])
        self.assertFalse(scope["run_save"])
        self.assertFalse(scope["run_combat"])

    def test_net_only_pr_scopes_to_net_job(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["src/net/mindustry_net.c", "tests/net/test_mindustry_net.c"],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertFalse(scope["run_probes"])
        self.assertTrue(scope["run_net"])
        self.assertFalse(scope["run_hosted_world"])
        self.assertFalse(scope["run_audio"])
        self.assertFalse(scope["run_production"])

    def test_hosted_world_adapter_selects_pc_join_replay(self) -> None:
        scope = smoke_scope.classify_smoke_scope(["src/net/mindustry_host_socket.c"], "pull_request")
        self.assertFalse(scope["run_all"])
        self.assertTrue(scope["run_net"])
        self.assertTrue(scope["run_hosted_world"])

    def test_single_campaign_probe_pr(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["research/upstream-runtime/src/campaign-research/java/UpstreamCampaignResearchStateProbe.java"],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertTrue(scope["run_probes"])
        self.assertEqual(scope["probes"], ["campaign-research"])
        self.assertFalse(scope["run_progression"])
        self.assertFalse(scope["run_save"])

    def test_combat_pr_includes_combat_and_wave_routing_probe(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["research/upstream-runtime/src/gameplay/java/UpstreamWaveRoutingProbe.java"],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertTrue(scope["run_probes"])
        self.assertEqual(scope["probes"], ["wave-routing"])
        self.assertTrue(scope["run_combat"])
        self.assertFalse(scope["run_factory"])
        self.assertFalse(scope["run_singleplayer"])

    def test_singleplayer_pr_scopes_to_singleplayer_baseline(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            [
                "research/upstream-runtime/src/singleplayer/java/UpstreamSinglePlayerSession.java",
                "tools/verify_upstream_singleplayer.py",
            ],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertFalse(scope["run_probes"])
        self.assertTrue(scope["run_singleplayer"])
        self.assertFalse(scope["run_factory"])
        self.assertFalse(scope["run_research_tree"])

    def test_stock_research_tree_replays_both_campaign_fixtures(self) -> None:
        for path in smoke_scope.RESEARCH_TREE_EXACT:
            with self.subTest(path=path):
                scope = smoke_scope.classify_smoke_scope([path], "pull_request")
                self.assertFalse(scope["run_all"])
                self.assertTrue(scope["run_singleplayer"])
                self.assertTrue(scope["run_research_tree"])
                self.assertEqual(smoke_scope.format_outputs(scope)["run_research_tree"], "true")

    def test_campaign_save_runs_backup_replay_with_the_unified_rom(self) -> None:
        for path in ("tools/verify_upstream_campaign_resume.py",
                     "research/upstream-runtime/src/singleplayer/java/UpstreamCampaignSave.java"):
            with self.subTest(path=path):
                scope = smoke_scope.classify_smoke_scope([path], "pull_request")
                self.assertTrue(scope["run_singleplayer"])
                self.assertTrue(scope["run_campaign_resume"])
                self.assertFalse(scope["run_all"])
                self.assertFalse(scope["run_net"])
                self.assertEqual(smoke_scope.format_outputs(scope)["run_campaign_resume"], "true")

    def test_host_campaign_reference_uses_singleplayer_baseline(self) -> None:
        for directory in ("singleplayer-campaign-host", "singleplayer-custom-host",
                          "singleplayer-research-host"):
            scope = smoke_scope.classify_smoke_scope(
                [f"research/upstream-runtime/src/{directory}/java/Reference.java"], "pull_request"
            )
            self.assertFalse(scope["run_all"])
            self.assertTrue(scope["run_singleplayer"])
            self.assertFalse(scope["run_probes"])

    def test_wave_only_shutdown_change_uses_wave_probe(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["research/upstream-runtime/src/gameplay/java/ProbeListenerShutdown.java"],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertEqual(scope["probes"], ["wave-routing"])
        self.assertFalse(scope["run_combat"])

    def test_multi_scope_and_unrelated_docs(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            [
                "docs/audio/music-assets.md",
                "audio/upstream-audio-map.json",
                "tools/verify_upstream_net.py",
                "research/upstream-runtime/src/campaign-launch/java/UpstreamCampaignLaunchProbe.java",
            ],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertTrue(scope["run_audio"])
        self.assertTrue(scope["run_net"])
        self.assertTrue(scope["run_probes"])
        self.assertEqual(scope["probes"], ["campaign-launch"])
        self.assertFalse(scope["run_combat"])

    def test_installed_mod_startup_change_requests_the_replay_and_rom(self) -> None:
        scope = smoke_scope.classify_smoke_scope(["tools/verify_stock_mod_startup.py"], "pull_request")
        self.assertTrue(scope["run_net"])
        self.assertTrue(scope["run_mod_startup"])
        self.assertEqual(smoke_scope.format_outputs(scope)["run_mod_startup"], "true")
        other = smoke_scope.classify_smoke_scope(["tools/verify_stock_local_mod_content.py"], "pull_request")
        self.assertFalse(other["run_mod_startup"])

    def test_installed_mod_dependencies_preserve_other_verification(self) -> None:
        cases = {
            "include/net/mindustry_net.h": False,
            "research/upstream-runtime/arm11/m3ds_net_bridge.c": True,
            "research/upstream-runtime/src/network-live/java/UpstreamPlayerIdentity.java": True,
            "research/upstream-runtime/src/singleplayer/java/UpstreamSinglePlayerSession.java": True,
            "research/upstream-runtime/src/content/java/UpstreamWorldLoadProbe.java": True,
            "research/upstream-runtime/build.gradle": True,
        }
        for path, offline_required in cases.items():
            with self.subTest(path=path):
                scope = smoke_scope.classify_smoke_scope([path], "pull_request")
                self.assertTrue(scope["run_net"])
                self.assertTrue(scope["run_mod_startup"])
                self.assertEqual(scope["run_singleplayer"], offline_required)

    def test_processor_editor_uses_the_unified_rom_without_requiring_the_campaign_replay(self) -> None:
        for path in ("tools/verify_stock_processor_editor.py",
                     "research/upstream-runtime/src/network-live/java/UpstreamLogicStatements.java"):
            with self.subTest(path=path):
                scope = smoke_scope.classify_smoke_scope([path], "pull_request")
                self.assertTrue(scope["run_processor_editor"])
                self.assertTrue(scope["run_singleplayer"])
                self.assertFalse(scope["run_campaign_resume"])
                self.assertEqual(smoke_scope.format_outputs(scope)["run_processor_editor"], "true")
        scope = smoke_scope.classify_smoke_scope(["tools/verify_upstream_campaign_resume.py"], "pull_request")
        self.assertFalse(scope["run_processor_editor"])

    def test_shared_runtime_or_workflow_changes_fail_open_to_full_suite(self) -> None:
        full_triggers = [
            "research/upstream-runtime/build.gradle",
            "research/upstream-runtime/arm11/prepare.py",
            "research/upstream-runtime/src/world/java/UpstreamSaveRowsProbe.java",
            ".github/workflows/upstream-arm11-smoke.yml",
            ".github/scripts/smoke_scope.py",
            ".github/scripts/fetch_upstream_v160.sh",
        ]
        for path in full_triggers:
            scope = smoke_scope.classify_smoke_scope([path], "pull_request")
            self.assertTrue(scope["run_all"], msg=f"expected full suite for {path}")
            self.assertEqual(scope["probes"], smoke_scope.ALL_PROBES)

    def test_live_audio_pr_matches_real_cache_change(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["research/upstream-runtime/arm11/m3ds_live_audio.c",
             "research/upstream-runtime/README.md", "tools/verify_upstream_live_net.py"],
            "pull_request",
        )
        self.assertFalse(scope["run_all"])
        self.assertTrue(scope["run_audio"])
        self.assertTrue(scope["run_net"])
        self.assertFalse(scope["run_combat"])
        self.assertFalse(scope["run_probes"])

    def test_live_graphics_checks_both_session_types(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["research/upstream-runtime/arm11/m3ds_terrain_renderer.c"], "push"
        )
        self.assertFalse(scope["run_all"])
        self.assertTrue(scope["run_net"])
        self.assertTrue(scope["run_singleplayer"])
        self.assertFalse(scope["run_audio"])
        self.assertFalse(scope["run_probes"])

    def test_docs_only_changes_do_not_schedule_probes(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["research/upstream-runtime/README.md", "README.md"], "pull_request"
        )
        self.assertFalse(any(value for key, value in scope.items() if key.startswith("run_")))

    def test_unclassified_non_doc_trigger_runs_full_suite(self) -> None:
        scope = smoke_scope.classify_smoke_scope(["tools/new_runtime_input.py"], "push")
        self.assertTrue(scope["run_all"])

    def test_push_files_use_exact_commit_pair_and_keep_both_rename_paths(self) -> None:
        before, after = "a" * 40, "b" * 40
        with patch.object(smoke_scope.subprocess, "run") as run:
            run.return_value.stdout = "audio/old.json\0docs/new.json\0"
            self.assertEqual(smoke_scope.push_changed_files(before, after),
                             ["audio/old.json", "docs/new.json"])
            self.assertEqual(run.call_args.args[0],
                             ["git", "diff", "--no-renames", "--name-only", "-z", before, after, "--"])
            self.assertEqual(smoke_scope.push_changed_files("--bad", after), [])

    def test_format_outputs_json_valid(self) -> None:
        scope = smoke_scope.classify_smoke_scope(
            ["research/upstream-runtime/host/UpstreamFactoryBaseline.java"],
            "pull_request",
        )
        out = smoke_scope.format_outputs(scope)
        self.assertEqual(out["run_factory"], "true")
        self.assertEqual(out["run_probes"], "false")
        self.assertEqual(json.loads(out["probes_json"]), [])


if __name__ == "__main__":
    unittest.main()
