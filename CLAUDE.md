# GMetrics

Calculates and reports size and complexity metrics for Groovy source code. Written entirely in Groovy (no Java sources). Published as `org.gmetrics:GMetrics`.

## Build and test

- `./gradlew build` runs everything, including all three test runs below. This is what CI runs.
- `./gradlew test` runs the tests with Groovy 4 on Java 8. `./gradlew testGroovy5` and `./gradlew testGroovy6` run the same compiled tests with Groovy 5 and Groovy 6 on Java 17.
- The Gradle build cache can return test results without running anything. Use `--rerun-tasks` to force a real run.
- `RunCodeNarcAgainstSourceCodeTest` runs CodeNarc over `src/main` and `src/test` and fails on any violation. Rules are in `src/test/resources/codenarc/CodeNarcRuleSet.txt`.
- Tests use JUnit 5 (Jupiter). Some write report files to the project root, which are gitignored.

## Java and Groovy versions

- Java 8 runtime support is deliberate: the toolchain is Java 8, and `test` runs on Java 8. Do not raise it or add dependencies that need Java 11+ (for example JUnit 6) without asking. Building on 17 with Java 8 bytecode is not a substitute, because Groovy does not catch calls to newer JDK APIs at compile time.
- Code compiles against Groovy 4 (version in `build.gradle`). The Groovy 5 and 6 test versions are in `additionalGroovyVersions` in `build.gradle`; adding an entry there adds a `testGroovyN` task (and needs a matching CI step).
- CodeNarc (test only) must be a `-groovy-4.0` build: the plain CodeNarc 3.x jars are compiled for Groovy 3 and fail on Groovy 6. CodeNarc 4.x needs Java 11.
- Some AST handling is limited by compiling against Groovy 4. When the base Groovy version is raised, resolve these:
  - #35: Groovy 6 has a `SwitchExpression` AST node that the visitors cannot override `visitSwitchExpression()` for, so `AbcAstVisitor` does not count the `default` of a switch expression on Groovy 6+. Once building against Groovy 6+, override it there (see the comment on `visitSwitch()`), and remove the limitation note in `docs/metrics/AbcMetric.md` and the version-dependent expectation in `AbcMetric_MethodTest`.
- Gradle 9 itself needs Java 17+. In IntelliJ, set the Gradle JVM to 17+; with Java 8 the sync fails and running tests reports "No junit.jar".

## Conventions

- Commit messages start with the GitHub issue number: `#33: Short description.` Commits go directly to `master`.
- Add user-visible and build changes to `CHANGELOG.md` under the current version, using its existing section headings (BREAKING CHANGES, NEW FEATURES, FIXES AND ENHANCEMENTS, INFRASTRUCTURE AND TESTS, ...).
- The release version is in both `build.gradle` and `src/main/resources/gmetrics-version.txt`.
- `docs/` is the GitHub Pages site (Jekyll). CI checks it for broken links.

## Publishing

Publishing uses the `com.vanniktech.maven.publish` plugin to the Maven Central Portal. Credentials and signing keys are in `~/.gradle/gradle.properties` (never print that file).

- **Snapshot:** temporarily set the version to the next `X.Y.Z-SNAPSHOT` in both `build.gradle` and `gmetrics-version.txt`, run `./gradlew publishToMavenCentral --no-configuration-cache`, then revert both files with `git checkout`. Don't commit the change. Check it at `https://central.sonatype.com/repository/maven-snapshots/org/gmetrics/GMetrics/X.Y.Z-SNAPSHOT/maven-metadata.xml`.
- **Release:** the user commits the version change first ("Prepare for release X.Y.Z"), along with the CHANGELOG date and `docs/reports`. Check the tree is clean and pushed, and that the version is not already on Central. Run `./gradlew build --rerun-tasks`, then `./gradlew publishAndReleaseToMavenCentral --no-configuration-cache`. This cannot be undone. Check it at `https://repo1.maven.org/maven2/org/gmetrics/GMetrics/X.Y.Z/GMetrics-X.Y.Z.pom`.
- **After a release, ask before each of these steps:**
  1. **Tag:** create the tag `vX.Y.Z` on the release commit and push it with `git tag vX.Y.Z <sha> && git push origin vX.Y.Z`. Existing tags are lightweight, not annotated.
  2. **GitHub release:** run `gh release create vX.Y.Z build/libs/gmetrics-X.Y.Z.jar --verify-tag --title vX.Y.Z --latest --notes "See the Release Notes:
https://github.com/dx42/gmetrics/blob/master/CHANGELOG.md"`. These notes match earlier releases. First check that the jar's sha1 matches Central's `GMetrics-X.Y.Z.jar.sha1`.

## CI

`.github/workflows/build-with-gradle.yml` sets up JDK 8 and 17 and runs Groovy 4, 5 and 6 as separate steps. It uses `gradle/actions` v5; v6 requires accepting Gradle's proprietary Terms of Use, so don't upgrade it without asking.
