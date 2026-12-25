import hashlib, json, tempfile, unittest
from pathlib import Path

import publish_pack


class PublishPackTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        root = Path(self.dir.name)
        self.art, self.data = root / "art", root / "data"
        self.data.mkdir()
        self.picture("character/Bennett", b"one")
        self.pack = {"schema": 1, "version": "a", "built": 100, "characters": {"Bennett": {}}}

    def picture(self, name, content):
        file = self.art / f"{name}.webp"
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(content)

    def publish(self, app=None, **changes):
        return publish_pack.publish({**self.pack, **changes}, self.art, self.data, app, allow_removals=True)

    def latest(self):
        return json.loads((self.data / "latest.json").read_text())

    def test_first_publish(self):
        self.assertTrue(self.publish())
        latest = self.latest()
        for name in ("pack", "art"):
            self.assertEqual(latest[f"{name}Sha256"], hashlib.sha256((self.data / f"{name}.json").read_bytes()).hexdigest())
        self.assertEqual((latest["schema"], latest["built"], latest["app"]), (1, 100, None))
        self.assertEqual(json.loads((self.data / "art.json").read_text()), {"character/Bennett": hashlib.sha256(b"one").hexdigest()[:16]})
        self.assertEqual((self.data / "art/character/Bennett.webp").read_bytes(), b"one")

    def test_a_new_date_alone_is_not_a_change(self):
        self.publish()
        before = (self.data / "latest.json").read_bytes()
        self.assertFalse(self.publish(built=200, version="b"))
        self.assertEqual((self.data / "latest.json").read_bytes(), before)

    def test_new_content_is_published(self):
        self.publish()
        self.assertTrue(self.publish(built=200, characters={"Bennett": {}, "Danica": {}}))
        self.assertEqual(self.latest()["built"], 200)

    def test_new_pictures_are_published_and_old_ones_removed(self):
        self.publish()
        self.picture("item/Sword", b"two")
        (self.art / "character/Bennett.webp").unlink()
        self.assertTrue(self.publish(built=200))
        self.assertEqual(self.latest()["built"], 200)
        self.assertEqual(json.loads((self.data / "pack.json").read_text())["built"], 200)
        self.assertEqual([p.name for p in (self.data / "art").rglob("*.webp")], ["Sword.webp"])

    def test_lost_pictures_are_refused(self):
        self.publish()
        (self.art / "character/Bennett.webp").unlink()
        self.picture("item/Sword", b"two")
        before = (self.data / "latest.json").read_bytes()
        with self.assertRaises(SystemExit):
            publish_pack.publish({**self.pack, "built": 200}, self.art, self.data, None)
        self.assertEqual((self.data / "latest.json").read_bytes(), before)

    def test_a_new_app_version_keeps_the_data(self):
        self.publish()
        self.assertTrue(self.publish(app="0.3.0", built=200))
        self.assertEqual((self.latest()["app"], self.latest()["built"]), ("0.3.0", 100))


if __name__ == "__main__":
    unittest.main()
