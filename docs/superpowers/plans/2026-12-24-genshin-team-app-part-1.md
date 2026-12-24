# Genshin Team App, Part 1: Team Suggestions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An installable Android app that loads an account by file or by hand and suggests teams, weapons and artifacts that respect constellations.

**Architecture:** A pure Kotlin `engine` module holds all rules and has no Android code. A Python script turns Genshin Optimizer's game data, Genshin Rater's builds and pair scores, and our small `knowledge/` files into one `pack.json`, bundled with the app. A thin Compose `app` module stores the account and shows results.

**Tech Stack:** Kotlin/JVM 17, kotlinx.serialization, Jetpack Compose, Gradle, JUnit 5, Python 3 standard library, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-24-genshin-team-app-design.md`

## The four parts
The spec covers separate systems, so each gets its own plan, written when the one before it is done.

| Part | Delivers | Needs from the user |
|---|---|---|
| **1 (this plan)** | File import, editing by hand, suggestions, all main screens | A GitHub repository, trying the APK |
| 2 | HoYoLAB login and sync, merging with spare gear | Testing with their account |
| 3 | Automatic data packs and in-app updates | Nothing |
| 4 | Deep scan | Testing a scan on their phone |

## Global Constraints
- Android 10 or newer (`minSdk 29`), no root. Application id `app.genshinteams`.
- `engine` must not depend on Android.
- No ads, tracking or server of ours. Part 1 makes no network requests and does not request `INTERNET`.
- Nothing is used twice: no weapon or artifact id may appear twice in a team or an Abyss pair.
- Characters without team knowledge show "no team data yet" and are never ranked.
- Suggestions built without spare artifacts say "Spare artifacts are not included".
- Account data never enters the repository. Fixtures are made up.
- Free and noncommercial: Genshin Rater's data is under PolyForm Noncommercial 1.0.0. Its license text and credit ship in the repository and the app. Our own code is MIT.
- Credits carry the MIT notice for Genshin Optimizer (frzyc). Scanner notices arrive with Part 4.
- Pin the newest stable library versions in `gradle/libs.versions.toml` when scaffolding.

## Review Focus
1. **Traveler:** GOOD names the character `TravelerAnemo` but gear location `Traveler`. Gear must still attach (Task 2).
2. **File newer than the pack:** unknown keys are kept, counted and reported, not a crash (Task 2).
3. **Wrong or cut-off file:** a clear error, and the existing account stays untouched (Tasks 2 and 8).
4. **Small accounts:** fewer than four usable characters, or no artifacts, gives an explanation, not an empty screen or crash (Tasks 5 and 9).
5. **Large accounts:** 120 characters and 2,000 artifacts must finish in under 3 seconds on the JVM (Task 6).

## File Structure
```
genshin-teams/
  engine/src/main/kotlin/app/genshinteams/engine/
    model/Account.kt        what you own
    pack/Pack.kt            game data and knowledge types, loading, validation
    good/Good.kt            GOOD import and export
    score/MemberRating.kt   constellations and build level
    score/TeamFinder.kt     ranked teams
    gear/ArtifactPicker.kt  best five artifacts for one member
    gear/GearPlanner.kt     weapons and artifacts for a whole team
    plan/AbyssPlanner.kt    two teams, nothing shared
    plan/UpgradeAdvisor.kt  who to build, what to farm
  engine/src/test/          tests, fixtures/mini-pack.json
  knowledge/constellations.json, knowledge/team_rules.json, knowledge/aliases.json
  tools/build_pack.py, tools/test_build_pack.py
  app/                      Android app; pack at src/main/assets/pack.json
  .github/workflows/build.yml
