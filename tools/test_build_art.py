import json, tempfile, unittest
from pathlib import Path

from PIL import Image

import build_art


class BuildArtTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.root = Path(self.dir.name)
        self.gen = self.root / "go/libs/gi/assets/src/gen"
        self.folder("chars/Bennett", icon=(256, 256), banner=(840, 400), iconSide=(128, 128))
        self.folder("chars/TravelerF", icon=(256, 256))
        self.folder("chars/TravelerPyro", burst=(10, 10))
        self.folder("weapons/TheCatch", icon=(256, 256), awakenIcon=(256, 256))
        self.folder("artifacts/NoblesseOblige", flower=(256, 256), sands=(256, 256))
        self.pack = {"characters": {"Bennett": {}, "TravelerPyro": {}, "Unseen": {}}, "weapons": {"TheCatch": {}}, "sets": {"NoblesseOblige": {}}}

    def folder(self, path, **images):
        folder = self.gen / path
        folder.mkdir(parents=True)
        for name, size in images.items():
            Image.new("RGBA", size, "red").save(folder / f"UI_{name}.png")
        (folder / "index.ts").write_text("".join(f"import {n} from './UI_{n}.png'\n" for n in images))

    def test_art(self):
        out = self.root / "art"
        report = build_art.build(self.root / "go", self.pack, out)
        self.assertEqual(sorted(str(p.relative_to(out)) for p in out.rglob("*.webp")), [
            "card/Bennett.webp", "character/Bennett.webp", "character/TravelerPyro.webp",
            "item/NoblesseOblige-flower.webp", "item/NoblesseOblige-sands.webp", "item/TheCatch.webp"])
        self.assertEqual(Image.open(out / "character/Bennett.webp").size, (192, 192))
        self.assertEqual(Image.open(out / "item/TheCatch.webp").size, (96, 96))
        self.assertIn("No portrait: Unseen", report)

    def test_old_art_is_replaced(self):
        out = self.root / "art"
        (out / "character").mkdir(parents=True)
        (out / "character/Gone.webp").write_bytes(b"x")
        build_art.build(self.root / "go", self.pack, out)
        self.assertFalse((out / "character/Gone.webp").exists())


if __name__ == "__main__":
    unittest.main()
