#!/usr/bin/env python3

import argparse
import json
import os
import re
import shutil
import stat
import sys
import tempfile
import urllib.error
import urllib.request
import zipfile
from datetime import datetime, timezone
from pathlib import Path, PurePosixPath
from urllib.parse import urlsplit

OWNER = "jmltoolkit"
REPOSITORY = "jmltk"

RELEASES_API_URL = f"https://api.github.com/repos/{OWNER}/{REPOSITORY}/releases?per_page=100"

# Change this to True if pre-releases should be included by default.
DEFAULT_INCLUDE_PRERELEASES = True

RELEASE_DATE_FILE_NAME = ".jmltk-release-date"
USER_AGENT = f"{REPOSITORY}-updater/1.0"

_DATE_PATTERN = re.compile(
    r"^(?P<base>\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}:\d{2})"
    r"(?:\.(?P<fraction>\d+))?"
    r"(?P<tz>Z|z|[+-]\d{2}:\d{2})?$"
)


def _origin(url: str) -> tuple[str, str, int | None]:
    parts = urlsplit(url)
    scheme = parts.scheme.lower()
    host = (parts.hostname or "").lower()
    port = parts.port
    if port is None:
        port = 443 if scheme == "https" else 80 if scheme == "http" else None
    return scheme, host, port


