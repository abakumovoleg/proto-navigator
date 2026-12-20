#!/usr/bin/env python3
"""Build a local plugin ZIP against an installed JetBrains Rider."""
import argparse
import json
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
from xml.etree import ElementTree
from zipfile import ZIP_DEFLATED, ZipFile

root = Path(__file__).resolve().parent
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--rider", type=Path, default=Path("/Applications/Rider.app/Contents"))
args = parser.parse_args()
sdk = args.rider.resolve()
product = json.loads((sdk / "Resources/product-info.json").read_text())
descriptor = ElementTree.parse(root / "src/resources/META-INF/plugin.xml")
version = descriptor.findtext("version")
if not product["buildNumber"].startswith("263."):
    parser.error("Build against Rider 2026.3 (263.*).")

output = root / "build"
output.mkdir(exist_ok=True)
archive = output / f"proto-navigator-{version}.zip"
def run(arguments):
    if subprocess.run(arguments).returncode:
        raise SystemExit("Compilation failed.")


with TemporaryDirectory(prefix="proto-navigator-", dir=output) as temporary:
    staging = Path(temporary)
    classes = staging / "classes"
    jars = [*(sdk / "lib").rglob("*.jar"), *(sdk / "plugins/protoeditor/lib").rglob("*.jar")]
    run([
        str(sdk / "jbr/Contents/Home/bin/javac"), "--release", "21", "-encoding", "UTF-8",
        "-cp", os.pathsep.join(map(str, jars)), "-d", str(classes),
        *map(str, sorted((root / "src/frontend").rglob("*.java"))),
    ])
    backend = staging / "backend"
    run([
        "dotnet", "build", str(root / "src/backend"), "-c", "Release", "-o", str(backend),
        f"-p:RiderBackendDir={sdk / 'lib/ReSharperHost'}", f"-p:PathMap={root}=/_/", "-v:q",
    ])
    frontend = staging / "proto-navigator.jar"
    with ZipFile(frontend, "w", ZIP_DEFLATED) as jar:
        for directory in (classes, root / "src/resources"):
            for source in sorted(directory.rglob("*")):
                if source.is_file():
                    jar.write(source, source.relative_to(directory).as_posix())
    result = staging / archive.name
    with ZipFile(result, "w", ZIP_DEFLATED) as plugin:
        plugin.write(frontend, "proto-navigator/lib/proto-navigator.jar")
        plugin.write(backend / "ProtoImplementation.Backend.dll",
                     "proto-navigator/dotnet/ProtoImplementation.Backend.dll")
    result.replace(archive)
print(f"Built {archive} against Rider {product['version']}")
