"""Install verified deploy:lint dependencies from the checked-in manifest."""
import hashlib
import json
import platform
import subprocess
import sys
import tarfile
import tempfile
from pathlib import Path

CACHE = Path(".cache/platform")
MANIFEST = Path(__file__).with_suffix(".json")


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def verified(asset, target):
    expected = asset["sha256"]
    if target.is_file() and sha256(target) == expected:
        return target

    url = asset["url"]
    with tempfile.TemporaryDirectory(dir=CACHE) as directory:
        tmp = Path(directory) / "download"
        result = subprocess.run([
            "curl", "--fail", "--silent", "--show-error", "--location",
            "--proto", "=https", "--connect-timeout", "10", "--max-time", "120",
            "--retry", "3", "--retry-connrefused", "--retry-max-time", "45",
            "--write-out", "%{http_code}", "--output", str(tmp), url,
        ], stdout=subprocess.PIPE, text=True)
        if result.returncode:
            sys.exit(f"HTTP {result.stdout or '000'}: {url} (curl {result.returncode})")
        if sha256(tmp) != expected:
            sys.exit(f"HTTP {result.stdout}: SHA-256 mismatch: {url}")
        tmp.replace(target)
    return target


def install(name, asset):
    # Verify the archive on cache hits too. Never execute a restored binary blindly.
    archive = verified(asset, CACHE / asset["url"].rsplit("/", 1)[1])
    target = CACHE / name
    with tarfile.open(archive) as bundle:
        member = bundle.getmember(asset["member"])
        if not member.isfile():
            sys.exit(f"Invalid archive member: {member.name}")
        with bundle.extractfile(member) as source:
            binary = source.read()
    if not target.is_file() or sha256(target) != hashlib.sha256(binary).hexdigest():
        with tempfile.TemporaryDirectory(dir=CACHE) as directory:
            tmp = Path(directory) / name
            tmp.write_bytes(binary)
            tmp.chmod(0o755)
            tmp.replace(target)
    else:
        target.chmod(0o755)


def main():
    manifest = json.loads(MANIFEST.read_text())
    machine = platform.machine().lower()
    arch = {"aarch64": "arm64", "x86_64": "amd64"}.get(machine, machine)
    key = f"{platform.system().lower()}-{arch}"
    if key not in manifest["platforms"]:
        sys.exit(f"Unsupported platform: {key}")
    CACHE.mkdir(parents=True, exist_ok=True)
    assets = manifest["platforms"][key]
    if sys.argv[1:] == ["--actionlint"]:
        for name in ("actionlint", "shellcheck"):
            install(name, assets[name])
        return
    for name, asset in assets.items():
        if name != "actionlint":
            install(name, asset)
    for name, asset in manifest["common"].items():
        verified(asset, CACHE / name)

    # The standalone schema collection omits the CRD resource itself.
    spec = json.loads((CACHE / "apiextensions.json").read_bytes())
    root = {"components": spec["components"],
            "$ref": "#/components/schemas/io.k8s.apiextensions-apiserver.pkg.apis.apiextensions.v1.CustomResourceDefinition"}
    (CACHE / "customresourcedefinition.json").write_text(json.dumps(root))


if __name__ == "__main__":
    main()
