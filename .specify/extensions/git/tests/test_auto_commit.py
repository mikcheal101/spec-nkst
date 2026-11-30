#!/usr/bin/env python3
"""Guard tests for the Python auto-commit hook (HIGH #6).

Each test copies auto_commit.py into a temporary git repository and runs the
copy there, so the hook resolves its project root inside the temp repo and can
never stage or commit the real checkout. Run with PYTHONDONTWRITEBYTECODE=1 to
avoid writing __pycache__ into the source tree.
"""

from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "python" / "auto_commit.py"


def _run(args: list[str], cwd: Path, env: dict[str, str] | None = None):
    return subprocess.run(args, cwd=cwd, capture_output=True, text=True, env=env)


class AutoCommitScriptTest(unittest.TestCase):
    def _prepare_repo(self, root: Path, config: str) -> Path:
        extension = root / ".specify" / "extensions" / "git"
        extension.mkdir(parents=True, exist_ok=True)
        (extension / "git-config.yml").write_text(config, encoding="utf-8")
        scripts = extension / "scripts" / "python"
        scripts.mkdir(parents=True, exist_ok=True)
        script = scripts / "auto_commit.py"
        shutil.copy2(SCRIPT, script)
        for args in (
            ["git", "init", "-q"],
            ["git", "config", "user.email", "test@example.com"],
            ["git", "config", "user.name", "Phase 24 Test"],
        ):
            self.assertEqual(_run(args, root).returncode, 0, args)
        (root / "fixture.txt").write_text("fixture\n", encoding="utf-8")
        return script

    def _hook_env(self) -> dict[str, str]:
        return {
            **os.environ,
            "PYTHONDONTWRITEBYTECODE": "1",
            "SPECKIT_AUTO_COMMIT_PATHS": "fixture.txt",
        }

    def test_enabled_event_commits_only_allowlisted_path_in_temp_repo(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            script = self._prepare_repo(
                root,
                'auto_commit:\n  after_implement:\n    enabled: true\n'
                '    message: "Phase 24 hook test"\n',
            )
            result = _run(
                [sys.executable, str(script), "after_implement"], root, self._hook_env()
            )
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("[OK] Changes committed", result.stderr)
            subject = _run(["git", "log", "-1", "--pretty=%s"], root).stdout.strip()
            self.assertEqual(subject, "Phase 24 hook test")
            committed = _run(
                ["git", "show", "--name-only", "--pretty=format:", "HEAD"], root
            ).stdout
            self.assertIn("fixture.txt", committed)
            self.assertNotIn("git-config.yml", committed)

    def test_disabled_event_leaves_temp_repo_uncommitted(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            script = self._prepare_repo(
                root,
                "auto_commit:\n  default: false\n  after_implement:\n    enabled: false\n",
            )
            result = _run(
                [sys.executable, str(script), "after_implement"], root, self._hook_env()
            )
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertNotEqual(
                _run(["git", "rev-parse", "--verify", "HEAD"], root).returncode, 0
            )


if __name__ == "__main__":
    unittest.main()
