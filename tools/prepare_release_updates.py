"""Stage GitHub compatibility assets and a stable manifest locally. Never publish them."""
from hashlib import sha256
import json
from pathlib import Path
import re
from urllib.parse import quote
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
GITHUB = "https://github.com/northwestcloudy"
TARGETS = ("26.2", "26.3")


def properties(text):
    return dict(line.strip().split("=", 1) for line in text.splitlines()
                if "=" in line and not line.lstrip().startswith("#"))


def prepare(root):
    config = properties((root / "gradle.properties").read_text(encoding="utf-8"))
    version = config["mod_version"]
    sequence = int(config["release_baseline_sequence"])
    if (config["release_channel"].lower() != "release" or sequence < 1
            or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version)):
        raise ValueError("Only a stable Release can prepare update assets")

    tag = "v" + version
    staged = root / "release" / "update-compat" / tag
    manifest = dict(schemaVersion=1, releaseSequence=sequence, channel="Release",
                    version=version, tag=tag, releaseUrl=f"{GITHUB}/Skytility/releases/tag/{tag}", assets=[])
    aliases = {}
    for mc in TARGETS:
        suffix = f"-{version}+{mc}-Release.jar"
        jar = root / "release" / ("Skytility" + suffix)
        with ZipFile(jar) as archive:
            metadata = json.loads(archive.read("fabric.mod.json"))
            build = properties(archive.read("qcloudy_addition.release.properties").decode("utf-8"))
            if (metadata.get("id") != "qcloudy_addition" or metadata.get("name") != "Skytility"
                    or metadata.get("version") != f"{version}+{mc}"
                    or metadata.get("depends", {}).get("minecraft") != mc
                    or build.get("channel") != "Release" or build.get("version") != version
                    or build.get("minecraft") != mc or build.get("releaseBaselineSequence") != str(sequence)
                    or "cloudy/autume/addition/QCloudyAdditionClient.class" not in archive.namelist()
                    or archive.testzip() is not None):
                raise ValueError(f"Unexpected installation JAR or release baseline: {jar.name}")

        data = jar.read_bytes()
        digest = "sha256:" + sha256(data).hexdigest()
        legacy = "QCloudy_Addition" + suffix
        aliases[legacy] = data
        # Old installations validate this exact URL before displaying a notice.
        # Both real assets are hosted in the same renamed GitHub repository.
        for repo, name in (("Skytility", jar.name), ("QCloudy-Addition", legacy)):
            url = f"{GITHUB}/{repo}/releases/download/{tag}/{quote(name)}"
            manifest["assets"].append(dict(minecraft=mc, name=name, size=len(data), digest=digest, url=url))

    # Never touch the live website or the historical release directory's original JARs.
    staged.mkdir(parents=True, exist_ok=True)
    for name, data in aliases.items():
        (staged / name).write_bytes(data)
    path = staged / "release-manifest.json"
    path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    return path


if __name__ == "__main__":
    print("Staged GitHub-only alias JARs and draft update manifest in", prepare(ROOT).parent)
