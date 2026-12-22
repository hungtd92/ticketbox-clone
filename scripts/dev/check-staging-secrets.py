"""Check the SOPS YAML envelope offline. Never display secret values."""
import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
for path in root.rglob("*.enc.yaml"):
    if path.is_symlink() or not path.is_file():
        sys.exit(f"Invalid encrypted file: {path}")
    text = path.read_text()
    body, separator, metadata = text.partition("\nsops:\n")
    if (not separator or not re.search(r"^ +mac: ENC\[AES256_GCM,", metadata, re.M)
            or not re.search(r"^ +age:", metadata, re.M)
            or "-----BEGIN AGE ENCRYPTED FILE-----" not in metadata
            or re.search(r"^---", text, re.M)):
        sys.exit(f"Missing SOPS encryption: {path}")
    # Only single-document, flat Kubernetes Secret data produced by stg:secrets:init.
    fields = re.findall(r"^(?:data|stringData):\n((?: +[^\n]+\n?)+)", body, re.M)
    if len(fields) != 1 or not all(
        re.fullmatch(r" +[\w.-]+: ENC\[AES256_GCM,.+\]", line)
        for line in fields[0].splitlines()
    ):
        sys.exit(f"Expected encrypted Secret data: {path}")
