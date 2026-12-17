# Contributing to mule-to-spring-recipes

## Development

This project requires Java 17 or newer and uses the Maven Wrapper (`./mvnw`).

### Commands

| Task | Command |
| :--- | :--- |
| Compile | `./mvnw clean compile` |
| Run all tests | `./mvnw clean test` |
| Build and install locally | `./mvnw clean install` |
| Verify release artifacts (sources + Javadoc) | `./mvnw -Partifact-registry -Dartifact-registry.project=dashaun-dev clean verify` |

## Commits and Pull Requests

- Sign commits with a verified signature.
- Use concise, imperative commit subjects.
- Keep history linear.
- Confirm that your contribution is compatible with the [Apache License 2.0](LICENSE).

## Releasing

Releases are published to a public Maven repository in Google Cloud Artifact Registry (`https://us-central1-maven.pkg.dev/dashaun-dev/maven-public`). Maintainers publish with the `artifact-registry` profile, which enforces `-Dartifact-registry.project`, attaches source and Javadoc jars, and authenticates with `gcloud` application-default credentials:

1. Set the release version on `main`:

   ```bash
   ./mvnw versions:set -DnewVersion=0.1.0 -DgenerateBackupPoms=false
   ```

   Commit and push the version bump.

2. From that commit on `main`, publish:

   ```bash
   gcloud auth application-default login
   ./mvnw -Partifact-registry -Dartifact-registry.project=dashaun-dev clean deploy
   ```

   The profile defaults to the `maven-public` repository in `us-central1`; override them with `-Dartifact-registry.repository` and `-Dartifact-registry.location`.

3. Create a signed tag on the deployed commit, push the tag, and create the GitHub release:

   ```bash
   git tag -s v0.1.0 -m "Release v0.1.0"
   git push origin v0.1.0
   gh release create v0.1.0 --verify-tag --title "0.1.0" --generate-notes
   ```

4. Move `main` to the next snapshot version:

   ```bash
   ./mvnw versions:set -DnewVersion=0.2.0-SNAPSHOT -DgenerateBackupPoms=false
   ```

   Commit and push to `main`.
