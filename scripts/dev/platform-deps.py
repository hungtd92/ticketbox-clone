"""Populate the offline D3 lint cache (task deps only)."""
import hashlib
import json
import platform
import re
import subprocess
from pathlib import Path

cache = Path(".cache/platform")
cache.mkdir(parents=True, exist_ok=True)


def fetch(url, *args):
    result = subprocess.run(["curl", "-fsSL", "--retry", "3", *args, url], stdout=subprocess.PIPE)
    if result.returncode:
        raise RuntimeError(url)
    return result.stdout


def metadata(url):
    return json.loads(fetch(url))


system = platform.system().lower()
arch = "arm64" if platform.machine() in ("arm64", "aarch64") else "amd64"
for name, repo, version, asset in [
    ("shellcheck", "koalaman/shellcheck", "v0.11.0",
     f"shellcheck-v0.11.0.{system}.{'aarch64' if arch == 'arm64' else 'x86_64'}.tar.xz"),
    ("kubeconform", "yannh/kubeconform", "v0.7.0",
     f"kubeconform-{system}-{arch}.tar.gz"),
]:
    base = f"https://github.com/{repo}/releases/download/{version}/"
    archive = fetch(base + asset)
    release = metadata(f"https://api.github.com/repos/{repo}/releases/tags/{version}")
    digest = next(a["digest"] for a in release["assets"] if a["name"] == asset)
    if digest:
        expected = digest.split("sha256:")[1]
    else:
        sums = fetch(base + "CHECKSUMS").decode()
        expected = next(line.split()[0] for line in sums.splitlines() if line.endswith(asset))
    if hashlib.sha256(archive).hexdigest() != expected:
        raise ValueError(asset)
    member = f"shellcheck-{version}/shellcheck" if name == "shellcheck" else name
    binary = subprocess.check_output(["tar", "-xOf", "-", member], input=archive)
    (cache / name).write_bytes(binary)
    (cache / name).chmod(0o755)

repo = "yannh/kubernetes-json-schema"
directory = "v1.37.0-standalone-strict"


# Pin CRD snapshots as well as the Kubernetes minor release.
checksums = {
    "apiextensions": "41d85b9f6f2757d35b6645086d5bcadf4904a8f0133b00d77e2576b3feb47d56",
    "certificate": "aef729184b3ea75a74293509db5bec64a0568e61032c8c9a840a7818b5f045b9",
    "clusterissuer": "aaf42075335898ef5889e0370bec84325113e388635be1b8f720d11691cdfcba",
    "clusterrole": "8099112591f433d8dba01b674647cf755ed936ba0c0f189451d50d864f4d0637",
    "clusterrolebinding": "655f817c4b023ec3f82494683ac0e400620511de76e303c718e0b8027e90bd9b",
    "configmap": "df4809ebe3af48b1d0e5d91faddf4c3e32344047ec1f0b03db1db9fd6ff44e8b",
    "cronjob": "664916f8a7969218530ce959aa4123a12977f3f200fd9c1ab209088f1966e5e5",
    "deployment": "f577366ae53ecb46f40948a8ff44750163df5c921009379e3a904fac011e2333",
    "helmchartconfig": "4aad4a0fdf2e7e705fbce2a634fd7ad462c2c5d776cca5ed2b3df3e9b416ef7c",
    "job": "fc8361dcd60fed0e6f5d289271068714a7a2d4de16c27beb63c73eaf4e547a72",
    "limitrange": "68f18a72fdc45183d6c9cde1cee16e7925f0f4d9b30db5adb214303a362f683a",
    "middleware": "a46741b2ac3c42318a5a9eed4db4021a372236d4e0b648a0c5bac82ff6271b74",
    "mutatingwebhookconfiguration": "1ba2e70597ad0d467250beb82ef8075a6a60f67c79f9960e80909672ac399028",
    "networkpolicy": "ad5b450751102335d51cbaca737a46d75396666ba59b5139f3420e56550251fb",
    "role": "7abf295658a5401871cda312e97684ac57cf5c77600d5f11e6f63162eec5285f",
    "rolebinding": "b9e0c94f8910107065d297ffd34cacccfe186007ebfd9ff258e6c97dcd181133",
    "secret": "65f5a6945bbe766eef8292e5aa45c7b62d98c275af45a51652d26b0426cc3c55",
    "service": "67995b5af5be6b179c6ce8833864282e901f1ba0f604d97a67e57f1d93db2deb",
    "serviceaccount": "dd71e8bcb8514b858b41757f8c52389440d40ffe5631880cc7f3dce6afab64b5",
    "statefulset": "46daa14ba368cd7c12f08d31f47912dd68382ff141403b71075e93551caa62b2",
    "validatingwebhookconfiguration": "d4e6e151843df3fb5e9ea7f10d31b6eb67496ab9789571f91b3e59dec8ad51f0",
}


