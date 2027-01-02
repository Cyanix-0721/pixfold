# /// script
# requires-python = ">=3.10"
# dependencies = []
# ///
"""Parse a SemVer Git release tag into Android versionName/versionCode metadata."""

from __future__ import annotations

from dataclasses import dataclass
import re
import sys

_TAG_RE = re.compile(
    r"\Av"
    r"(?P<major>0|[1-9][0-9]*)\."
    r"(?P<minor>0|[1-9][0-9]*)\."
    r"(?P<patch>0|[1-9][0-9]*)"
    r"(?:-(?P<stage>alpha|beta|rc)\.(?P<num>[1-9][0-9]*))?"
    r"\Z",
)

_MAX_MAJOR = 209
_MAX_MINOR = 99
_MAX_PATCH = 99
_STAGE_SPEC: dict[str, tuple[int, int]] = {
    "alpha": (100, 199),
    "beta": (300, 199),
    "rc": (500, 498),
}
_STABLE_STAGE = 999


@dataclass(frozen=True)
class ReleaseVersion:
    """Resolved release metadata for Gradle and GitHub Release."""

    version_name: str
    version_code: int
    is_prerelease: bool


def parse_release_tag(tag: str) -> ReleaseVersion:
    """Parse ``vX.Y.Z`` or ``vX.Y.Z-(alpha|beta|rc).N`` into deterministic Android version info."""
    if not isinstance(tag, str) or not tag:
        raise ValueError("Release tag must be a non-empty string")
    match = _TAG_RE.fullmatch(tag)
    if match is None:
        raise ValueError(
            f"Invalid release tag {tag!r}: expected vX.Y.Z or vX.Y.Z-(alpha|beta|rc).N "
            "without leading zeros or surrounding whitespace",
        )

    major = int(match.group("major"))
    minor = int(match.group("minor"))
    patch = int(match.group("patch"))
    if major > _MAX_MAJOR:
        raise ValueError(f"MAJOR must be in 0..{_MAX_MAJOR}, got {major}")
    if minor > _MAX_MINOR:
        raise ValueError(f"MINOR must be in 0..{_MAX_MINOR}, got {minor}")
    if patch > _MAX_PATCH:
        raise ValueError(f"PATCH must be in 0..{_MAX_PATCH}, got {patch}")

    stage_name = match.group("stage")
    if stage_name is None:
        stage_code = _STABLE_STAGE
        is_prerelease = False
    else:
        offset, max_num = _STAGE_SPEC[stage_name]
        num = int(match.group("num"))
        if num > max_num:
            raise ValueError(f"{stage_name} number must be in 1..{max_num}, got {num}")
        stage_code = offset + num
        is_prerelease = True

    # 上述边界严格保证 version_code ∈ [101, 2_099_999_999]（低于 Android Int 上限 2_100_000_000）。
    version_code = major * 10_000_000 + minor * 100_000 + patch * 1_000 + stage_code

    return ReleaseVersion(
        version_name=tag[1:],
        version_code=version_code,
        is_prerelease=is_prerelease,
    )


def main(argv: list[str] | None = None) -> int:
    args = sys.argv[1:] if argv is None else argv
    if len(args) != 1:
        print("Usage: parse_release_tag.py <vX.Y.Z[-alpha.N|-beta.N|-rc.N]>", file=sys.stderr)
        return 2
    try:
        info = parse_release_tag(args[0])
    except ValueError as exc:
        print(f"Error: {exc}", file=sys.stderr)
        return 1
    print(f"version_name={info.version_name}")
    print(f"version_code={info.version_code}")
    print(f"is_prerelease={'true' if info.is_prerelease else 'false'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
