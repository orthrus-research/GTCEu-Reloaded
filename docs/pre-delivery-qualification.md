# 3.0 alpha validation

Artifact: `gtceu-reloaded-3.0.0-reloaded.1-alpha.1.jar`, 12,221,370 bytes.
SHA-256: `505577d9a6c90d347bb1447a4d4b3b8bd0ad9f971ab8798ae6b7094b37395ece`.
Built from `b33254ee3` on `feat/render-interface-release` and first named by set revision `b7ef0a5a2`;
revision `9954ed719` names the same bytes. Validated December 7, 2026. `set.pin` has moved on since: the revision
it names now carries a later build of this branch and a later Cubature, which this report does not cover.

Its companion files are the development JAR `gtceu-reloaded-3.0.0-reloaded.1-alpha.1-mcp.jar`
(12,092,539 bytes, `65b8bd15167fcb6fee4220079bdb53ed6aeb1e1a3e8a8ea9399ac3565aa5b479`) and the
sources `gtceu-reloaded-3.0.0-reloaded.1-alpha.1-sources.jar` (9,271,767 bytes,
`cb9b288a2202ddd55efe74f3ea0c8e43114599f05348a7a5bb203676f668d5ad`). The build runs from a clean
copy of the committed tree on the set's JDK and Gradle, and its archives carry fixed timestamps.

This report covers Reloaded's native Java/Groovy authoring, representative gameplay on a client and a
dedicated server, and the upgrade of a world saved by `main`. It does not establish compatibility with every
GTCEu addon, existing pack or legacy save.

## Runtime requirements

| Component | Tested version or artifact |
| --- | --- |
| Minecraft / loader | 1.12.2 / Cleanroom 0.7.14-alpha |
| Java | Temurin 26.0.2.1+1; Java 26 product bytecode |
| OrthLib | 0.5.0 or later; tested with `orthlib-0.5.0.jar` (436,890 bytes), SHA-256 `4c30bebf7c523a77fbd2bcc2fe7a146a339da77704df3774014b4db9b524bebc` |
| CodeChickenLib | 3.3.10, Modrinth release `CBqIvJQ2`; SHA-256 `bd27374119e728569d6b8e7f493db70869cf8f915f10089b421df76b6a349b34` |
| ModularUI | 3.1.6; SHA-256 `4c16829c70b322aab735e73f53608fcabbf1d14956d5365c0c2b911c4d4dca54` |
| Groovy authoring | GroovyScript 1.5.0; SHA-256 `9f7edb9f4b668059b7517afc0cd872a65ea9014772862d9110347331e25b63c4`; optional for Java-only consumers; carried forward, not loaded in this artifact's game tests |
| HEI reload | Repaired 4.36.1; SHA-256 `af38fd9a883f629a4be16a3eac14b95ec5d9b3bb91802b994b8cc7ae19361d6d`; carried forward, not loaded in this artifact's game tests |
| Client support | Fugue 0.25.5 and Scalar Legacy 1.0.1 |

Unpatched HEI 4.36.1 can stall during asynchronous Groovy reload. Use the exact repaired
dependency described in the [source and packaging instructions](../tools/dependency-patches/hei-async/README.md).
The repair retains upstream bytecode compatibility and is built separately from Reloaded.
Its distribution must accompany any release advertising asynchronous HEI reload support.

## Validation coverage

