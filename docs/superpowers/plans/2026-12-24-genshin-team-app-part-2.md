# HoYoLAB Sync Implementation Plan (part 2 of 4)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Log in to HoYoLAB inside the app, tap Sync, and get every character with constellations, talents and equipped gear.

**Architecture:** Requests, conversion and merging are plain Kotlin in `engine/hoyolab`, tested with saved replies. The app adds the
login window, the encrypted session and the buttons.

**Tech Stack:** as part 1. No new libraries: `HttpURLConnection`, Android `WebView`, Android Keystore.

**Spec:** `docs/superpowers/specs/2026-12-24-genshin-team-app-design.md`

## Global Constraints
- Login happens on HoYoLAB's own page. The app never reads or stores the password.
- Only the `ltuid`, `ltmid` and `ltoken` cookies are kept, encrypted, out of backups, and erased on logout. They go only to HoYoLAB's
  own servers over HTTPS, and redirects are not followed.
- No personal details in the repository: test replies are made up.
- Global servers only (`os_usa`, `os_euro`, `os_asia`, `os_cht`).
- A failed sync leaves the account as it was.

## How HoYoLAB works
From genshin.py (MIT), checked against a real reply in another open-source project.

| Step | Request |
|---|---|
| Game accounts | `GET https://api-os-takumi.mihoyo.com/binding/api/getUserGameRolesByCookie?game_biz=hk4e_global` |
| Same, if that fails | `GET https://bbs-api-os.hoyolab.com/game_record/card/wapi/getGameRecordCard?uid=<ltuid>` |
| Character ids | `POST https://sg-public-api.hoyolab.com/event/game_record/genshin/api/character/list` |
| Everything worn | `POST .../character/detail` with `character_ids` |

- Headers: `DS` (md5 of salt, time and six random letters), `x-rpc-app_version: 1.5.0`, `x-rpc-client_type: 5`, `x-rpc-language: en-us`.
- Names come in English, so they match our data by letters and digits. An unknown name becomes a GOOD key.
- Talent levels include constellation bonuses. An active C3 or C5 names the talent it raises, so 3 is taken off.
- The Traveler is id 10000005 or 10000007. Wonderland dolls have no constellations and are skipped.
- Login finishes in a pop-up that calls back to its opener, so pop-ups need their own WebView.

## Merging
- Characters are replaced by what HoYoLAB says. Ones it doesn't list are kept.
- Gear has no unique id in the replies, so each piece is matched to a known one: same item, not worse than before.
- Gear no longer worn becomes spare instead of disappearing.

## Review Focus
1. The user typed their account by hand, then syncs: no duplicate weapons, nothing lost.
2. Syncing twice changes nothing.
3. The session expires, HoYoLAB asks for a security check, or the phone is offline: a clear message, same account.
4. Several game accounts on one login: the user chooses.
5. Logging out or importing a file while a sync runs.

## Tasks
- [x] **1. Convert replies** (`Convert.kt`, `ConvertTest`): names, Traveler, talents, stats, unknown items, dolls.
- [x] **2. Merge** (`Merge.kt`, `MergeTest`): the rules above.
- [x] **3. Client** (`HoyolabClient.kt`, `HoyolabClientTest`): signing, requests, fallback, error kinds.
- [x] **4. Session and state** (`SessionStore.kt`, `AppViewModel`): login, choose, sync, logout, expiry.
- [x] **5. Screens**: login window, start screen, Account tab, Settings, privacy text, credits.
- [x] **6. Review, fixes, test build for the user's phone.**
