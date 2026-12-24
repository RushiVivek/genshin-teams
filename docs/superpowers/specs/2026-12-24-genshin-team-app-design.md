# Genshin team app: design

Status: approved 2026-12-24, then updated to use Genshin Rater's data. Items marked **(my call)** were not discussed and are easy to change.

## Why
See every character, weapon and artifact you own, and get good teams with the best weapon and
artifacts for each member, taking constellations into account. You play mainly on Android,
sometimes on Linux, and have no Windows PC.

## Goals
- Work entirely on an Android phone, without root or a PC.
- Suggest teams you can build now, and explain each one.
- Keep working when a new patch adds characters, weapons or artifacts.

## Non-goals
- Exact damage simulation. Genshin Optimizer does that, and the app can export a file for it.
- Automating the game, changing its files, or hiding from its checks.
- iOS, Play Store release, or accounts on a server of ours.

## Approaches considered
1. **Android app with HoYoLAB sync plus optional deep scan. Chosen.** Works on the phone alone.
   Costs: unofficial data sources, installed as an APK.
2. Web page that loads a scan file. Simpler, but it can't sync with HoYoLAB and depends on a scanner.
3. Team suggestions added to a copy of Genshin Optimizer. Exact damage, but a far bigger job
   and harder to keep current.

## Getting the account
| Source | Provides | Role |
|---|---|---|
| HoYoLAB sync | Characters, constellations, levels, talents, equipped gear | Main |
| Deep scan | The above plus spare weapons and artifacts | Optional, off by default |
| GOOD file import | Same as a deep scan | Optional |
| By hand | Spare weapons, corrections | Always available |

- **HoYoLAB:** login happens on HoYoLAB's own page inside the app. The session is stored encrypted
  on the phone, sent only to HoYoLAB, and erased on logout. The app never sees or stores the password.
- **Deep scan:** built from antalikra/genshin-artifact-scanner. The first use shows a plain warning:
  it is unofficial, it decrypts a copy of game traffic, and account risk is low but not zero. The VPN
  covers only Genshin and stops when the scan finishes. Other VPNs are paused while it runs.
- **Merging:** a sync updates characters and equipped gear and keeps known spare gear. A full scan or
  import replaces all gear. A sync also replaces what you typed in by hand
  for characters HoYoLAB lists, so typing an account in first does no harm **(my call, changed in part 2)**.

## Suggestions
**Team knowledge** is data, not code. Pair scores (how well two characters work together) and builds
(weapons, sets, stats, energy) come from Genshin Rater. We add team rules and constellation effects.

**Team score** combines:
- how well all six pairs in the team work together
- constellation effects: better rating, changed role, or a team type unlocked
- how built each member is: level, talents, gear
- missing essentials, such as healing or energy, as a penalty

**Gear:** weapons and artifacts are chosen from what you own, for all four members together, with
nothing used twice. With HoYoLAB data only, the app says spare artifacts are not included.

**Screens**
- **Teams:** ranked list with reasons. Lock or exclude characters.
- **Team detail:** each member's weapon, five artifacts, target stats, and what to swap from whom.
- **Abyss:** two teams sharing no characters or gear.
- **Next upgrades:** who to build, sets to farm, teams that are one character away.
- **My account:** everything owned, editing by hand, import and export.
- **Settings:** login, deep scan, updates, credits.

## Keeping up with new patches
Game data is a **data pack**, separate from the app. The app checks for a newer pack on opening, and
can be used offline with the last one.

| Part | How it updates |
|---|---|
| Names, stats, weapon and set effects | Automatic job pulls from Genshin Optimizer and publishes a pack |
| Pair scores and builds | Automatic job pulls from Genshin Rater |
| Constellation effects | A default for everyone; special cases written by a person or Claude, then reviewed |
| Deep-scan item lists | In the pack, built by our own job from the public Dimbreath game data on GitLab |
| Deep-scan keys | In the pack, taken from Irminsul or another scanner project once one publishes them |
| Game protocol or HoYoLAB changes | Need a new app version. The app shows a notice. Protocol fixes come from the auto-artifactarium library that the scanners share |

The app does not depend on antalikra's scanner being maintained: we keep our own copy of the code.
If nobody publishes new keys or protocol fixes, deep scan stops working and everything else carries on.

- Every pack is checked for errors before publishing. The app rejects a damaged pack and keeps the old one.
- A new character without team knowledge still appears, marked "no team data yet". They are left out of
  rankings rather than guessed at.

## Problems and what the user sees
- HoYoLAB session expired: ask to log in again; existing data stays.
- HoYoLAB asks for verification: open its page to complete it.
- Deep scan fails: say why, stop the VPN, and keep the old data.
- Unknown item in a scan: keep it, count it, and suggest an update.

## Privacy and credits
No ads, tracking or server of ours. Network use is limited to HoYoLAB, the data pack host, and relaying
Genshin's own traffic during a scan. A credits page carries the MIT notices for antalikra's scanner,
Irminsul (Erik Gilling), auto-artifactarium and its origins (IceDynamix and contributors), and
Genshin Optimizer (frzyc). Genshin Rater's data is under PolyForm Noncommercial 1.0.0, so the app stays free
and noncommercial and ships that license.

## Build choices (my call)
- Kotlin with Jetpack Compose. Android 10 or newer.
- The scanner's Rust core is reused with as few changes as possible.
- The suggestion engine is plain Kotlin with no Android parts, so it can be tested on its own.
- Code, data packs and APKs live in one public GitHub repository, so phones can download packs without a
  login. GitHub's build service makes the APK.

## Order of work
1. Data pack, import by file and by hand, suggestion engine, screens.
2. HoYoLAB sync, tested by you on your phone.
3. Automatic data updates.
4. Deep scan, tested by you on your phone.

Step 1 comes first because sync can't be tested without a real account.

## Testing
- Engine: made-up accounts, including the same roster at C0 and C6, checking that nothing is used twice.
- Imports and packs: valid, damaged, and unknown-item files.
- HoYoLAB: saved sample replies with personal details removed.
- Deep scan: the scanner's own fake-server test, then a real scan on your phone.

## Done when
From a fresh install, you log in, sync, and get ranked teams with specific gear and reasons that respect
your constellations, and a new data pack adds a character without reinstalling the app.
