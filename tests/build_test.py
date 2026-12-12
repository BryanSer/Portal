"""Verify build routing without running Gradle or changing generated assets."""
import importlib.util
import os
from pathlib import Path
import sys
import unittest
from unittest.mock import call, patch


ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location("portal_build", ROOT / "tools/build.py")
build = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(build)


class BuildCommandTest(unittest.TestCase):
    def run_main(self, *arguments, origin="https://assets.example.test", hashes=None):
        with patch.object(sys, "argv", ["build.py", *arguments]), \
             patch.dict(os.environ, {"SHARED_ASSETS_ORIGIN": origin}, clear=True), \
             patch.object(build, "portal") as portal, \
             patch.object(build, "package_game", return_value=["same-skiko"], side_effect=hashes) as package, \
             patch.object(build.subprocess, "run") as run:
            build.main()
        return portal, package, run

    def assert_command(self, run, task, origin="https://assets.example.test", offline=False):
        run.assert_called_once()
        arguments, options = run.call_args
        expected = ["./gradlew", "--no-daemon", "--max-workers=2"]
        if offline:
            expected.append("--offline")
        expected.append(task)
        self.assertEqual(arguments, (expected,))
        self.assertEqual(options["cwd"], ROOT)
        self.assertIs(options["check"], True)
        self.assertEqual(options["env"]["SHARED_ASSETS_ORIGIN"], origin)
        self.assertEqual(options["env"].get("YARN_OFFLINE"), "true" if offline else None)

    def test_all_uses_one_root_gradle_process(self):
        portal, package, run = self.run_main("all")
        self.assert_command(run, ":build")
        portal.assert_called_once_with()
        self.assertEqual(package.call_args_list, [
            call("nana", "https://assets.example.test"),
            call("dream", "https://assets.example.test"),
        ])

    def test_single_game_only_requests_its_aggregate(self):
        for game in ("nana", "dream"):
            with self.subTest(game=game):
                portal, package, run = self.run_main(game)
                self.assert_command(run, f":games:{game}:build")
                portal.assert_not_called()
                package.assert_called_once_with(game, "https://assets.example.test")

    def test_offline_is_applied_to_the_shared_gradle_process(self):
        _, _, run = self.run_main("all", "--offline")
        self.assert_command(run, ":build", offline=True)

    def test_standalone_clears_inherited_shared_origin(self):
        _, package, run = self.run_main("all", "--standalone")
        self.assert_command(run, ":build", origin="")
        self.assertEqual(package.call_args_list, [call("nana", ""), call("dream", "")])

    def test_skip_gradle_still_packages_both_games(self):
        portal, package, run = self.run_main("all", "--skip-gradle")
        run.assert_not_called()
        portal.assert_called_once_with()
        self.assertEqual(package.call_count, 2)

    def test_portal_only_does_not_build_or_package_games(self):
        portal, package, run = self.run_main("portal")
        portal.assert_called_once_with()
        package.assert_not_called()
        run.assert_not_called()

    def test_mismatched_skiko_hashes_still_fail(self):
        with self.assertRaisesRegex(ValueError, "different Skiko runtimes"):
            self.run_main("all", "--skip-gradle", hashes=[["hash-a"], ["hash-b"]])


if __name__ == "__main__":
    unittest.main()
