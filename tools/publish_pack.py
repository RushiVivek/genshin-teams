#!/usr/bin/env python3
"""Puts a new pack and its pictures into a checkout of the data branch, if anything changed.

    python3 tools/publish_pack.py --pack FILE --art DIR --data DIR [--app VERSION] [--allow-removals]

Prints "changed" or "unchanged".
"""
import argparse
import hashlib
import json
import shutil
from pathlib import Path

DATES = ("version", "built")


def dump(value):
    return json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode()


def content(pack):
    return {key: value for key, value in pack.items() if key not in DATES}


def read(file):
    return json.loads(file.read_text(encoding="utf-8")) if file.exists() else None


def publish(pack, art, data, app, allow_removals=False):
    """[app] is the newest released app version, or None."""
    art, data = Path(art), Path(data)
    pictures = {f.relative_to(art).with_suffix("").as_posix(): hashlib.sha256(f.read_bytes()).hexdigest()[:16] for f in sorted(art.rglob("*.webp"))}
    old = read(data / "pack.json")
    latest = read(data / "latest.json")
    if old and content(old) == content(pack) and read(data / "art.json") == pictures:
        if latest["app"] == app:
            return False
        (data / "latest.json").write_bytes(dump({**latest, "app": app}))
        return True
    lost = (read(data / "art.json") or {}).keys() - pictures.keys()
    if lost and not allow_removals:
        raise SystemExit(f"Pictures gone: {sorted(lost)}")
    shutil.rmtree(data / "art", ignore_errors=True)
    shutil.copytree(art, data / "art")
    files = {"pack": dump(pack), "art": dump(pictures)}
    for name, body in files.items():
        (data / f"{name}.json").write_bytes(body)
    (data / "latest.json").write_bytes(dump({
        "schema": pack["schema"], "built": pack["built"], "app": app,
        **{f"{name}Sha256": hashlib.sha256(body).hexdigest() for name, body in files.items()},
    }))
    return True


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for name in ("pack", "art", "data"):
        parser.add_argument(f"--{name}", required=True)
    parser.add_argument("--app", default="")
    parser.add_argument("--allow-removals", action="store_true")
    args = parser.parse_args()
    changed = publish(read(Path(args.pack)), args.art, args.data, args.app.removeprefix("v") or None, args.allow_removals)
    print("changed" if changed else "unchanged")


if __name__ == "__main__":
    main()