def verified(url, digest):
    data = fetch(url)
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(url)
    return data


def schema(source, path, target):
    output = cache / (target + ".json")
    expected = checksums[target]
    if output.exists() and hashlib.sha256(output.read_bytes()).hexdigest() == expected:
        return
    item = metadata(f"https://api.github.com/repos/{source}/contents/{path}")
    output.write_bytes(verified(item["download_url"], expected))


for kind in (
    "cronjob", "role", "rolebinding", "serviceaccount", "limitrange",
    "clusterrole", "clusterrolebinding", "configmap",
    "deployment", "job", "mutatingwebhookconfiguration", "networkpolicy",
    "secret", "service", "statefulset", "validatingwebhookconfiguration",
):
    schema(repo, f"{directory}/{kind}.json", kind)

# Upstream standalone schemas omit the CRD resource itself.
schema("kubernetes/kubernetes",
       "api/openapi-spec/v3/apis__apiextensions.k8s.io__v1_openapi.json?ref=v1.37.4",
       "apiextensions")
spec = json.loads((cache / "apiextensions.json").read_bytes())
root = {"components": spec["components"],
        "$ref": "#/components/schemas/io.k8s.apiextensions-apiserver.pkg.apis.apiextensions.v1.CustomResourceDefinition"}
(cache / "customresourcedefinition.json").write_text(json.dumps(root))

for group, kind, version in [
    ("cert-manager.io", "certificate", "v1"),
    ("cert-manager.io", "clusterissuer", "v1"),
    ("traefik.io", "middleware", "v1alpha1"),
    ("helm.cattle.io", "helmchartconfig", "v1"),
]:
    schema("datreeio/CRDs-catalog", f"{group}/{kind}_{version}.json", kind)


helm = f"https://get.helm.sh/helm-v4.3.3-{system}-{arch}.tar.gz"
archive = verified(helm, fetch(helm + ".sha256sum").decode().split()[0])
(cache / "helm").write_bytes(subprocess.check_output(
    ["tar", "-xOf", "-", f"{system}-{arch}/helm"], input=archive))
(cache / "helm").chmod(0o755)
for name, version, base in [
    ("cert-manager", "v1.22.0", "https://charts.jetstack.io"),
    ("argo-cd", "10.20.12", "https://argoproj.github.io/argo-helm"),
]:
    # Helm repository index digests are SHA-256 over the compressed chart.
    index = fetch(base + "/index.yaml").decode()
    entries = re.split(r"^  - ", index, flags=re.M)
    asset = f"{name}-{version}.tgz"
    entry = next(e for e in entries if "/" + asset in e)
    url = next(line.strip()[2:] for line in entry.splitlines() if line.endswith("/" + asset))
    if not url.startswith("https://"):
        url = base + "/" + url.lstrip("/")
    checksum = re.search(r"digest: ([0-9a-f]{64})", entry)[1]
    (cache / asset).write_bytes(verified(url, checksum))