```

---

### Task 1: Project, account model and data pack types

**Files:** Create Gradle files, `model/Account.kt`, `pack/Pack.kt`, `fixtures/mini-pack.json`, `PackTest.kt`. Move the existing `docs/` into the repository.

**Interfaces (Produces):** all types `@Serializable`; stat names are GOOD keys such as `critRate_`, percentages as 5.8, not 0.058.
```kotlin
enum class Slot { flower, plume, sands, goblet, circlet }
data class OwnedCharacter(val key: String, val level: Int, val constellation: Int, val ascension: Int, val auto: Int, val skill: Int, val burst: Int)
data class OwnedWeapon(val id: String, val key: String, val level: Int, val ascension: Int, val refinement: Int, val location: String?)
data class Substat(val key: String, val value: Double)
data class OwnedArtifact(val id: String, val setKey: String, val slot: Slot, val level: Int, val rarity: Int, val mainStat: String, val substats: List<Substat>, val location: String?)
data class Account(val characters: List<OwnedCharacter>, val weapons: List<OwnedWeapon>, val artifacts: List<OwnedArtifact>, val spareArtifactsKnown: Boolean)

data class StatValue(val key: String, val value: Double)
data class CharacterInfo(val name: String, val element: String, val weaponType: String, val rarity: Int, val ascensionStat: StatValue?, val constellations: List<String>, val team: TeamInfo?)
data class TeamInfo(val survival: Int, val onField: Boolean, val offField: Boolean, val roles: Set<String>, val tags: Set<String>, val summary: String)
data class WeaponInfo(val name: String, val weaponType: String, val rarity: Int, val secondary: StatValue?)
data class SetInfo(val name: String, val slots: Set<Slot>, val twoPiece: String?)
data class Build(val name: String, val label: String, val weapons: List<String>, val sets: List<String>, val altSets: List<String>, val comboEffects: Set<String>,
  val mainStats: Map<Slot, List<String>>, val substats: Map<String, Double>, val energyTarget: Int, val recommendedConstellation: Int)
data class ConstellationEffect(val min: Int, val change: Int, val reason: String, val pairs: Map<String, Int> = emptyMap())
data class Need(val elements: Set<String> = emptySet(), val tag: String? = null, val count: Int, val sameElement: Boolean = false)
data class TeamRule(val character: String, val needs: List<Need> = emptyList(), val onlyElements: Set<String>? = null, val noDendroWithPyroExcept: Set<String>? = null)
data class Pack(val schema: Int, val version: String, val characters: Map<String, CharacterInfo>, val weapons: Map<String, WeaponInfo>, val sets: Map<String, SetInfo>,
  val builds: Map<String, List<Build>>, val pairScores: Map<String, Map<String, Int>>, val rules: List<TeamRule>, val constellationEffects: Map<String, List<ConstellationEffect>>)
fun Pack.pairScore(a: String, b: String): Int       // order does not matter; 0 when unknown
sealed interface PackResult { data class Ok(val pack: Pack) : PackResult; data class Bad(val problems: List<String>) : PackResult }
fun loadPack(json: String): PackResult
```
`team == null` or no builds means "no team data yet". Rule counts cover all four members, including the character itself.

- [ ] **Step 1:** Scaffold `engine` with JUnit 5. Write `mini-pack.json`: Bennett, Xiangling, Xingqiu, Sucrose, Raiden, Kazuha, Zhongli, Hu Tao and TravelerAnemo, with two weapons per weapon type, and four sets.
- [ ] **Step 2: Write failing tests**
```kotlin
@Test fun `mini pack loads`() = assertIs<PackResult.Ok>(loadPack(miniPack))
@Test fun `broken json is rejected, not thrown`() = assertIs<PackResult.Bad>(loadPack("{"))
@Test fun `unknown weapon in knowledge is named`() { /* replace a recommended weapon with "Nope" */ assertTrue((r as Bad).problems.any { "Nope" in it }) }
@Test fun `newer schema is rejected`() = assertIs<PackResult.Bad>(loadPack(miniPack.replace("\"schema\": 1", "\"schema\": 2")))
```
- [ ] **Step 3:** Run `gradle :engine:test`. Expected: FAIL, `loadPack` unresolved.
- [ ] **Step 4:** Implement the types and `loadPack`. Validation: every referenced character, weapon and set exists; pair scores are 0 to 10; recommended weapons match the character's weapon type.
- [ ] **Step 5:** Run `gradle :engine:test`. Expected: PASS. Commit.

### Task 2: GOOD import and export

**Files:** Create `good/Good.kt`, `GoodTest.kt`, `fixtures/good-v3.json`.

**Interfaces (Produces):**
```kotlin
sealed interface ImportResult {
  data class Ok(val account: Account, val unknownKeys: Set<String>) : ImportResult
  data class Failed(val message: String) : ImportResult }
