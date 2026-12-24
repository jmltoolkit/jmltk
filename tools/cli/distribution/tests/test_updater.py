#!/usr/bin/env python3
"""Tests for the jmltk in-place updater."""

import http.server
import io
import os
import shutil
import stat
import sys
import tempfile
import threading
import unittest
import urllib.request
import zipfile
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

DISTRIBUTION = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(DISTRIBUTION / "bin"))

import updater  # noqa: E402


def make_distribution_zip(path: Path, *, extra_entries=None) -> None:
    with zipfile.ZipFile(path, "w") as archive:
        info = zipfile.ZipInfo("bin/jmltk")
        info.external_attr = (0o100755 << 16)
        archive.writestr(info, "#!/bin/sh\necho jmltk\n")
        archive.writestr("lib/jmltk-1.2.3.jar", b"new-jar")
        archive.writestr("README.md", "new readme\n")
        for name, data in (extra_entries or {}).items():
            archive.writestr(name, data)


def make_release(*, asset_name="jmltk-1.2.3.zip", published="2026-08-18T12:34:56Z"):
    return {
        "name": "jmltk 1.2.3",
        "tag_name": "v1.2.3",
        "published_at": published,
        "draft": False,
        "prerelease": False,
        "assets": [
            {
                "name": asset_name,
                "browser_download_url": f"https://example.invalid/{asset_name}",
            }
        ],
        "zipball_url": "https://api.github.com/repos/jmltoolkit/jmltk/zipball/v1.2.3",
    }


class DateParsingTest(unittest.TestCase):
    def test_naive_timestamp_is_utc(self):
        parsed = updater.parse_github_date("2026-08-18T12:34:56")
        self.assertEqual(datetime(2026, 8, 18, 12, 34, 56, tzinfo=timezone.utc), parsed)

    def test_utc_z_timestamp(self):
        parsed = updater.parse_github_date("2026-08-18T12:34:56Z")
        self.assertEqual(datetime(2026, 8, 18, 12, 34, 56, tzinfo=timezone.utc), parsed)

    def test_offset_is_converted_to_utc(self):
        parsed = updater.parse_github_date("2026-08-18T14:34:56+02:00")
        self.assertEqual(datetime(2026, 8, 18, 12, 34, 56, tzinfo=timezone.utc), parsed)

    def test_fractional_seconds_three_to_nine_digits(self):
        cases = {
            "2026-08-18T12:34:56.123Z": 123000,
            "2026-08-18T12:34:56.123456Z": 123456,
            "2026-08-18T12:34:56.123456789Z": 123456,
        }
        for text, micros in cases.items():
            with self.subTest(text=text):
                parsed = updater.parse_github_date(text)
                self.assertEqual(
                    datetime(2026, 8, 18, 12, 34, 56, micros, tzinfo=timezone.utc),
                    parsed,
                )

    def test_naive_and_z_compare_equal(self):
        naive = updater.parse_github_date("2026-08-18T12:34:56")
        z = updater.parse_github_date("2026-08-18T12:34:56Z")
        self.assertEqual(naive, z)


class UpdateTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.temp = Path(self._tmp.name)
        self.target = self.temp / "install"
        self.target.mkdir()
        (self.target / "bin").mkdir()
        (self.target / "bin" / "stale-tool").write_text("old")
        (self.target / "lib").mkdir()
        (self.target / "lib" / "stale-0.1.jar").write_text("old jar")
        (self.target / "README.md").write_text("old readme")
        (self.target / updater.RELEASE_DATE_FILE_NAME).write_text(
            "2020-01-01T00:00:00Z\n", encoding="utf-8"
        )
        self.zip_path = self.temp / "release.zip"
        make_distribution_zip(self.zip_path)

    def tearDown(self):
        self._tmp.cleanup()

    def _patch_release(self, release=None):
        release = release or make_release()

        def fake_download(url, destination):
            shutil.copyfile(self.zip_path, destination)

        return (
            mock.patch.object(updater, "get_latest_release", return_value=release),
            mock.patch.object(updater, "download_file", side_effect=fake_download),
        )

    def test_successful_update_removes_stale_jars(self):
        p1, p2 = self._patch_release()
        with p1, p2:
            self.assertTrue(updater.update(self.target, include_prereleases=True))

        self.assertTrue((self.target / "bin" / "jmltk").is_file())
        self.assertTrue((self.target / "lib" / "jmltk-1.2.3.jar").is_file())
        self.assertFalse((self.target / "lib" / "stale-0.1.jar").exists())
        self.assertFalse((self.target / "bin" / "stale-tool").exists())
        self.assertEqual("new readme\n", (self.target / "README.md").read_text())
        self.assertEqual(
            "2026-08-18T12:34:56Z\n",
            (self.target / updater.RELEASE_DATE_FILE_NAME).read_text(encoding="utf-8"),
        )
        self.assertEqual([], list(self.target.glob(".jmltk-update-*")))
        if os.name != "nt":
            self.assertTrue(os.access(self.target / "bin" / "jmltk", os.X_OK))

    def test_rejects_release_without_distribution_asset(self):
        release = make_release()
        release["assets"] = []
        with mock.patch.object(updater, "get_latest_release", return_value=release), mock.patch.object(
            updater, "download_file"
        ) as download:
            with self.assertRaises(RuntimeError):
                updater.update(self.target, include_prereleases=True)
        download.assert_not_called()
        self.assertEqual(
            "2020-01-01T00:00:00Z\n",
            (self.target / updater.RELEASE_DATE_FILE_NAME).read_text(encoding="utf-8"),
        )

    def test_find_zip_url_does_not_fall_back_to_source_zipball(self):
        release = make_release()
        release["assets"] = []
        with self.assertRaises(RuntimeError):
            updater.find_zip_url(release)

    def test_rejects_source_archive_layout(self):
        source_zip = self.temp / "source.zip"
        with zipfile.ZipFile(source_zip, "w") as archive:
            archive.writestr("jmltk-main/src/main/java/Foo.java", "class Foo {}")
            archive.writestr("jmltk-main/README.md", "source")
        release = make_release()

        def fake_download(url, destination):
            shutil.copyfile(source_zip, destination)

        with mock.patch.object(updater, "get_latest_release", return_value=release), mock.patch.object(
            updater, "download_file", side_effect=fake_download
        ):
            with self.assertRaises(RuntimeError):
                updater.update(self.target, include_prereleases=True)

        self.assertTrue((self.target / "lib" / "stale-0.1.jar").exists())
        self.assertEqual(
            "2020-01-01T00:00:00Z\n",
            (self.target / updater.RELEASE_DATE_FILE_NAME).read_text(encoding="utf-8"),
        )
        self.assertEqual([], list(self.target.glob(".jmltk-update-*")))

    def test_does_not_write_through_symlinks(self):
        outside = self.temp / "outside"
        outside.mkdir()
        outside_file = outside / "victim.txt"
        outside_file.write_text("untouched")
        outside_lib = outside / "lib"
        outside_lib.mkdir()
        (outside_lib / "victim.jar").write_text("untouched jar")

        # Replace bin with a symlink escaping the install directory and place a
        # nested symlink inside lib pointing outside.
        shutil.rmtree(self.target / "bin")
        self.target.joinpath("bin").symlink_to(outside)
        (self.target / "lib" / "escape.jar").symlink_to(outside_file)
        (self.target / "README.md").unlink()
        (self.target / "README.md").symlink_to(outside_file)

        p1, p2 = self._patch_release()
        with p1, p2:
            self.assertTrue(updater.update(self.target, include_prereleases=True))

        self.assertEqual("untouched", outside_file.read_text())
        self.assertEqual("untouched jar", (outside_lib / "victim.jar").read_text())
        self.assertFalse((outside / "jmltk").exists())
        self.assertFalse((self.target / "bin").is_symlink())
        self.assertTrue((self.target / "bin" / "jmltk").is_file())
        self.assertFalse((self.target / "README.md").is_symlink())
        self.assertEqual("new readme\n", (self.target / "README.md").read_text())
        self.assertTrue((self.target / "lib" / "jmltk-1.2.3.jar").is_file())

    def test_failure_during_staging_cleans_up_and_preserves_installation(self):
        p1, p2 = self._patch_release()
        original_copytree = shutil.copytree

        def failing_copytree(src, dst, *args, **kwargs):
            Path(dst).mkdir(parents=True, exist_ok=True)
            (Path(dst) / "partial").write_text("partial")
            raise OSError("simulated disk full")

        with p1, p2, mock.patch.object(
            updater.shutil, "copytree", side_effect=failing_copytree
        ):
            with self.assertRaises(OSError):
                updater.update(self.target, include_prereleases=True)

        self.assertTrue((self.target / "lib" / "stale-0.1.jar").exists())
        self.assertEqual("old", (self.target / "bin" / "stale-tool").read_text())
        self.assertEqual("old readme", (self.target / "README.md").read_text())
        self.assertEqual(
            "2020-01-01T00:00:00Z\n",
            (self.target / updater.RELEASE_DATE_FILE_NAME).read_text(encoding="utf-8"),
        )
        self.assertEqual([], list(self.target.glob(".jmltk-update-*")))
        self.assertEqual(original_copytree, shutil.copytree)