class SafeRedirectHandler(urllib.request.HTTPRedirectHandler):
    """Redirect handler that strips credentials when the origin changes."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new_request = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new_request is None:
            return None
        if _origin(req.full_url) != _origin(newurl):
            for key in list(new_request.headers):
                if key.lower() in ("authorization", "proxy-authorization"):
                    del new_request.headers[key]
            for key in list(new_request.unredirected_hdrs):
                if key.lower() in ("authorization", "proxy-authorization"):
                    del new_request.unredirected_hdrs[key]
        return new_request


URL_OPENER = urllib.request.build_opener(SafeRedirectHandler())


def github_request(url: str) -> urllib.request.Request:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": USER_AGENT,
        "X-GitHub-Api-Version": "2022-11-28",
    }

    # Optional. This increases the GitHub API rate limit. SafeRedirectHandler
    # removes the header again if a redirect leaves the original origin.
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        headers["Authorization"] = f"Bearer {token}"

    return urllib.request.Request(url, headers=headers)


def parse_github_date(value: str) -> datetime:
    """
    Convert a GitHub ISO-8601 date, such as:
        2026-08-18T12:34:56Z
    into a UTC-aware datetime. Naive timestamps are interpreted as UTC.
    Fractional seconds with 3-9 digits are accepted (truncated to microseconds).
    """
    match = _DATE_PATTERN.match(value.strip())
    if not match:
        raise ValueError(f"Invalid ISO-8601 date: {value!r}")

    base = match.group("base").replace(" ", "T")
    fraction = match.group("fraction")
    timezone_suffix = match.group("tz")
    if fraction:
        fraction = (fraction + "000000")[:6]
    if timezone_suffix is None or timezone_suffix in ("Z", "z"):
        timezone_suffix = "+00:00"
    normalized = f"{base}.{fraction}{timezone_suffix}" if fraction else f"{base}{timezone_suffix}"
    parsed = datetime.fromisoformat(normalized)
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)


def format_github_date(value: datetime) -> str:
    """Return a normalized UTC ISO-8601 date."""
    return value.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")


def get_latest_release(include_prereleases: bool) -> dict:
    request = github_request(RELEASES_API_URL)

    with URL_OPENER.open(request, timeout=30) as response:
        releases = json.load(response)

    candidates = []

    for release in releases:
        # Draft releases should never be installed.
        if release.get("draft", False):
            continue

        if release.get("prerelease", False) and not include_prereleases:
            continue

        # Ignore releases that have not been published.
        if not release.get("published_at"):
            continue

        candidates.append(release)

    if not candidates:
        if include_prereleases:
            raise RuntimeError("No published releases were found.")
        raise RuntimeError("No published stable releases were found.")

    # Select by release publication date, not version or API ordering.
    return max(
        candidates,
        key=lambda release: parse_github_date(release["published_at"]),
    )


def find_zip_url(release: dict) -> tuple[str, str]:
    """
    Return the URL and filename of a ZIP release asset.

    GitHub's automatically generated source zipball is deliberately not used:
    the updater only installs a distribution archive that contains `bin/jmltk`
    and `lib/`.
    """
    for asset in release.get("assets", []):
        name = asset.get("name", "")
        url = asset.get("browser_download_url")
        if url and name.lower().endswith(".zip"):
            return url, name

    tag = release.get("tag_name") or release.get("name") or "unknown"
    raise RuntimeError(
        f"Release {tag!r} has no ZIP distribution asset "
        "(the source zipball is not installable)."
    )


def read_installed_release_date(date_file: Path) -> datetime | None:
    try:
        value = date_file.read_text(encoding="utf-8").strip()
    except FileNotFoundError:
        return None

    if not value:
        return None

    try:
        return parse_github_date(value)
    except ValueError:
        print(
            f"Warning: invalid release date in {date_file}; "
            "the release will be installed again.",
            file=sys.stderr,
        )
        return None


def download_file(url: str, destination: Path) -> None:
    print(f"Downloading: {url}")

    request = github_request(url)

    with URL_OPENER.open(request, timeout=120) as response:
        total_header = response.headers.get("Content-Length")
        total_bytes = (
            int(total_header)
            if total_header and total_header.isdigit()
            else None
        )
        downloaded = 0

        with destination.open("wb") as output:
            while True:
                chunk = response.read(1024 * 1024)

                if not chunk:
                    break

                output.write(chunk)
                downloaded += len(chunk)

                if total_bytes:
                    percentage = downloaded * 100 / total_bytes
                    print(
                        f"\rDownloaded {downloaded / 1024 / 1024:.1f} MiB "
                        f"({percentage:.1f}%)",
                        end="",
                        flush=True,
                    )

    if total_bytes:
        print()


def safe_extract(zip_path: Path, destination: Path) -> None:
    """
    Extract a ZIP archive while preventing directory traversal and symlink
    escapes. Symlinks are not followed.
    """
    destination = destination.resolve()

    with zipfile.ZipFile(zip_path) as archive:
        for member in archive.infolist():
            member_path = PurePosixPath(member.filename.replace("\\", "/"))

            if member_path.is_absolute() or ".." in member_path.parts:
                raise RuntimeError(
                    f"Unsafe path found in ZIP: {member.filename}"
                )

            output_path = destination.joinpath(*member_path.parts).resolve()

            try:
                output_path.relative_to(destination)
            except ValueError as error:
                raise RuntimeError(
                    f"ZIP entry escapes extraction directory: "
                    f"{member.filename}"
                ) from error

            if member.is_dir():
                output_path.mkdir(parents=True, exist_ok=True)
                continue

            output_path.parent.mkdir(parents=True, exist_ok=True)

            with archive.open(member) as source:
                with output_path.open("wb") as output:
                    shutil.copyfileobj(source, output)

            # Restore Unix permissions when included in the archive.
            permissions = member.external_attr >> 16

            if permissions:
                try:
                    output_path.chmod(stat.S_IMODE(permissions))
                except OSError:
                    pass


def archive_content_root(extraction_directory: Path) -> Path:
    """
    Strip the single top-level directory normally present in GitHub ZIPs.
    """
    entries = list(extraction_directory.iterdir())

    if len(entries) == 1 and entries[0].is_dir() and not entries[0].is_symlink():
        return entries[0]

    return extraction_directory


def validate_distribution(source: Path) -> None:
    """Require a jmltk distribution layout (`bin/jmltk` and `lib/`)."""
    if not (source / "bin" / "jmltk").is_file() or not (source / "lib").is_dir():
        raise RuntimeError(
            "Release archive is not a jmltk distribution "
            "(expected bin/jmltk and lib/)."
        )


def _remove_path(path: Path) -> None:
    """Remove a file, symlink or directory without following symlinks."""
    if not os.path.lexists(path):
        return
    if path.is_symlink() or not path.is_dir():
        path.unlink()
    else:
        shutil.rmtree(path)


def install_files(source: Path, target: Path) -> None:
    """
    Replace the installation content with the release files.

    Every release entry is staged inside a temporary directory under [target]
    first, then swapped in while the previous entries are kept for rollback.
    Replacing whole `bin/` and `lib/` directories removes stale versioned jars;
    existing symlinks are moved aside rather than written through.
    """
    source = Path(source)
    target = Path(target)
    target.mkdir(parents=True, exist_ok=True)

    entries = sorted(source.iterdir(), key=lambda item: item.name)
    staging = Path(tempfile.mkdtemp(prefix=".jmltk-update-", dir=target))
    new_root = staging / "new"
    old_root = staging / "old"
    backups: dict[str, Path] = {}
    installed: list[str] = []
    try:
        new_root.mkdir()
        old_root.mkdir()

        # Stage all release entries before modifying the installation.
        for item in entries:
            if item.name == RELEASE_DATE_FILE_NAME:
                continue
            destination = new_root / item.name
            if item.is_dir() and not item.is_symlink():
                shutil.copytree(
                    item,
                    destination,
                    symlinks=False,
                    copy_function=shutil.copy2,
                )
            else:
                shutil.copy2(item, destination, follow_symlinks=False)

        # Swap staged entries into place, backing up existing entries.
        for staged in sorted(new_root.iterdir(), key=lambda item: item.name):
            name = staged.name
            destination = target / name
            backup = old_root / name
            if os.path.lexists(destination):
                os.replace(destination, backup)
                backups[name] = backup
            os.replace(staged, destination)
            installed.append(name)
    except BaseException:
        for name in reversed(installed):
            destination = target / name
            try:
                _remove_path(destination)
            except OSError:
                pass
            backup = backups.get(name)
            if backup is not None and os.path.lexists(backup):
                try:
                    os.replace(backup, destination)
                except OSError:
                    pass
        for name, backup in backups.items():
            if name not in installed and os.path.lexists(backup):
                try:
                    os.replace(backup, target / name)
                except OSError:
                    pass
        raise
    finally:
        shutil.rmtree(staging, ignore_errors=True)


def write_release_date(date_file: Path, value: datetime) -> None:
    """Write the release date through a temp file, replacing any symlink."""
    date_file.parent.mkdir(parents=True, exist_ok=True)
    temporary_name = None
    try:
        with tempfile.NamedTemporaryFile(
            "w",
            encoding="utf-8",
            dir=date_file.parent,
            prefix=".jmltk-date-",
            delete=False,
        ) as temporary:
            temporary.write(format_github_date(value) + "\n")
            temporary_name = temporary.name
        os.replace(temporary_name, date_file)
    except BaseException:
        if temporary_name is not None:
            try:
                os.unlink(temporary_name)
            except OSError:
                pass
        raise


def update(
    target: Path,
    include_prereleases: bool,
    force: bool = False,
) -> bool:
    target = target.resolve()
    date_file = target / RELEASE_DATE_FILE_NAME

    print(f"Checking {OWNER}/{REPOSITORY} for updates...")
    print(f"Installation directory: {target}")
    print(
        "Pre-releases: "
        + ("enabled" if include_prereleases else "disabled")
    )

    release = get_latest_release(include_prereleases)
    latest_date = parse_github_date(release["published_at"])
    installed_date = read_installed_release_date(date_file)

    release_name = (
        release.get("name")
        or release.get("tag_name")
        or "unnamed release"
    )

    release_type = (
        "pre-release" if release.get("prerelease", False) else "stable"
    )

    print(f"Selected release: {release_name} ({release_type})")
    print(
        "Installed release date: "
        + (
            format_github_date(installed_date)
            if installed_date
            else "unknown"
        )
    )
    print(f"Latest release date:    {format_github_date(latest_date)}")

    # Only install releases newer than the recorded release date.
    if installed_date is not None and latest_date <= installed_date and not force:
        print("No newer release is available.")
        return False

    zip_url, zip_name = find_zip_url(release)

    with tempfile.TemporaryDirectory(
        prefix=f"{REPOSITORY}-update-"
    ) as temporary_name:
        temporary_directory = Path(temporary_name)
        zip_path = temporary_directory / zip_name
        extraction_directory = temporary_directory / "extracted"

        extraction_directory.mkdir()

        download_file(zip_url, zip_path)

        print("Extracting release...")
        safe_extract(zip_path, extraction_directory)

        source_directory = archive_content_root(extraction_directory)
        validate_distribution(source_directory)

        print(f"Installing files into: {target}")
        install_files(source_directory, target)

    # Record the publication date only after installation succeeds.
    write_release_date(date_file, latest_date)

    print(
        f"Successfully installed {release_name}, published "
        f"{format_github_date(latest_date)}."
    )
    return True


def main() -> int:
    script_directory = Path(__file__).resolve().parent

    parser = argparse.ArgumentParser(
        description=(
            f"Update {OWNER}/{REPOSITORY} from GitHub Releases, "
            "using the publication date to detect updates."
        )
    )

    parser.add_argument(
        "--target",
        type=Path,
        default=script_directory.parent,
        help=(
            "Installation directory. The default is the parent directory "
            "of this script."
        ),
    )

    prerelease_group = parser.add_mutually_exclusive_group()

    prerelease_group.add_argument(
        "--pre-releases",
        dest="include_prereleases",
        action="store_true",
        help="Include pre-releases when looking for updates.",
    )

    prerelease_group.add_argument(
        "--no-pre-releases",
        dest="include_prereleases",
        action="store_false",
        help="Only consider stable releases.",
    )

    parser.set_defaults(
        include_prereleases=DEFAULT_INCLUDE_PRERELEASES
    )

    parser.add_argument(
        "--force",
        action="store_true",
        help="Install the selected release regardless of its publication date.",
    )

    args = parser.parse_args()

    try:
        update(
            target=args.target,
            include_prereleases=args.include_prereleases,
            force=args.force,
        )
        return 0
    except urllib.error.HTTPError as error:
        print(
            f"GitHub returned HTTP {error.code}: {error.reason}",
            file=sys.stderr,
        )
    except urllib.error.URLError as error:
        print(f"Network error: {error.reason}", file=sys.stderr)
    except zipfile.BadZipFile:
        print(
            "The downloaded file is not a valid ZIP archive.",
            file=sys.stderr,
        )
    except PermissionError as error:
        print(f"Permission denied: {error}", file=sys.stderr)
    except (OSError, RuntimeError, KeyError, ValueError) as error:
        print(f"Update failed: {error}", file=sys.stderr)

    return 1


if __name__ == "__main__":
    raise SystemExit(main())
