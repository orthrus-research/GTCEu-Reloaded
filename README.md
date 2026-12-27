<p align="center"><img src=".github/assets/banner.svg" alt="GTCEu: Reloaded by Orthrus Research" width="100%"></p>

<p align="center">
<a href="#status"><img alt="Status: in development" src="https://img.shields.io/badge/status-in%20development-000000?style=flat-square&labelColor=000000"></a>
<a href="LICENSE"><img alt="License: LGPL-3.0" src="https://img.shields.io/badge/license-LGPL--3.0-000000?style=flat-square&labelColor=000000"></a>
<a href="https://discord.gg/qCVqhXtSzR"><img alt="Discord" src="https://img.shields.io/badge/discord-join-000000?style=flat-square&labelColor=000000"></a>
</p>

GTCEu: Reloaded is a continuation of [GregTech CE Unofficial](https://github.com/GregTechCEu/GregTech)
(GTCEu) for Minecraft 1.12.2, developed by Orthrus Research. It keeps GTCEu's machines, materials
and progression, and brings selected features from GregTech CEu: Modern and GregTech: New Horizons to
1.12.2. A redesign is planned for a later release: it will not load older worlds or carry older
scripts over, and [Compatibility](#compatibility) states what it will promise instead. The 3.0
alphas do not include it.

GTCEu: Reloaded is not an official GregTechCEu release and implies no endorsement by its
maintainers.

## Status

In development: the 3.0 alpha line targets Java 26 and Cleanroom 0.7.14-alpha.
It replaces CraftTweaker integration with shared typed Java definitions and GroovyScript 1.5.0
authoring. This is a breaking API/toolchain migration; existing packs and addons require review.
In the 3.0 alphas, saved content keeps its registry identities when declarations preserve their
original IDs. Only the later redesign will refuse 3.0 alpha worlds ([Compatibility](#compatibility)).
See [the migration guide](docs/ct-migration.md), [typed definitions](docs/typed-definitions.md)
and [cache behavior](docs/groovy-cache.md). The latest published pre-release is
[3.0.0-reloaded.1-alpha.3](https://github.com/orthrus-research/GTCEu-Reloaded/releases).

## Changes from GTCEu

The fork began at upstream commit `52c04cd7b`, after GTCEu 2.8.10. In summary:

- Machine and recipe screens from CEu Modern: recipe-local JEI overclock estimates, observed recipe
  failure reasons, live maintenance faults, contextual tool hints, optional tank fluid badges,
  validated multiblock preview editing and a configuration memory card
  ([docs/modern-backports.md](docs/modern-backports.md)).
- Applied Energistics: ME stocking minimums, refresh controls and a preference for abundant
  resources; ME processing pattern buffers with linked proxies
  ([docs/ae-processing-buffers.md](docs/ae-processing-buffers.md)).
- Multiblocks: combined item and fluid hatches, opt-in paint groups and private input views,
  output filtering that holds completed products until they fit, and combined item and fluid
  filters.
- Recipes: immutable recipe conditions with processing holds
  ([docs/recipe-conditions.md](docs/recipe-conditions.md)), composable startup recipe modifiers
  ([docs/recipe-modifiers.md](docs/recipe-modifiers.md)), and alternatives tried without consuming
  rejected inputs.
- Pipes: cables, item pipes, laser pipes and optical pipes route over pipe graphs made of the
  loaded pipes, with least-cost routes, repaired transport accounting and state kept independent
  across copies and dimensions ([docs/pipenet-compatibility.md](docs/pipenet-compatibility.md)).
- Fewer idle costs: skipped idle recipe callbacks, auto-output probes and unchanged energy
  notifications, and lighter pipe chunk accounting.

## For players and pack makers

GTCEu: Reloaded replaces GTCEu: install one or the other, never both. It keeps the `gregtech` mod
ID. The 3.0 alpha keeps GTCEu's saved registry identities, changes the authoring API and runtime
requirements, and is not a drop-in upgrade for every GTCEu addon or pack: preserve original content
IDs, migrate scripts, rebuild affected addons and test a copied world before adopting it. The
redesign that follows in a later release will refuse 2.8 and 3.0 alpha worlds; see
[Compatibility](#compatibility).

Three-dimensional machine models are off by default. A player turns them on with the client setting
`enableThreeDimensionalMachines`; multiblock models also need the machine setting
`enableMultiblockModels` on the server or world.

| Component | Version | Notes |
| --- | --- | --- |
| Minecraft | 1.12.2 | |
| Cleanroom | 0.7.14-alpha | Required from 3.0 |
| Java | 26 | Required; qualified on Temurin 26.0.2.1 |
| CodeChickenLib | 3.3.10 | Required; build and runtime use the same pinned release |
| ModularUI | 3.1.6 | Required |
| OrthLib | 0.7.1 or later | Required; emissive textures and bloom reach renderers through its render interface ([docs/emissive-rendering.md](docs/emissive-rendering.md)) |
| CleanMix | Supplied by Cleanroom | No separate MixinBooter installation |
| Cubature | | Optional: cubic worlds |
| Applied Energistics 2 Unofficial Extended Life | Built against 0.56.4 | Optional: ME parts and pattern buffers |
| HEI, The One Probe, HWYLA, GroovyScript, Forestry | | Optional integrations; pack configuration uses native Java and Groovy |

Groovy authoring is qualified with GroovyScript 1.5.0. HEI reload requires the exact repaired
4.36.1 artifact described in [release acceptance](docs/release-readiness.md); upstream 4.36.1
still has the asynchronous completion stall. The reproducible dependency repair is retained in
[tools/dependency-patches/hei-async](tools/dependency-patches/hei-async/README.md).

## For addon and mod developers

The public API is `gregtech.api`. The 3.0 line uses typed Java definitions and a thin
Groovy frontend. CT-specific APIs are removed; see [the migration guide](docs/ct-migration.md)
for replacements and intentional source changes. Existing recipe
conditions, recipe modifier providers and the pipe extension points are described in their
documents. [docs/pipenet-compatibility.md](docs/pipenet-compatibility.md) states what pipe
networks guarantee to their neighbours, what changed from the pipe nets and which classes were
removed, and [docs/helper-library-map.md](docs/helper-library-map.md) maps the pipe helpers and
their owners. Through the redesign's alphas and betas the API may change and is marked experimental;
from the first stable redesign release it follows semantic versioning ([Compatibility](#compatibility)).

## Compatibility

This section states what the redesign, a later release, will promise. None of it applies to the 3.0 alphas: they have no
check that refuses a world, they keep the saved registry identities, and they read existing configuration files. The
redesign will not carry worlds, scripts or configuration files over from earlier versions. Its promise, one rule for
each layer:

| Layer | Promise |
| --- | --- |
| Worlds | Worlds from 2.8 or the 3.0 alphas will be refused. A world will carry a GTCEu: Reloaded data-format marker, and a world whose marker is old or missing will stop with a clear message instead of loading with content dropped. There will be no world converter. |
| Item and block IDs | Free to change in the redesign. A rename table will give each old ID its new ID, or mark it merged or removed. From the first redesign release the new IDs will be locked again. |
| Scripts | GroovyScript scripts and 3.0 typed definitions written for earlier versions will not carry over. A script checker will use the rename table to flag old IDs, and amounts that are bare numbers or in millibuckets, and suggest replacements. The new script surface will be locked from the first redesign release. |
| Addon API | Open to change through the redesign's alphas and betas, and marked experimental in code. From the first stable redesign release it will follow semantic versioning: breaking changes only in a major version, and anything removed is deprecated for one minor release first. The unit display API will fall under this contract. |
| Configuration keys | Free to change in the redesign, which will not read old configuration files. |
| Network | Client and server must run the same GTCEu: Reloaded version. There is no network compatibility across versions. This already holds for the 3.0 alphas. |

Minecraft loads a world and drops registry entries it cannot find, so the redesign will refuse old worlds with an
explicit check. The rename table will be published for pack authors, the script checker will ship with the redesign,
and the IDs locked at its first release will come with fresh golden ID lists.

Rules that keep this promise, and hold for the 3.0 alphas too:

- Release requirements cover Reloaded's documented APIs and pack capabilities. Compatibility with
  upstream GTCEu addons and existing packs must be documented and tested separately;
  see [release acceptance](docs/release-readiness.md).
- The `gregtech` mod ID and the `gregtech` packages stay as they are.
- Until the redesign, the golden ID lists in `src/test/resources/gregtech/golden` guard the 3.0
  alpha's saved identities.
- The 3.0 line replaces CT-specific APIs with typed Java and Groovy APIs. Document
  intentional API changes and migration paths, and test the functionality of affected integrations.
  Do not retain a legacy adapter solely to preserve the old API.
- A feature that changes existing behavior is opt-in or defaults off unless its document says
  otherwise, and its document states where its guarantees end.

## Building from source

The 3.0 build requires JDK 26 and uses CleanroomGradle. Product code and tests target
Java 26; Java 8 and the standalone Forge development runtime are no longer supported.
See [release validation](docs/pre-delivery-qualification.md) for the artifact and runtime tested for
alpha.1.

```sh
git clone https://github.com/orthrus-research/GTCEu-Reloaded.git
cd GTCEu-Reloaded
./gradlew build
```

The build reads the set, [orthrus-set](https://github.com/orthrus-research/orthrus-set), the shared build settings of
Orthrus Research's mods: `set.pin` names the revision this repository builds against, and `settings.gradle` clones it
once into the Gradle user home. The set names the platform (the JDK, Cleanroom, CleanroomGradle), the OrthLib files
this mod compiles against and the ModularUI and CodeChickenLib releases, each by SHA-256. OrthLib's files come from
https://maven.orthrus.cc/store/ and are kept only at those hashes. In a Workbench worktree the folder's `.set` comes
first.

To build against a local clone of the set instead, pass `-Pset.dir=<its folder>`. To build against your own OrthLib
build, pass `-Pset.with.orthlib=<its folder>`; a build made that way is a development build, whose bytes are not
checked against the set.

The build writes the mod JAR to `build/libs`. [Checks](#checks) lists the checks a
change must pass.
`check` also writes `build/reports/runtime-baseline.json`, verifying the Java target and the
ModularUI development/production artifact pair and CodeChickenLib release used for native qualification.

### Checks

Code and tests target Java 26 through CleanroomGradle. Do not introduce a Java 8 compatibility lane.
The mixin configurations stay at `JAVA_25`, the highest compatibility level CleanMix 0.9.0 defines.

Build with the tests and the formatting check (JDK 26):

```sh
./gradlew test build spotlessCheck
```

The standard `test` task includes authoring lifecycle regressions for Java and both Groovy modes,
recipe replacement/disable/re-enable, and restoration ordering.

`./gradlew kernelTest`, which `build` runs too, tests the arithmetic in `src/kernel` without the game. The expected
results in `src/kernelTest/resources/gregtech/laws` come from rules that are proved outside this repository; the code
calls them laws. `tools/laws.py sync` copies the results here. Do not edit them by hand: the gate's `tools` check
refuses a changed copy.

`main` takes a change that passes the checks in the `gate` list of [project.toml](project.toml):

| Check | Command |
| --- | --- |
| `format` | `./gradlew spotlessCheck` |
| `build` | `./gradlew build` |
| `tools` | `python3 -B -m unittest discover -s tools -p 'test_*.py'` |

[.github/workflows/ci.yml](.github/workflows/ci.yml) runs `spotlessCheck` and `build` on Linux and Windows with JDK 26
when someone starts it. It does not run `tools`.

`./gradlew spotlessApply` applies the formatting. Follow [CODESTYLE.md](CODESTYLE.md) and
`.editorconfig`. A change to machines, pipes, recipes or saves also needs a check in a game that exercises it,
such as a pack built with the JAR or a Workbench session (`wb play gtceur:check`); say in the pull request what
was run.

## Documentation

| Document | Contents |
| --- | --- |
| [docs/ct-migration.md](docs/ct-migration.md) | Migrating CraftTweaker scripts and addon APIs |
| [docs/typed-definitions.md](docs/typed-definitions.md) | Java and Groovy recipe/content definitions |
| [docs/groovy-cache.md](docs/groovy-cache.md) | Script cache validity and restart requirements |
| [docs/pre-delivery-qualification.md](docs/pre-delivery-qualification.md) | Tested runtime, validation scope and known limitations |
| [docs/modern-backports.md](docs/modern-backports.md) | Features adapted from CEu Modern |
| [docs/emissive-rendering.md](docs/emissive-rendering.md) | Emissive textures, bloom kinds and emissive contributions through OrthLib's render interface |
| [docs/ae-processing-buffers.md](docs/ae-processing-buffers.md) | ME processing pattern buffers and proxies |
| [docs/recipe-conditions.md](docs/recipe-conditions.md) | Recipe conditions and processing holds |
| [docs/recipe-modifiers.md](docs/recipe-modifiers.md) | The startup recipe modifier API |
| [docs/pipenet-compatibility.md](docs/pipenet-compatibility.md) | Pipe networks: what holds and what changed |
| [docs/helper-library-map.md](docs/helper-library-map.md) | Pipe helpers and ownership |
| [CHANGELOG.md](CHANGELOG.md) | Changes since the fork |
| [NOTICE.md](NOTICE.md) | License, credited works and permissions |

- One reviewed change per commit. The message says what changed and why.
- Describe a change in the document that owns its area (`docs/`), and add a line to
  [CHANGELOG.md](CHANGELOG.md) when it changes what players or addons see.
- Run output and evidence stay out of the repository. Local tooling configuration stays
  local (see `.gitignore`).

## Community

Questions and discussion: [Discord](https://discord.gg/qCVqhXtSzR). Bugs and requests for GTCEu:
Reloaded: this repository's issues, not upstream's. Security and private matters:
admin@orthrus.cc. Pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md). More about
GTCEu: Reloaded: [orthrus.cc/projects/gtceu-reloaded](https://orthrus.cc/projects/gtceu-reloaded).

## License

GTCEu: Reloaded keeps GTCEu's terms: [LGPL-3.0](LICENSE). Original authorship and copyright
headers are intact. [NOTICE.md](NOTICE.md) credits the textures and code adapted from other
projects and records the permissions behind the GregTech name and assets.

Upstream authorship, copyright headers and license notices stay intact. Material adapted from
another project names its source and license in [NOTICE.md](NOTICE.md).

## Upstream

GregTech CE Unofficial is an indirect descendant and total rewrite of GregTech, created with
GregoriusT's knowledge and permission but neither created nor maintained by him. It is the work of
the GregTechCEu team and its contributors, and GTCEu: Reloaded builds on all of it. The upstream
project, its downloads and its community are theirs:

- [GregTechCEu/GregTech](https://github.com/GregTechCEu/GregTech)
- [GTCEu on CurseForge](https://www.curseforge.com/minecraft/mc-mods/gregtech-ce-unofficial) and
  [Modrinth](https://modrinth.com/mod/gregtech-ce-unofficial)
- The [GregTech CEu Discord](https://discord.gg/bWSWuYvURP)

"Community Edition" stays part of the name: the permission to use the GregTech name requires it,
and it marks the ideas and the work as the community's. The repository keeps upstream's full
history, so every upstream author is credited in its commits.

The upstream logo is not used for GTCEu: Reloaded.

---

<sub>GTCEu: Reloaded is an [Orthrus Research](https://orthrus.cc) project ·
[All projects](https://orthrus.cc/projects) · [Texts](https://orthrus.cc/texts) ·
[Discord](https://discord.gg/qCVqhXtSzR)</sub>
