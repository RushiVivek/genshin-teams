import json, tempfile, unittest
from pathlib import Path

import build_pack

LOCALE = "libs/gi/dm-localization/assets/locales/en"


def write(path, content):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content if isinstance(content, str) else json.dumps(content), encoding="utf-8")


class BuildPackTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        root = Path(self.dir.name)
        self.go, self.rater, self.knowledge = root / "go", root / "rater", root / "knowledge"
        char = {"ele": "pyro", "weaponType": "sword", "rarity": 4}
        write(self.go / "libs/gi/stats/src/allStat_gen.json", {
            "char": {"data": {"Bennett": char, "Novice": char, "Traveler": {"weaponType": "sword", "rarity": 5}}},
            "weapon": {
                "expCurve": {"C": [-1] + [i / 10 for i in range(1, 101)]},
                "data": {
                    "ChainBreaker": {"weaponType": "sword", "rarity": 4, "lvlCurves": [
                        {"key": "atk", "base": 40, "curve": "C"}, {"key": "enerRech_", "base": 0.05, "curve": "C"}]},
                    "DullBlade": {"weaponType": "sword", "rarity": 1, "lvlCurves": [{"key": "atk", "base": 23, "curve": "C"}]},
                }},
            "art": {"data": {"NoblesseOblige": {"slots": ["flower", "plume"]}, "Instructor": {"slots": ["flower"]}}},
        })
        write(self.go / LOCALE / "charNames_gen.json", {"Bennett": "Bennett", "Novice": "Novice", "TravelerPyroF": "Lumine (Pyro)"})
        write(self.go / LOCALE / "weaponNames_gen.json", {"ChainBreaker": "Chain Breaker", "DullBlade": "Dull Blade"})
        write(self.go / LOCALE / "artifactNames_gen.json", {"NoblesseOblige": "Noblesse Oblige", "Instructor": "Instructor"})
        for key in ("Bennett", "Novice", "TravelerPyroF"):
            write(self.go / LOCALE / f"char_{key}_gen.json", {f"constellation{i}": {"name": f"{key} {i}"} for i in range(1, 7)})
        info = {"element": "Pyro", "survivalScore": 9, "locations": ["Off-Field"], "roles": ["Support"], "teamAttr": {"Hexerei": True},
                "description": "Healer", "ascensionStat": {"key": "enerRech_", "value": 26.8}}
        write(self.rater / "internal/data/characters.json", {"Bennett": info, "TravelerPyro": info, "Leaked": info})
        write(self.rater / "internal/data/artifacts.json", {"NoblesseOblige": {"setEff": "burst"}, "Instructor": {"setEff": "eleMas"}})
        write(self.rater / "internal/data/compatibility.csv", ",Bennett,Leaked,TravelerPyro\nBennett,0,,\nLeaked,9,0,\nTravelerPyro,8,7,0\n")
        self.build = {
            "buildHelp": "(R) Healer", "allowedSubs": ["enerRech_", "hp_"], "allowedSets": ["NoblesseOblige", "2pcCombo"], "altSets": ["Ghost"],
            "allowedEffects": ["heal_"], "allowedMainstats": {"sands": ["hp_"], "goblet": ["hp_"], "circlet": ["heal_"]},
            "recommendedWeapons": ["Chainbreaker", "NotReal"], "recommendedConstellation": 1, "recommendedER": 200}
        self.config()
        write(self.knowledge / "aliases.json", {"Chainbreaker": "ChainBreaker"})
        write(self.knowledge / "team_rules.json", [])
        write(self.knowledge / "constellations.json", {"Bennett": [{"min": 1, "change": 9, "reason": "x"}]})

    def config(self, **changes):
        build = {**self.build, **changes}
        write(self.rater / "config.json", {"version": "x", "characters": {k: {"default": build} for k in ("Bennett", "TravelerPyro", "Leaked")}})

    def pack(self):
        return build_pack.build(self.go, self.rater, self.knowledge, "v", 100)

    def test_shape(self):
        pack, _ = self.pack()
        self.assertEqual((pack["schema"], pack["version"], pack["built"]), (1, "v", 100))
        bennett = pack["characters"]["Bennett"]
        self.assertEqual(bennett["element"], "pyro")
        self.assertEqual(bennett["constellations"][0], "Bennett 1")
        self.assertEqual(bennett["ascensionStat"], {"key": "enerRech_", "value": 26.8})
        self.assertEqual(bennett["team"], {"survival": 9, "onField": False, "offField": True, "roles": ["Support"], "tags": ["Hexerei"], "summary": "Healer"})
        self.assertEqual(pack["sets"]["NoblesseOblige"], {"name": "Noblesse Oblige", "slots": ["flower", "plume"], "twoPiece": "burst"})
        self.assertEqual(pack["pairScores"]["TravelerPyro"], {"Bennett": 8})

    def test_guide_teams(self):
        guide = {"teamsDisplayed": [[["Bennett", ""], ["TravelerPyro", "NoblesseOblige"], ["Novice", ""], ["Leaked", ""]], [["Bennett", ""], ["TravelerPyro", ""], ["Novice", ""], ["Bennett", ""]]]}
        write(self.rater / "templates/guides/Bennett.md", json.dumps(guide) + "\n### BEGIN GUIDE ###\n## Text {")
        write(self.rater / "templates/guides/README.md", "no teams here")
        pack, report = self.pack()
        self.assertEqual(pack["guideTeams"], [])
        self.assertTrue(any("Leaked" in line for line in report))
        guide["teamsDisplayed"][0][3][0] = "TravelerPyro"
        write(self.rater / "templates/guides/Bennett.md", json.dumps(guide))
        self.assertEqual(self.pack()[0]["guideTeams"], [])

    def test_weapon_stat_at_level_90_is_a_percentage(self):
        pack, _ = self.pack()
        self.assertEqual(pack["weapons"]["ChainBreaker"]["secondary"], {"key": "enerRech_", "value": 45.0})
        self.assertIsNone(pack["weapons"]["DullBlade"]["secondary"])

    def test_build(self):
        pack, _ = self.pack()
        [build] = pack["builds"]["Bennett"]
        self.assertEqual(build["weapons"], ["ChainBreaker"])
        self.assertEqual((build["sets"], build["altSets"]), (["NoblesseOblige"], []))
        self.assertEqual(build["substats"], {"enerRech_": 0.5, "hp_": 1, "hp": 0.25})
        self.assertEqual(build["energyTarget"], 200)

    def test_crit_lowers_other_weights(self):
        self.config(allowedSubs=["critRate_", "atk_"])
        self.assertEqual(self.pack()[0]["builds"]["Bennett"][0]["substats"], {"critRate_": 1, "atk_": 0.75, "atk": 0.25})

    def test_unknown_weapon_and_set_are_dropped_and_reported(self):
        _, report = self.pack()
        self.assertTrue(any("NotReal" in line for line in report))
        self.assertTrue(any("Ghost" in line for line in report))
        self.assertFalse(any("2pcCombo" in line for line in report))

    def test_traveler_is_listed_per_element(self):
        pack, _ = self.pack()
        self.assertEqual(pack["characters"]["TravelerPyro"]["name"], "Traveler (Pyro)")
        self.assertNotIn("Traveler", pack["characters"])

    def test_character_without_ratings_has_no_team_data(self):
        pack, report = self.pack()
        self.assertIsNone(pack["characters"]["Novice"]["team"])
        self.assertTrue(any("Novice" in line for line in report))

    def test_unreleased_characters_are_left_out(self):
        pack, _ = self.pack()
        self.assertNotIn("Leaked", pack["characters"])
        self.assertNotIn("Leaked", json.dumps(pack["pairScores"]))

    def test_character_without_game_text_is_left_out(self):
        (self.go / LOCALE / "char_Novice_gen.json").unlink()
        pack, report = self.pack()
        self.assertNotIn("Novice", pack["characters"])
        self.assertTrue(any("Novice" in line for line in report))

    def test_missing_name_fails_with_the_key(self):
        write(self.go / LOCALE / "weaponNames_gen.json", {"DullBlade": "Dull Blade"})
        with self.assertRaisesRegex(SystemExit, "ChainBreaker"):
            self.pack()

    def test_knowledge_about_an_unknown_character_fails(self):
        write(self.knowledge / "constellations.json", {"Benet": [{"min": 1, "change": 9, "reason": "x"}]})
        with self.assertRaisesRegex(SystemExit, "Benet"):
            self.pack()

    def test_unknown_names_in_the_pair_table_are_reported(self):
        write(self.rater / "internal/data/compatibility.csv", ",Bennett,Benny\nBennett,0,\nBenny,9,0\n")
        _, report = self.pack()
        self.assertIn("Pair scores: unknown Benny", report)


if __name__ == "__main__":
    unittest.main()
