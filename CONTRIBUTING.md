# Contributing to GTCEu: Reloaded

Pull requests are welcome. The organization's
[contributing guide](https://github.com/orthrus-research/.github/blob/main/CONTRIBUTING.md),
[code of conduct](https://github.com/orthrus-research/.github/blob/main/CODE_OF_CONDUCT.md) and
[organization policies](https://github.com/orthrus-research/.github) apply. This page adds
what is specific to GTCEu: Reloaded. Report GTCEu: Reloaded problems here, not to upstream GTCEu.

## Compatibility is a contract

- Release requirements cover Reloaded's documented APIs and pack capabilities. Compatibility with
  upstream GTCEu addons and existing packs must be documented and tested separately;
  see [release acceptance](docs/release-readiness.md).

- The `gregtech` mod ID and the `gregtech` packages stay as they are.
- The redesign keeps a compatibility promise of its own, one rule for each layer (see
  [Compatibility](README.md#compatibility)):
  - Worlds: the redesigned GTCEu: Reloaded refuses to load worlds from 2.8 or the 3.0 alpha.
    Minecraft loads a world and drops registry entries it cannot find, so the refusal is an
    explicit check: a world carries a GTCEu: Reloaded data-format marker, and a world whose marker
    is old or missing stops with a clear message. There is no world converter.
  - Item and block IDs: free to change in the redesign. A rename table (old ID to new ID, merged
    or removed) is published for pack authors. From the first redesign release the new IDs are
    locked again, with fresh golden ID lists.
  - Scripts: old scripts do not carry over, GroovyScript scripts and 3.0 typed definitions alike.
    A script checker ships with the mod; it uses the rename table to flag old IDs, and amounts
    that are bare numbers or in millibuckets, with suggested replacements. The new script surface
    is locked from the first redesign release.
  - Addon API: open to change through the redesign's alphas and betas, and marked experimental in
    code. From the first stable redesign release it follows semantic versioning: breaking changes
    only in a major version, and anything removed is deprecated for one minor release first. The
    unit display API falls under this contract.
  - Configuration keys: free to change in the redesign. Old configuration files are not read.
  - Network: client and server must run the same GTCEu: Reloaded version. There is no network
    compatibility across versions.
- Until the redesign, the golden ID lists in `src/test/resources/gregtech/golden` guard the 3.0
  alpha's saved identities.
- The 3.0 line replaces CT-specific APIs with typed Java and Groovy APIs. Document
  intentional API changes and migration paths, and test the functionality of affected integrations.
  Do not retain a legacy adapter solely to preserve the old API.
- A feature that changes existing behavior is opt-in or defaults off unless its document says
  otherwise, and its document states where its guarantees end.
- Upstream authorship, copyright headers and license notices stay intact. Material adapted from
  another project names its source and license in [NOTICE.md](NOTICE.md).
- Code and tests target Java 26 through CleanroomGradle. Do not introduce a Java 8 compatibility lane.
  The mixin configurations stay at `JAVA_25`, the highest compatibility level CleanMix 0.9.0 defines.

## Checks

Build with the tests and the formatting check (JDK 26):

```sh
./gradlew test build spotlessCheck
```

The standard `test` task includes authoring lifecycle regressions for Java and both Groovy modes,
recipe replacement/disable/re-enable, and restoration ordering.

CI runs the gate's checks in [project.toml](project.toml), `format` (`spotlessCheck`) and `build`, in Workbench
on the set's Gradle and JDK. `wb check` in a worktree runs them from a clean clone (the uncommitted working tree
included), and the pre-push hook refuses a push whose tree has not passed them. This project's set-named branch
moves only by landing (`wb land`), which records its commit and the SHA-256 of its JARs in the Set.

On a pull request into `main` the same jobs run as the `wb/gate` check. It waits until an
organization owner or a member of the research team authorises the pull request's current commit,
by commenting `/wb check <commit>` with the commit's full id; the check says which line to post.
The jobs then run in a throwaway sandbox by `main`'s own `actions.toml`, so a pull request cannot
change what it is judged by. A new push needs a new comment naming the new commit.

`./gradlew spotlessApply` applies the formatting. Follow [CODESTYLE.md](CODESTYLE.md) and
`.editorconfig`. A change to machines, pipes, recipes or saves also needs a check in a game that exercises it,
such as a pack built with the JAR or a Workbench session (`wb play gtceur:check`); say in the pull request what
was run.

## Commits and documentation

- One reviewed change per commit. The message says what changed and why.
- Describe a change in the document that owns its area (`docs/`), and add a line to
  [CHANGELOG.md](CHANGELOG.md) when it changes what players or addons see.
- Run output and evidence stay out of the repository. Local tooling configuration stays
  local (see `.gitignore`).
