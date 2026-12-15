"""Rebuild or verify the Windows x64 instance bootstrap using Go 1.24.6."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
RESOURCE = ROOT / "HMCL/src/main/resources/assets/instance-bootstrap.exe"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--go", default="go", help="path to the Go compiler")
    parser.add_argument("--check", action="store_true", help="verify the tracked executable")
    args = parser.parse_args()
    env = dict(os.environ, GOOS="windows", GOARCH="amd64", GOAMD64="v1",
               CGO_ENABLED="0", GOFLAGS="", GOEXPERIMENT="", GOTOOLCHAIN="local",
               GOWORK="off", GOENV="off")
    version = subprocess.check_output([args.go, "env", "GOVERSION"], env=env, text=True).strip()
    if version != "go1.24.6":
        parser.error(f"expected go1.24.6, found {version}")
    with tempfile.TemporaryDirectory(dir=RESOURCE.parent) as directory:
        output = Path(directory) / RESOURCE.name
        subprocess.run([args.go, "build", "-trimpath", "-buildvcs=false", "-ldflags=-s -w",
                        "-o", str(output), "config/instance/main.go"], cwd=ROOT, env=env, check=True)
        data = output.read_bytes()
        if args.check:
            if data != RESOURCE.read_bytes():
                raise SystemExit("bootstrap differs from the tracked resource")
        else:
            output.replace(RESOURCE)
        print(hashlib.sha256(data).hexdigest(), RESOURCE.name)


if __name__ == "__main__":
    main()