class ExtractionTest(unittest.TestCase):
    def test_safe_extract_rejects_parent_traversal(self):
        with tempfile.TemporaryDirectory() as tmp:
            temp = Path(tmp)
            archive_path = temp / "evil.zip"
            with zipfile.ZipFile(archive_path, "w") as archive:
                archive.writestr("../escape.txt", "escape")
            destination = temp / "out"
            destination.mkdir()
            with self.assertRaises(RuntimeError):
                updater.safe_extract(archive_path, destination)
            self.assertFalse((temp / "escape.txt").exists())
            self.assertFalse((destination.parent / "escape.txt").exists())

    def test_safe_extract_rejects_absolute_paths(self):
        with tempfile.TemporaryDirectory() as tmp:
            temp = Path(tmp)
            archive_path = temp / "evil.zip"
            with zipfile.ZipFile(archive_path, "w") as archive:
                archive.writestr("/abs-escape.txt", "escape")
            destination = temp / "out"
            destination.mkdir()
            with self.assertRaises(RuntimeError):
                updater.safe_extract(archive_path, destination)


class _RecordingHandler(http.server.BaseHTTPRequestHandler):
    received_auth = []
    redirect_to = None

    def do_GET(self):
        self.__class__.received_auth.append(self.headers.get("Authorization"))
        if self.path == "/redirect":
            self.send_response(302)
            self.send_header("Location", self.__class__.redirect_to or "/target")
            self.end_headers()
            return
        self.send_response(200)
        self.send_header("Content-Length", "2")
        self.end_headers()
        self.wfile.write(b"ok")

    def log_message(self, format, *args):
        pass


class _TestServer:
    def __init__(self, redirect_to=None):
        handler = type(
            "Handler",
            (_RecordingHandler,),
            {"received_auth": [], "redirect_to": redirect_to},
        )
        self.handler = handler
        self.server = http.server.HTTPServer(("127.0.0.1", 0), handler)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()

    @property
    def port(self):
        return self.server.server_address[1]

    def url(self, path):
        return f"http://127.0.0.1:{self.port}{path}"

    def close(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(timeout=5)


class RedirectCredentialTest(unittest.TestCase):
    def test_cross_origin_redirect_strips_authorization(self):
        target = _TestServer()
        source = _TestServer(redirect_to=target.url("/target"))
        try:
            opener = urllib.request.build_opener(
                updater.SafeRedirectHandler(), urllib.request.ProxyHandler({})
            )
            request = urllib.request.Request(
                source.url("/redirect"), headers={"Authorization": "Bearer secret"}
            )
            with opener.open(request, timeout=5) as response:
                self.assertEqual(b"ok", response.read())
            self.assertEqual(["Bearer secret"], source.handler.received_auth)
            self.assertEqual([None], target.handler.received_auth)
        finally:
            source.close()
            target.close()

    def test_same_origin_redirect_keeps_authorization(self):
        server = _TestServer(redirect_to="/target")
        try:
            opener = urllib.request.build_opener(
                updater.SafeRedirectHandler(), urllib.request.ProxyHandler({})
            )
            request = urllib.request.Request(
                server.url("/redirect"), headers={"Authorization": "Bearer secret"}
            )
            with opener.open(request, timeout=5) as response:
                self.assertEqual(b"ok", response.read())
            self.assertEqual(["Bearer secret", "Bearer secret"], server.handler.received_auth)
        finally:
            server.close()


if __name__ == "__main__":
    unittest.main()