| Area | Result | Coverage |
| --- | --- | --- |
| Build and artifact | Pass | The full JUnit suite, formatting, definition boundaries, mixin mappings, publication metadata and reobfuscation on Java 26; the 16 unit tests of the game-test tools; publication rules (Java 26 production JAR, agreeing versions). |
| Registration and recipe lifecycle | Pass (unit tests) | Unit tests in the JUnit suite above cover native and Groovy registration and recipe mutation. The earlier in-game matrix was not rerun for this artifact. |
| Persistence | Pass | `server` game test, 23 of 23 checks: on a dedicated server, six machines placed by command keep their identity across a save and restart, a named machine keeps its name across a second save and reload, and none of the three server runs logs an error. Unit tests cover saved-chunk upgrades from data version 3. |
| Upgrade from `main` | Pass | `upgrade` game test, 18 of 18 checks: a world saved by `main` (`b8429f7ea`) loads under a Turkish locale. `main` saves in the default locale (it cannot start under a Turkish one), and the test then writes into that save a machine id spelled with a dotless i and the id of a removed mod. The id with a dotless i gets its name back, a machine of a removed mod keeps its block, every chunk upgrades without an exception, and neither server logs an error. |
| Gameplay and UI | Pass | `client` game test, 18 of 18 checks: a client joins a dedicated server and opens the ModularUI screens of an electric machine, a steam machine, a super chest, the crafting station and a multiblock controller. At night, the creative chest's emissive top measured a 95th-percentile luma of 201 against 27 for a plain hull (required margin 40). |
| Networking | Pass | `clients` game test, 16 of 16 checks: two separate client JVMs on one dedicated server; one leaves and joins again, and both keep opening machine screens. |
| Authoring capabilities | Carried forward | The [migration guide](ct-migration.md) maps CT responsibilities to native Java/Groovy APIs. |
| Performance and cache | Not rerun | The November 6 measurements below are of an earlier artifact and are not evidence for this one. |
| Delivery | Pending | The GitHub release of these bytes and OrthLib 0.5.0's publication wait for approval. |

This is representative coverage, not exhaustive testing of every machine, optional integration,
screen or script. Test providers are separate artifacts and are excluded from the mod JAR.

## How to rerun

The game tests are drivers of the `check` launch in `project.toml` (`tools/game_test.py`). Workbench runs
them under its GPU lease on copies of the instance, and each keeps its logs, screenshots and a results file in
its session folder:

```
wb play gtceur:check --driver server
wb play gtceur:check --driver client --desktop hidden
wb play gtceur:check --driver clients --desktop hidden
wb play gtceur:check --driver upgrade
```

The server and upgrade tests open no client, so they run without a hidden desktop. The upgrade needs `main`'s
mod JAR in the Store by the SHA-256 the driver names; `project.toml` says how it is built. The drivers' own
logic is unit tested as the `tools` gate check (`python -B -m unittest discover -s tools -p test_*.py`).

## Known limits

- A machine of a mod that is no longer installed keeps its chunk loadable, but its data is dropped when the chunk
  loads: the block stays, and the machine is empty if the mod returns.
- The emissive check measures brightness with no renderer providing OrthLib's render interface, where emissive
  textures are drawn full-bright; bloom is not covered.
- Network tests use separate JVMs over loopback. WAN conditions, online authentication and large-server load are
  outside this coverage.
- UI coverage opens screens and takes rendered screenshots. Manual playtesting remains separate.
- GroovyScript 1.5.0 supports startup authoring and integrated-server reload. Dedicated-server script hot reload
  is unsupported; structural content changes require restart.
- Prepared recipe groups are transactional. Whole scripts and arbitrary external side effects are not; a later
  script error can leave earlier successful edits active.
- For script-file edits, use `GroovyFile.setText(String)`. The 1.5.0 two-argument overload did not provide the
  expected text/encoding behavior in the tested runtime.
- Use CleanroomGradle for addon development. Maven POMs cannot represent the deobfuscation attributes retained
  by Gradle module metadata; plain Maven and older Gradle are unqualified.

## Earlier performance and cache measurements

These were taken on November 6, 2026 for an earlier artifact and are kept for reference only.

Recipe construction, shared-input lookup and removal/re-registration were compared at 1, 1,000
and 10,000 entries using independent processes with matched runtime, heap and GC settings.
Acceptance used a predeclared 20% process-median tolerance. Eleven of twelve cases passed the
longer measurement directly. The one-entry hit exceeded that tolerance while still warming up;
a separate run with stable, longer warmup measured +1.7% median time and +9.0% allocation.

Cache checks covered cold/warm launches, same- and older-timestamp edits, helper and dependency
changes, and corrupt compiled files. Warm runs avoided script compilation, but total measured
startup time did not improve. These results do not establish an FPS/TPS gain, lower retained heap,
or a Java 8 versus Java 26 speedup. Script allocation was not measured.

## Supersymmetry compatibility

Supersymmetry 0.2.0.1-patch2 is not currently a supported replacement target. Original addon
binaries reference removed CraftTweaker APIs. With selected addon and script ports, a dedicated
server created, ticked and saved a fresh RTG world on an earlier artifact. The client still requires a
SussyPatches preview-renderer port, and recipe-removal/content-registration diagnostics remain unresolved.
Client gameplay and existing-save migration therefore remain unqualified for this pack.
