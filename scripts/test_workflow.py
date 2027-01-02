#!/usr/bin/env python3
"""Regression checks for the Tests workflow's SMT timeout/artifact layout."""

import unittest
from pathlib import Path

try:
    import yaml
except ImportError:  # pragma: no cover - optional local dependency
    yaml = None

WORKFLOW = Path(__file__).resolve().parent.parent / ".github" / "workflows" / "gradle_tests.yml"


@unittest.skipIf(yaml is None, "PyYAML is not installed")
class TestsWorkflowTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data = yaml.safe_load(WORKFLOW.read_text(encoding="utf-8"))
        cls.jobs = cls.data["jobs"]

    VCG_JOBS = ("gradle_test_vcg_ubuntu", "gradle_test_vcg_other")
    REST_JOBS = ("gradle_test_rest_ubuntu", "gradle_test_rest_other")
    TEST_JOBS = VCG_JOBS + REST_JOBS

    def test_vcg_and_rest_are_separate_jobs(self):
        for name in self.TEST_JOBS:
            self.assertIn(name, self.jobs)
        self.assertNotIn("gradle_test_on_merge", self.jobs)

    def test_vcg_runs_ubuntu_first_and_keeps_other_platforms_advisory(self):
        ubuntu = self.jobs["gradle_test_vcg_ubuntu"]
        other = self.jobs["gradle_test_vcg_other"]
        self.assertEqual(ubuntu["strategy"]["matrix"]["os"], ["ubuntu-latest"])
        self.assertEqual(other["strategy"]["matrix"]["os"], ["macos-26-intel", "windows-latest"])
        self.assertEqual(other["needs"], "gradle_test_vcg_ubuntu")
        self.assertTrue(other["continue-on-error"])
        for job in (ubuntu, other):
            self.assertEqual(job["name"], "gradle_test_vcg (${{ matrix.os }}, ${{ matrix.jdk }})")
        self.assertEqual(self.jobs["gradle_test_rest_ubuntu"]["strategy"]["matrix"]["os"], ["ubuntu-latest"])
        self.assertEqual(
            self.jobs["gradle_test_rest_other"]["strategy"]["matrix"]["os"],
            ["macos-26-intel", "windows-latest"],
        )

    def test_other_platforms_only_run_nightly_and_on_release_branch_pushes(self):
        triggers = self.data.get("on", self.data.get(True))
        self.assertIn("schedule", triggers)
        self.assertIn("releases/*", triggers["push"]["branches"])
        self.assertIn("prereleases/*", triggers["push"]["branches"])
        for name in ("gradle_test_vcg_other", "gradle_test_rest_other"):
            with self.subTest(job=name):
                condition = self.jobs[name]["if"]
                self.assertIn("github.event_name == 'schedule'", condition)
                self.assertIn("github.event_name == 'workflow_dispatch'", condition)
                self.assertIn("startsWith(github.ref_name, 'releases/')", condition)
                self.assertIn("startsWith(github.ref_name, 'prereleases/')", condition)
        for name in ("gradle_test_vcg_ubuntu", "gradle_test_rest_ubuntu"):
            self.assertNotIn("if", self.jobs[name])

    def test_job_timeout_exceeds_setup_plus_all_step_timeouts(self):
        # Leave at least 2 minutes for checkout/JDK/Z3 setup and 1 minute for
        # artifact upload after the slowest possible step timeout.
        setup_and_upload_minutes = 3
        for name in self.TEST_JOBS:
            with self.subTest(job=name):
                job = self.jobs[name]
                step_timeouts = sum(
                    step.get("timeout-minutes", 0)
                    for step in job["steps"]
                    if "timeout-minutes" in step
                )
                self.assertGreater(job["timeout-minutes"], step_timeouts + setup_and_upload_minutes)

    def test_gradle_test_steps_bound_each_test_method(self):
        # A hung test must fail on its own (naming itself, with the blocked thread's
        # stack) well before the step timeout kills Gradle and loses its report.
        import re

        for job_name in self.TEST_JOBS:
            with self.subTest(job=job_name):
                steps = [
                    step
                    for step in self.jobs[job_name]["steps"]
                    if "gradlew" in step.get("run", "") and re.search(r"(?<![\w-])test\b(?!-)", step["run"])
                ]
                self.assertTrue(steps, f"{job_name} has no Gradle test step")
                for step in steps:
                    match = re.search(r"-PtestMethodTimeout=(\d+)m\b", step["run"])
                    self.assertIsNotNone(match, f"{job_name}: {step['run']!r} sets no testMethodTimeout")
                    self.assertLess(int(match.group(1)), step["timeout-minutes"])

    def test_artifact_uploads_survive_failures_and_missing_files(self):
        for name in self.TEST_JOBS:
            uploads = [
                step for step in self.jobs[name]["steps"]
                if str(step.get("uses", "")).startswith("actions/upload-artifact")
            ]
            with self.subTest(job=name):
                self.assertTrue(uploads)
                for upload in uploads:
                    self.assertEqual(upload.get("if"), "always()")
                    self.assertEqual(upload.get("with", {}).get("if-no-files-found"), "ignore")

    def test_rest_artifacts_include_root_module_test_reports(self):
        for job_name in self.REST_JOBS:
            uploads = [
                step for step in self.jobs[job_name]["steps"]
                if str(step.get("uses", "")).startswith("actions/upload-artifact")
            ]
            with self.subTest(job=job_name):
                self.assertEqual(len(uploads), 1)
                paths = [line.strip() for line in uploads[0]["with"]["path"].splitlines()]
                self.assertIn("**/build/test-results/test/*.xml", paths)
                self.assertIn("**/build/reports/tests/test/", paths)
                self.assertIn("tools/cli/shell-tests/**/*.actual", paths)


if __name__ == "__main__":
    unittest.main()
