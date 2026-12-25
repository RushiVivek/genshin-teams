# Genshin Teams

An Android app that suggests teams, weapons and artifacts from what you own in Genshin Impact, taking your constellations into account.

- **Teams:** ranked, with reasons, and gear for all four members. Nothing is used twice.
- **Abyss:** two teams that share no characters or gear.
- **Upgrades:** who to build, what to farm, and which character would open a better team.

Scores are guidance based on known team chemistry, constellations and how built your characters are. They are not damage simulations.

Your account stays on your phone. The app itself contacts HoYoverse's servers when you log in or sync,
and GitHub for new game data when you open it. It has no ads or tracking. HoYoLAB's own pages may load other services.
You log in on HoYoLAB's own page. The login is stored encrypted, left out of backups and erased when you log out. HoYoLAB
sync is unofficial and works for the America, Europe, Asia and TW, HK, MO servers.

## Install

1. On your phone (Android 10 or newer), download the APK from the latest [release](../../releases/latest).
2. Open it and allow installing from your browser if Android asks.

Log in to HoYoLAB to load your characters and the gear they wear. Spare artifacts only come from a scan file in the GOOD
format. You can also add characters and weapons by hand.

## Build

Needs JDK 21 and the Android SDK.

```
./gradlew :engine:test :app:testDebugUnitTest :app:assembleDebug
```

## Game data

New characters, weapons, sets, builds and pictures reach the app by themselves. Every day, [a job](.github/workflows/data.yml) builds them
from Genshin Optimizer and Genshin Rater, checks them and publishes them to the [`data`](../../tree/data) branch. The app looks there when
it starts, and when you ask it to in Settings. If a check fails, nothing is published and GitHub emails the owner of this repository.

If something was removed on purpose, start the job by hand under Actions and allow removals.

Constellation effects are written by hand in `knowledge/constellations.json`. Characters without any there still work, with a default.

To also update the data that comes with the app, which is only needed for a first start without internet:

```
python3 tools/build_pack.py --go <genshin-optimizer checkout> --rater <genshinRater checkout> \
  --knowledge knowledge --out app/src/main/assets/pack.json --version <date>
python3 tools/build_art.py --go <genshin-optimizer checkout> --pack app/src/main/assets/pack.json --out app/src/main/assets/art
```

The second one needs `pip install pillow`.

## Release

Releases are signed with one permanent key. **Back it up:** if it's lost, updates need an uninstall, which deletes the saved account.

1. Create the key on your own computer, outside this repository. It asks for a password.
   ```
   keytool -genkeypair -v -keystore genshin-teams.jks -alias genshin-teams -keyalg RSA -keysize 4096 -validity 10000
   ```
2. In the repository's Settings, under Secrets and variables, then Actions, add:
   - `RELEASE_KEYSTORE_BASE64`: the output of `base64 -w0 genshin-teams.jks`
   - `RELEASE_KEYSTORE_PASSWORD` and `RELEASE_KEY_PASSWORD`: the password you chose
   - `RELEASE_KEY_ALIAS`: `genshin-teams`
3. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, then push a tag such as `v0.1.0`.

## Credits

See [CREDITS.md](CREDITS.md). The app includes data that is free for noncommercial use only, and game pictures that belong to HoYoverse.