fun importGood(json: String, pack: Pack): ImportResult
fun exportGood(account: Account): String   // GOOD version 3
```

- [ ] **Step 1: Write failing tests**
```kotlin
@Test fun `traveler gear attaches`()       // location "Traveler" becomes "TravelerAnemo"
@Test fun `unknown character is kept and reported`() { assertEquals(setOf("BrandNew"), ok.unknownKeys); assertTrue(ok.account.characters.any { it.key == "BrandNew" }) }
@Test fun `not a GOOD file`() = assertEquals("This isn't a GOOD file.", failed("{\"a\":1}").message)
@Test fun `cut-off file`() = assertEquals("This file is damaged or incomplete.", failed(good.take(200)).message)
@Test fun `versions 1 and 2 load`()
@Test fun `missing sections become empty lists`()
@Test fun `ids are unique even when gear is identical`()
@Test fun `export then import gives the same account`()
```
- [ ] **Step 2:** Run and see them fail.
- [ ] **Step 3:** Implement. Ignore unknown fields. Ids are `w0..`, `a0..` by file order. An import sets `spareArtifactsKnown = true`. With several Travelers, gear goes to the highest-level one.
- [ ] **Step 4:** Tests pass. Commit.

### Task 3: Member rating

**Files:** Create `score/MemberRating.kt`, `MemberRatingTest.kt`.

**Interfaces (Produces):**
```kotlin
data class MemberRating(val rating: Int, val reasons: List<String>)
fun rateMember(c: OwnedCharacter, pack: Pack): MemberRating
fun weaponScore(w: OwnedWeapon, b: Build, pack: Pack): Double                 // 0..100
fun buildLevel(c: OwnedCharacter, account: Account, pack: Pack): Double       // 0..100
```
- **Constellations, for everyone:** C1 to C6 add 5, 10, 3, 5, 3, 14 by default. An entry in `constellationEffects` replaces the default for that constellation. The reason is ours when written, else the constellation's name.
- `rating` = 60 + constellation changes, minus 20 if below the build's `recommendedConstellation`, limited to 0..100.
- `weaponScore` = 100 − 5 × place in the list, or rarity × 8 when unlisted; times 0.7 + 0.3 × level/90. Wrong weapon type is 0.
- `buildLevel` = 40% level/90, 20% mean talent/10 (max 1), 20% equipped `weaponScore`, 20% equipped artifact value ÷ 40 (max 1).

- [ ] **Step 1: Write failing tests**
```kotlin
@Test fun `C6 rates higher than C0`()
@Test fun `only met constellations give reasons`()
@Test fun `our entry replaces the default`()
@Test fun `below the recommended constellation costs 20`()
@Test fun `level 1 without gear is near zero`() = assertTrue(buildLevel(fresh, empty, pack) < 5.0)
```
- [ ] **Step 2:** See them fail, implement, see them pass. Commit. `buildLevel` needs Task 4's `artifactValue`, so do Task 4 first.

### Task 4: Artifact picker

**Files:** Create `gear/ArtifactPicker.kt`, `ArtifactPickerTest.kt`.

**Interfaces (Produces):**
```kotlin
data class ArtifactBuild(val pieces: Map<Slot, OwnedArtifact>, val value: Double, val activeSets: List<String>, val energy: Double, val notes: List<String>)
fun artifactValue(a: OwnedArtifact, b: Build): Double
fun pickArtifacts(key: String, b: Build, weapon: OwnedWeapon?, available: List<OwnedArtifact>, pack: Pack): ArtifactBuild
```
Values are in "useful rolls":
- **Substats:** weight × value ÷ largest 5-star roll for that stat.
- **Main stat:** a wanted one on sands, goblet or circlet adds 8 × level/20; an unwanted one adds 0.
- **Set:** a complete recommended set adds 10, an alternative set 8, two different 2-piece sets whose effects are in `comboEffects` 5, and one such pair 2.
- **Energy:** 100 + ascension stat + weapon + artifact Energy Recharge. Each 6.5% below `energyTarget` costs 1.

Search: for each recommended or alternative set, each useful 2+2 pair, and "no set", keep the best 6 pieces per slot from its sets and the best 6 from any set, then try all combinations that complete it.

- [ ] **Step 1: Write failing tests**
```kotlin
@Test fun `complete good set beats slightly better loose pieces`()
@Test fun `off-piece goes in the slot where the set piece is worst`()
@Test fun `two plus two works`()
@Test fun `wrong main stat loses to the right one`()
@Test fun `low energy changes the choice`()
@Test fun `missing slots are left empty with a note`()  // "No goblet available"
@Test fun `no artifacts gives an empty build`()
```
- [ ] **Step 2:** See them fail, implement, see them pass. Commit.

### Task 5: Team finder

**Files:** Create `score/TeamFinder.kt`, `TeamFinderTest.kt`.

**Interfaces (Consumes):** `rateMember`, `buildLevel`, `pairScore`. **(Produces):**
```kotlin
data class Filters(val locked: Set<String> = emptySet(), val excluded: Set<String> = emptySet())
data class TeamMember(val key: String, val constellation: Int, val rating: Int, val build: Double)
data class Team(val members: List<TeamMember>, val chemistry: Double, val score: Double, val reasons: List<String>, val warnings: List<String>)
data class TeamSearch(val teams: List<Team>, val noTeamData: List<String>, val message: String?)
fun findTeams(account: Account, pack: Pack, filters: Filters = Filters(), limit: Int = 50): TeamSearch
```
- Chemistry = geometric mean of the six pair scores × 10. A met constellation's `pairs` replaces a pair score when higher. Teams with a pair at 0 or chemistry under 60 are dropped, as are teams that break a rule.
- Score = 40% chemistry + 35% mean rating + 25% mean build, minus 10 when total survival is 6 or less (with a warning), minus 5 when nobody is an on-field character.
- Only one Traveler element per team. Ties sort by member keys so results are stable.

- [ ] **Step 1: Write failing tests**
```kotlin
@Test fun `constellations change the order`()          // same roster at C0 and C6
@Test fun `a constellation can open a team`()          // through pairs
@Test fun `a broken rule drops the team`()             // e.g. a needed element is missing
@Test fun `locked characters are in every team`()
@Test fun `excluded characters are in none`()
@Test fun `locked but unusable explains why`()         // message names the character
@Test fun `low survival warns and lowers the score`()
@Test fun `character without team data is listed, not ranked`()
@Test fun `three characters`() = assertEquals("You need at least four characters with team data.", search.message)
@Test fun `two traveler elements never share a team`()
```
- [ ] **Step 2:** See them fail, implement, see them pass. Commit.

### Task 6: Gear for the whole team

**Files:** Create `gear/GearPlanner.kt`, `GearPlannerTest.kt`.

**Interfaces (Consumes):** `pickArtifacts`, `Team`. **(Produces):**
```kotlin
data class MemberGear(val key: String, val weapon: OwnedWeapon?, val artifacts: ArtifactBuild, val takenFrom: Map<String, String>, val buildName: String, val wantedSet: String?, val targetStats: Map<Slot, List<String>>)
data class GearPlan(val members: List<MemberGear>, val notes: List<String>)
fun planGear(team: Team, account: Account, pack: Pack, usedIds: Set<String> = emptySet()): GearPlan
```
Build: use the one marked `(R)`, except that an Electro or Pyro member with an Elemental Mastery build uses it when the team has both Dendro and Hydro. Weapons: take each member's best 6 by `weaponScore` and choose the highest-scoring combination without reuse. Artifacts: members choose in turn, on-field damage dealers first, removing used pieces each time. Also try each member going first and keep the best total, weighting on-field damage dealers 1.3 and other damage dealers 1.15. `takenFrom` maps an item id to its current wearer when that is someone else.

- [ ] **Step 1: Write failing tests**
```kotlin
@Test fun `nothing is used twice`()
@Test fun `one good weapon wanted by two goes where the total is best`()
@Test fun `usedIds are avoided`()
@Test fun `takenFrom names the current wearer`()
@Test fun `equipped-only accounts carry the spare artifacts note`()
@Test fun `large account finishes in under 3 seconds`()   // 120 characters, 2000 artifacts, findTeams + 10 plans
```
- [ ] **Step 2:** See them fail, implement, see them pass. Commit.

### Task 7: Abyss teams and upgrades

**Files:** Create `plan/AbyssPlanner.kt`, `plan/UpgradeAdvisor.kt` and a test for each.

**Interfaces (Produces):**
```kotlin
data class AbyssPlan(val first: Team, val firstGear: GearPlan, val second: Team, val secondGear: GearPlan)
fun planAbyss(account: Account, pack: Pack, filters: Filters = Filters()): AbyssPlan?
sealed interface Upgrade {
  data class Build(val key: String, val gain: Double, val team: Team) : Upgrade
  data class Farm(val sets: List<String>, val forCharacters: List<String>) : Upgrade
  data class OneAway(val missingKey: String, val team: Team) : Upgrade }
