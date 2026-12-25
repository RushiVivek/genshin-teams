#!/usr/bin/env python3
"""Builds the app's data pack from Genshin Optimizer, Genshin Rater and our own knowledge files.

    python3 tools/build_pack.py --go DIR --rater DIR --knowledge knowledge --out FILE --version TEXT
"""
import argparse
import csv
import json
import time
from pathlib import Path

SCHEMA = 1
LOCALE = "libs/gi/dm-localization/assets/locales/en"
ELEMENTS = ["anemo", "geo", "electro", "dendro", "hydro", "pyro", "cryo"]
COMBO = "2pcCombo"  # Genshin Rater's marker for "any useful pair of 2-piece sets"; comboEffects covers it
FLAT = {"hp_": "hp", "atk_": "atk", "def_": "def"}


def load(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def look_up(table, key, what):
    if key not in table:
        raise SystemExit(f"{what} is missing for {key}")
    return table[key]


def substat_weights(wanted):
    other = 0.75 if any(s.startswith("crit") for s in wanted) else 1
    weights = {}
    for stat in wanted:
        weights[stat] = 1 if stat.startswith("crit") else 0.5 if stat == "enerRech_" else other
        if stat in FLAT:
            weights[FLAT[stat]] = 0.25
    return weights


def build(go, rater, knowledge, version, built):
    """Returns the pack and a list of things a person should know about."""
    go, rater, knowledge = Path(go), Path(rater), Path(knowledge)
    report = []
    stats = load(go / "libs/gi/stats/src/allStat_gen.json")
    char_names = load(go / LOCALE / "charNames_gen.json")
    weapon_names = load(go / LOCALE / "weaponNames_gen.json")
    set_names = load(go / LOCALE / "artifactNames_gen.json")
    ratings = load(rater / "internal/data/characters.json")
    set_effects = load(rater / "internal/data/artifacts.json")
    aliases = load(knowledge / "aliases.json")

    weapons = {}
    for key, w in stats["weapon"]["data"].items():
        secondary = None
        if len(w["lvlCurves"]) > 1:
            curve = w["lvlCurves"][1]
            value = curve["base"] * stats["weapon"]["expCurve"][curve["curve"]][90]
            secondary = {"key": curve["key"], "value": round(value * 100 if curve["key"].endswith("_") else value, 1)}
        weapons[key] = {"name": look_up(weapon_names, key, "Name"), "weaponType": w["weaponType"], "rarity": w["rarity"], "secondary": secondary}

    sets = {
        key: {"name": look_up(set_names, key, "Name"), "slots": s["slots"], "twoPiece": set_effects.get(key, {}).get("setEff") or None}
        for key, s in stats["art"]["data"].items()
    }

    # The Traveler is one entry in the game data, but plays as a different character per element.
    released = {}
    for key, c in stats["char"]["data"].items():
        if key != "Traveler":
            released[key] = (look_up(char_names, key, "Name"), c["ele"], key, c)
            continue
        for element in ELEMENTS:
            name = f"Traveler{element.capitalize()}"
            if f"{name}F" in char_names:
                released[name] = (f"Traveler ({element.capitalize()})", element, f"{name}F", c)

    characters = {}
    for key, (name, element, text_key, c) in released.items():
        text_file = go / LOCALE / f"char_{text_key}_gen.json"
        if not text_file.exists():  # not a playable character
            report.append(f"Left out, no game text: {key}")
            continue
        text = load(text_file)
        info = ratings.get(key)
        if info is None:
            report.append(f"No team data: {key}")
        stat = info and info.get("ascensionStat")
        characters[key] = {
            "name": name, "element": element, "weaponType": c["weaponType"], "rarity": c["rarity"],
            "ascensionStat": {"key": stat["key"], "value": stat["value"]} if stat and stat.get("key") else None,
            "constellations": [text.get(f"constellation{i}", {}).get("name", "") for i in range(1, 7)],
            "team": info and {
                "survival": info["survivalScore"],
                "onField": "On-Field" in info["locations"], "offField": "Off-Field" in info["locations"],
                "roles": info["roles"], "tags": sorted(k for k, v in info["teamAttr"].items() if v), "summary": info["description"],
            },
        }

    def known(keys, table, owner, what):
        found = []
        for key in keys:
            key = aliases.get(key, key)
            if key in table:
                found.append(key)
            elif key != COMBO:
                report.append(f"{owner}: dropped unknown {what} {key}")
        return found

    builds = {}
    for key, variants in load(rater / "config.json")["characters"].items():
        if key not in characters:
            report.append(f"Left out, not in the game data: {key}")
            continue
        builds[key] = [{
            "name": name, "label": b["buildHelp"],
            "weapons": known(b["recommendedWeapons"], weapons, key, "weapon"),
            "sets": known(b["allowedSets"], sets, key, "set"), "altSets": known(b["altSets"], sets, key, "set"),
            "comboEffects": b["allowedEffects"], "mainStats": b["allowedMainstats"], "substats": substat_weights(b["allowedSubs"]),
            "energyTarget": b["recommendedER"], "recommendedConstellation": b["recommendedConstellation"],
        } for name, b in variants.items()]
        for b in builds[key]:
            wrong = [w for w in b["weapons"] if weapons[w]["weaponType"] != characters[key]["weaponType"]]
            for w in wrong:
                report.append(f"{key}: dropped {w}, wrong weapon type")
            b["weapons"] = [w for w in b["weapons"] if w not in wrong]
    for key, c in characters.items():
        if c["team"] and key not in builds:
            report.append(f"No build: {key}")

    with open(rater / "internal/data/compatibility.csv", encoding="utf-8", newline="") as file:
        rows = list(csv.reader(file))
    for key in dict.fromkeys(rows[0][1:] + [row[0] for row in rows[1:] if row]):
        if key and key not in characters:
            report.append(f"Pair scores: unknown {key}")
    pair_scores = {}
    for row in rows[1:]:
        if row and row[0] in characters:
            scores = {b: int(s) for b, s in zip(rows[0][1:], row[1:]) if s.strip() and b in characters and b != row[0]}
            if scores:
                pair_scores[row[0]] = scores

    guide_teams = []
    for file in sorted((rater / "templates/guides").glob("*.md")):
        header = file.read_text(encoding="utf-8").split("### BEGIN GUIDE ###")[0]
        if not header.lstrip().startswith("{"):
            continue
        for team in json.loads(header).get("teamsDisplayed", []):
            keys = sorted({member[0] for member in team})
            unknown_keys = [key for key in keys if key not in characters or key not in builds]
            if unknown_keys or len(keys) != 4:
                report.append(f"{file.stem} guide: dropped team {', '.join(m[0] for m in team)}")
            elif keys not in guide_teams:
                guide_teams.append(keys)

    rules = load(knowledge / "team_rules.json")
    effects = load(knowledge / "constellations.json")
    for key in [r["character"] for r in rules] + list(effects) + [p for e in effects.values() for x in e for p in x.get("pairs", {})]:
        look_up(characters, key, "Game data")

    return {
        "schema": SCHEMA, "version": version, "built": built, "characters": characters, "weapons": weapons, "sets": sets,
        "builds": builds, "pairScores": pair_scores, "rules": rules, "constellationEffects": effects, "guideTeams": guide_teams,
    }, report


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for name in ("go", "rater", "knowledge", "out", "version"):
        parser.add_argument(f"--{name}", required=True)
    args = parser.parse_args()
    pack, report = build(args.go, args.rater, args.knowledge, args.version, int(time.time()))
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(pack, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print("\n".join(report))
    print(f"{len(pack['characters'])} characters, {len(pack['weapons'])} weapons, {len(pack['sets'])} sets, {out.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
