"""Check the MCP resource in signed desktop artifacts without running the installers."""

import subprocess
import sys
import tarfile
from pathlib import Path


RESOURCE = "mcp/papercache-mcp.cjs"
MARKERS = (
    b"PaperCache MCP requires Node.js 22 or newer.",
    b"PAPERCACHE_VAULT",
    b"2026-07-28",
)
MAX_RESOURCE_BYTES = 8 * 1024 * 1024


def verify_resource(archive, expected):
    found = False
    for member in archive:
        if member.name.removeprefix("./") != expected:
            continue
        if found or not member.isfile() or not 0 < member.size <= MAX_RESOURCE_BYTES:
            raise ValueError(f"Duplicate or invalid bundled resource: {expected}")
        with archive.extractfile(member) as resource:
            program = resource.read()
        if not all(marker in program for marker in MARKERS):
            raise ValueError(f"Bundled resource is not the expected MCP program: {expected}")
        found = True
    if not found:
        raise ValueError(f"Missing bundled MCP resource: {expected}")


def verify_macos(package):
    with tarfile.open(package, "r|gz") as archive:
        verify_resource(archive, f"PaperCache.app/Contents/Resources/{RESOURCE}")
    print("Verified the MCP resource in the macOS updater archive.")


def verify_debian(package):
    # Stream only the data archive. This never runs Debian lifecycle scripts.
    with subprocess.Popen(
        ["dpkg-deb", "--fsys-tarfile", str(Path(package).resolve())],
        stdout=subprocess.PIPE,
    ) as package_data:
        with tarfile.open(fileobj=package_data.stdout, mode="r|") as archive:
            verify_resource(archive, f"usr/lib/PaperCache/{RESOURCE}")
        # Read to EOF and check the package reader's status as well as the tar entry.
        while package_data.stdout.read(64 * 1024):
            pass
        if package_data.wait():
            raise ValueError("Could not read the complete Debian data archive.")
    print("Verified the MCP resource in the Debian installer.")


if __name__ == "__main__":
    try:
        if len(sys.argv) != 3:
            raise ValueError("Supply the macOS updater tarball and Debian installer.")
        verify_macos(sys.argv[1])
        verify_debian(sys.argv[2])
    except (OSError, EOFError, tarfile.TarError, ValueError) as error:
        print(f"Packaged MCP check failed: {error}", file=sys.stderr)
        sys.exit(1)