fun suggestUpgrades(account: Account, pack: Pack): List<Upgrade>
```
Abyss: from the top 200 teams, take the 10 best pairs that share nobody, plan gear for both orders, and keep the best total of team score plus artifact value. `Build` gain = best team score with that character at build 100, minus now; show the top 5. `OneAway` = teams that beat your best with one unowned character at C0, build 70 (rarity 4 characters listed first when gains are equal); show the top 5. `Farm` = the best set each member of your top 3 teams is missing.

- [ ] **Step 1: Write failing tests**
```kotlin
@Test fun `abyss teams share no character, weapon or artifact`()
@Test fun `fewer than eight usable characters gives null`()
@Test fun `the underbuilt key member is suggested first`()
@Test fun `one away never suggests an owned character`()
@Test fun `a completed set is not suggested for farming`()
```
- [ ] **Step 2:** See them fail, implement, see them pass. Commit.

### Task 8: Real data pack

**Files:** Create `tools/build_pack.py`, `tools/test_build_pack.py`, `knowledge/*.json`, `RealPackTest.kt`, `licenses/`. Output `app/src/main/assets/pack.json`.

**Interfaces (Produces):** `python3 tools/build_pack.py --go <genshin-optimizer checkout> --rater <genshinRater checkout> --knowledge knowledge --out <file> --version <text>`

| Data | Source |
|---|---|
| Characters, weapons, sets | Genshin Optimizer `libs/gi/stats/src/allStat_gen.json` and the English names in `libs/gi/dm-localization` |
| Constellation names | `char_<Key>_gen.json` in the same place |
| Builds | Genshin Rater `config.json` |
| Survival, field, roles, tags, two-piece effects | Genshin Rater `internal/data/characters.json`, `artifacts.json` |
| Pair scores | Genshin Rater `internal/data/compatibility.csv` |
| Team rules | `knowledge/team_rules.json`, written from Genshin Rater's `filters.go` |
| Constellation effects | `knowledge/constellations.json`, ours |

Substat weights: crit 1; Energy Recharge 0.5; others 0.75, or 1 when the build has no crit; flat HP, ATK and DEF 0.25 when the percentage is wanted. `aliases.json` maps weapon names the two projects spell differently.

- [ ] **Step 1:** Write failing Python tests with a tiny fake checkout: output has the Task 1 shape; a missing name fails with that key; an unknown weapon or set is dropped and reported; a character missing from Genshin Rater has no team data.
- [ ] **Step 2:** Implement. Run `python3 -m unittest discover tools`. Expected: OK.
- [ ] **Step 3:** Write constellation effects after reading each constellation's text in Genshin Optimizer's data. Only write an entry where the default is clearly wrong.
- [ ] **Step 4:** `RealPackTest`: the pack loads as `Ok`; the full roster at level 90 gives at least 50 teams; prints characters without team data.
- [ ] **Step 5:** Give the user that list and 10 sample teams to sanity-check. Commit.

### Task 9: Android app

**Files:** Create `app/` with `AccountStore.kt`, `AppViewModel.kt`, one file per screen in `ui/`, and tests for the first two.

**Interfaces (Produces):**
```kotlin
class AccountStore(dir: File) { fun load(): Account; fun save(a: Account) }   // writes a temp file, then renames
class AppViewModel(store: AccountStore, pack: Pack, worker: CoroutineDispatcher) {
  val state: StateFlow<AppState>
  fun importFile(json: String); fun exportFile(): String; fun setFilters(f: Filters)
  fun upsertCharacter(c: OwnedCharacter); fun removeCharacter(key: String); fun addWeapon(key: String, level: Int, refinement: Int); fun removeWeapon(id: String) }
```
Screens, with bottom tabs **Teams, Abyss, Upgrades, Account** and Settings behind an icon:
- **Teams:** names, score, reasons; lock and exclude chips. Tap for detail: each member's weapon, five artifacts, target stats, and "take from X".
- **Abyss** and **Upgrades:** results from Task 7.
- **Account:** search, edit by hand, import and export through Android's file picker, "no team data yet" labels.
- **Settings:** data version and credits.

Importing over an existing account asks first: "Replace your current account?" Game pictures of characters, weapons and artifacts, credited to HoYoverse.

- [ ] **Step 1: Write failing tests**
```kotlin
@Test fun `bad import keeps the old account and shows the message`()
@Test fun `damaged save file opens as an empty account and keeps a copy`()
@Test fun `hand edits survive a restart`()
@Test fun `new results replace old ones when edits come quickly`()
@Test fun `empty account shows how to start`()
```
- [ ] **Step 2:** See them fail, implement the store and view model, see them pass. Commit.
- [ ] **Step 3:** Build the screens using the frontend-design skill. Check light and dark themes, large text, and a 360 dp wide phone.
- [ ] **Step 4:** Run `gradle :app:lintDebug :app:testDebugUnitTest :app:assembleDebug`. Expected: BUILD SUCCESSFUL. This needs `dl.google.com`, which this environment blocks today; if it stays blocked, GitHub Actions does this step.
- [ ] **Step 5:** Commit.

### Task 10: Installable release

**Files:** Create `.github/workflows/build.yml`, `README.md`, `LICENSE`, `CREDITS.md`.

- [ ] **Step 1:** The user creates the public repository. Push the branch.
- [ ] **Step 2:** The workflow runs all engine, tool and app tests on every push. A `v*` tag also builds a signed release APK and attaches it to a GitHub release.
- [ ] **Step 3:** Signing uses one permanent key held in GitHub Actions secrets, never in the repository. Without it, updates would need an uninstall, which deletes the saved account. Give the user the steps to create the key and a backup.
- [ ] **Step 4:** Tag `v0.1.0`. Check that the release has the APK and that `apksigner verify` passes.
- [ ] **Step 5:** The user installs it on their phone, adds or imports an account, and checks that the top teams make sense.

## Part 1 is done when
From a fresh install, an imported or hand-entered account gives ranked teams with reasons and specific gear,
changing a constellation can change the result, and nothing is used twice.
