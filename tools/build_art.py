#!/usr/bin/env python3
"""Shrinks the game art we show from a Genshin Optimizer checkout. Needs Pillow.

    python3 tools/build_art.py --go DIR --pack app/src/main/assets/pack.json --out app/src/main/assets/art
"""
import argparse
import json
import re
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

from PIL import Image

ASSETS = "libs/gi/assets/src/gen"
SLOTS = ["flower", "plume", "sands", "goblet", "circlet"]


def images(folder):
    """What each picture in a folder is for, from its generated index."""
    index = folder / "index.ts"
    if not index.exists():
        return {}
    return {name: folder / file for name, file in re.findall(r"import (\w+) from '\./([\w.-]+\.png)'", index.read_text())}


def shrink(source, target, size):
    target.parent.mkdir(parents=True, exist_ok=True)
    with Image.open(source) as image:
        image = image.convert("RGBA")
        image.thumbnail(size, Image.LANCZOS)
        image.save(target, "WEBP", quality=80, method=4)


def build(go, pack, out):
    """Writes the art and returns what is missing."""
    gen, out = Path(go) / ASSETS, Path(out)
    report, jobs = [], []
    for old in out.glob("*/*.webp"):
        old.unlink()
    for key in pack["characters"]:
        found = images(gen / "chars" / key)
        if "icon" not in found and key.startswith("Traveler"):
            found = {**images(gen / "chars/TravelerF"), **found}
        if "icon" in found:
            jobs.append((found["icon"], out / "character" / f"{key}.webp", (192, 192)))
        else:
            report.append(f"No portrait: {key}")
        if "banner" in found:
            jobs.append((found["banner"], out / "card" / f"{key}.webp", (840, 400)))
    for key in pack["weapons"]:
        found = images(gen / "weapons" / key)
        if "icon" in found:
            jobs.append((found.get("awakenIcon", found["icon"]), out / "item" / f"{key}.webp", (96, 96)))
        else:
            report.append(f"No picture: {key}")
    for key in pack["sets"]:
        found = images(gen / "artifacts" / key)
        for slot in SLOTS:
            if slot in found:
                jobs.append((found[slot], out / "item" / f"{key}-{slot}.webp", (96, 96)))
    with ProcessPoolExecutor() as pool:
        list(pool.map(shrink, *zip(*jobs), chunksize=16))
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for name in ("go", "pack", "out"):
        parser.add_argument(f"--{name}", required=True)
    args = parser.parse_args()
    report = build(args.go, json.loads(Path(args.pack).read_text(encoding="utf-8")), args.out)
    print("\n".join(report))
    files = list(Path(args.out).rglob("*.webp"))
    print(f"{len(files)} pictures, {sum(f.stat().st_size for f in files) // 1024} KB")


if __name__ == "__main__":
    main()
