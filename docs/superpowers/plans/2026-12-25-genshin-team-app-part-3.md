# Automatic Data Updates Implementation Plan (part 3 of 4)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** New characters, weapons, artifact sets, builds and pictures reach the app without reinstalling it.

**Architecture:** A daily GitHub job builds the pack from Genshin Optimizer and Genshin Rater, checks it, and publishes it to this
repository's `data` branch. The app looks there on opening, checks what it downloads, and switches over while running.

**Spec:** `docs/superpowers/specs/2026-12-24-genshin-team-app-design.md`, "Keeping up with new patches"

## Global Constraints
- A damaged, older or half-downloaded pack is never used. The app keeps the data it has.
- The app works offline with its last data.
- The job that reads other projects' files can't write to the repository. A second job, which only copies checked files, can.
- Requests carry nothing about the player.

## The `data` branch
| File | Holds |
|---|---|
| `latest.json` | `schema`, `built` (Unix time), `packSha256`, `artSha256`, `app` (newest released version, or null) |
| `pack.json` | The pack. Its own `built` matches |
| `art.json` | Picture path to the first 16 letters of its SHA-256 |
| `art/` | All pictures |

- The app uses whichever pack has the higher `built`: the one it came with (0 for the first) or the downloaded one.
- Only pictures the app doesn't have are downloaded. A failed picture is tried again on the next opening.
- A higher `schema` means the app is too old, so it says to update.

## Checks before publishing
The app can read it; nothing that was in the old pack is gone; everyone who had team data still has it; teams and gear can still be found.
If a check fails, nothing is published and GitHub emails the owner. A person can allow removals by starting the job by hand.

## Review Focus
1. The phone is offline, or GitHub's copies are out of step with each other: same data, no scary message on opening.
2. The app closes halfway through a download.
3. New data arrives while a team is open or a sync is running.
4. Hostile or broken file names and sizes.
5. An app update ships newer data than was downloaded.

## Tasks
- [x] **1. Publishing tool** (`tools/publish_pack.py`) and the pack's `built` time.
- [x] **2. Pack check** (`NewPackTest`) and the job (`.github/workflows/data.yml`).
- [x] **3. Updater** (`engine/update/DataUpdater.kt`).
- [x] **4. App**: check on opening, live switch, downloaded pictures, Settings.
- [x] **5. Run the real job, and update a copy of the app from it.**
- [x] **6. Review, fixes, test build.**
