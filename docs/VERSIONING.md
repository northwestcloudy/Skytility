# Version and artifact naming

Skytility separates the core mod version, Minecraft target, release channel, and Alpha iteration. Every artifact handoff must state and verify both the channel and complete version string.

## Channel selection

- Use Beta or Release only when the user explicitly requests that channel for the current output.
- If neither Beta nor Release is explicitly requested, the output is Alpha. Do not inherit the previous task's channel.
- Alpha is unpublished and delivers Minecraft 26.3 only by default. Only an explicitly requested Beta or Release is delivered for both Minecraft 26.2 and 26.3.
- Every new Alpha artifact handoff increments `alpha_iteration` exactly once before building. Never reuse the previous handoff's Alpha number, even when the new output is only a corrected rebuild.
- Beta is a public test channel but is not a stable-update candidate. Release is the stable channel tracked by the in-game updater.

Release **0.3.14** targets Minecraft 26.2 and 26.3 with update sequence **4**. Release 0.3.13 used sequence 3. The two targets share one release sequence.

## Alpha iteration reset

The Alpha counter belongs to the current core-version cycle; it is not a lifetime counter. Whenever the leading/core version iterates for the next Beta or Release cycle, Alpha restarts at `alpha1`, then advances to `alpha2`, `alpha3`, and so on until the next core-version iteration.

Project numbering examples supplied by the project owner:

- Beta update: `0.3.9` → `0.3.10`; the corresponding development cycle starts at `0.3.10-alpha1`.
- Release update: `0.3.9` → `0.4.9`; the corresponding development cycle starts at `0.4.9-alpha1`.

## Artifact format

- Alpha: `Skytility-<version>-alpha<iteration>+26.3.jar`.
- Beta: `Skytility-<version>+26.3-Beta.jar` or `Skytility-<version>+26.2-Beta.jar`.
- Release: `Skytility-<version>+26.2-Release.jar` and `Skytility-<version>+26.3-Release.jar`.
- Sources use the same version with `-sources` immediately before `.jar`.

## Build properties

`gradle.properties` is the single source of truth for the current output:

```properties
minecraft_version=26.3
release_channel=Release
archives_base_name=Skytility
mod_version=0.3.14
alpha_iteration=25
release_baseline_sequence=4
```

`release_channel` accepts only `Alpha`, `Beta`, or `Release`. `alpha_iteration` is required only by Alpha builds and is ignored in Beta and Release artifact names.

Fabric metadata uses version-comparison-friendly forms:

- Alpha: `<version>-alpha<iteration>+26.3`
- Beta: `<version>-beta+26.3` or `<version>-beta+26.2`
- Release: `<version>+26.2` and `<version>+26.3`

The Gradle build constructs both the artifact name and metadata version from these properties. Do not rename a built JAR manually.

## Compatibility after the rename

- Keep the Fabric ID, resource namespace and `config/qcloudy_addition.json`. If this file is absent, the loader still checks `config/autumecloudyaddition.json`. Install only one copy of the mod.
- Keep historical filenames through 0.3.13. Skytility continues the same version and stable release sequence.
- For both Release targets together, `tools/build_all_versions.sh` invokes `tools/prepare_release_updates.py` to stage compatibility files and a draft manifest locally. Follow the [publication checklist](PUBLISHING_CHECKLIST.md) before publishing.
