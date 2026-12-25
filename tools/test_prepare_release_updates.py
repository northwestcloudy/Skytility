"""Offline fixtures only. No built artifacts or network are required."""
from hashlib import sha256
import json
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

from prepare_release_updates import prepare


class ReleaseUpdatesTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.output = self.root / "release"
        self.output.mkdir()
        self.properties = self.root / "gradle.properties"
        self.properties.write_text("release_channel=Release\nmod_version=0.3.14\nrelease_baseline_sequence=4\n")

    def fixture(self, mc, baseline=4):
        path = self.output / f"Skytility-0.3.14+{mc}-Release.jar"
        with ZipFile(path, "w") as archive:
            archive.writestr("fabric.mod.json", json.dumps(dict(
                name="Skytility", id="qcloudy_addition", version="0.3.14+" + mc, depends=dict(minecraft=mc))))
            archive.writestr("qcloudy_addition.release.properties",
                             f"channel=Release\nversion=0.3.14\nminecraft={mc}\nreleaseBaselineSequence={baseline}\n")
            archive.writestr("cloudy/autume/addition/QCloudyAdditionClient.class", b"fixture")

    def test_one_identical_legacy_alias_per_target_and_original_urls(self):
        for mc in ("26.2", "26.3"):
            self.fixture(mc)
        path = prepare(self.root)
        data = json.loads(path.read_text())
        self.assertEqual(4, data["releaseSequence"])
        self.assertEqual("v0.3.14", data["tag"])
        self.assertEqual(4, len(data["assets"]))
        for mc in ("26.2", "26.3"):
            current, legacy = [item for item in data["assets"] if item["minecraft"] == mc]
            jar = (self.output / current["name"]).read_bytes()
            self.assertEqual(jar, (path.parent / legacy["name"]).read_bytes())
            for entry, repo, prefix in ((current, "Skytility", "Skytility"),
                                        (legacy, "QCloudy-Addition", "QCloudy_Addition")):
                self.assertEqual("sha256:" + sha256(jar).hexdigest(), entry["digest"])
                self.assertEqual(f"https://github.com/northwestcloudy/{repo}/releases/download/"
                                 f"v0.3.14/{prefix}-0.3.14%2B{mc}-Release.jar", entry["url"])
        self.assertFalse((self.root / "website").exists())

    def test_partial_or_mismatched_build_does_not_stage_files(self):
        self.fixture("26.2")
        with self.assertRaises(FileNotFoundError):
            prepare(self.root)
        self.fixture("26.3", baseline=3)
        with self.assertRaises(ValueError):
            prepare(self.root)
        self.assertFalse((self.output / "update-compat").exists())

    def test_no_alpha_or_beta_manifests(self):
        for channel in ("Alpha", "Beta"):
            self.properties.write_text(f"release_channel={channel}\nmod_version=0.3.14\nrelease_baseline_sequence=3\n")
            with self.assertRaises(ValueError):
                prepare(self.root)
        self.assertFalse((self.output / "update-compat").exists())


if __name__ == "__main__":
    unittest.main()
