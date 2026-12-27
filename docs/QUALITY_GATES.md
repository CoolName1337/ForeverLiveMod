# Quality gates
Before declaring a slice verified:
1. Acceptance criteria mapped to actual tests or reproducible manual checks.
2. Baseline and final build/test commands recorded; use repository wrapper and actual CI configuration. Typical Gradle checks: ./gradlew test build (Windows gradlew.bat); verify tasks exist.
3. New behavior covered by regression tests, including failure paths and deterministic seeds where applicable. Do not weaken tests to pass.
4. Review diff for thread ownership, persistence/migration, cancellation, resource bounds, secrets and unintended changes.
5. Integration/game tests for Minecraft-facing changes; if unavailable, mark gameplay unverified and provide exact steps.
6. Performance-sensitive changes measured against comparable baseline; unexplained regressions block verified status.
7. Successful build artifact path recorded only if actually produced; include version and commit.
8. Update backlog, progress and relevant docs; commit coherent checkpoint.
A blocked check is not a pass. Existing failures must be distinguished from new regressions. Do not merge automatically.
