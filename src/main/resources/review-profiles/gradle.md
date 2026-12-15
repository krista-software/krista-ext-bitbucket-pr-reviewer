### Gradle (Groovy) checklist

- **Dependency scope mistakes** — a compile-time-only library on `implementation` when it should be
  `compileOnly`; a test library on `implementation`; `api` used where `implementation` would do,
  leaking the dependency onto every consumer's compile classpath; a runtime driver missing from
  `runtimeOnly`.
- **Unpinned or dynamic versions** — `1.+`, `latest.release`, `[1.0,2.0)`, or a version omitted
  entirely where no platform/BOM supplies one. Builds that resolve differently on different days are
  not reproducible.
- **Duplicated or conflicting dependencies** — the same coordinates declared twice; two versions of
  the same artifact pulled in deliberately; a paired set (annotation processor and its API, an SDK
  and its UI configuration) whose versions have drifted apart.
- **Plugin and toolchain drift** — a `sourceCompatibility` that disagrees with the toolchain or with
  the rest of the repository.
- **Secrets in the build file** — a credential, token, or upload password written as a literal rather
  than read from a property or the environment.
