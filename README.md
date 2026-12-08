# nahuatl-shared

Kotlin Multiplatform contracts and validation shared by the Náhuatl collector and
the recording service. Targets: JVM 21, Android (minSdk 26) and iOS (arm64, simulator).
Published to GitHub Packages as `mx.edu.orizaba.nahuatlcorpus:nahuatl-shared`.

## Shared core API

- `jsonapi` provides JSON:API 1.1 documents and typed resources, the error catalog,
  HTTP failure classification, and `Outcome`. Use `JsonApiJson` for strict requests
  and derive a codec with `ignoreUnknownKeys = true` when reading forward-compatible responses.
- `api` models contribution, take, catalog, user, and session attributes. Contribution
  category and variant codes travel in JSON:API relationships. Dates use ISO-8601 UTC strings.
- `domain` validates drafts and IDs, defines the contribution lifecycle and take limits,
  and computes portable SHA-256 digests. Duplicate matching uses invariant lowercase,
  collapsed whitespace, and NFC for U+0000–024F and U+1E00–1EFF with U+0300–036F combining marks.
  Diacritics are retained. Regenerate the composition data with `python3 tools/generate-nfc-table.py`.
- `audio` reads mono PCM16 WAV at 44.1 or 48 kHz. The writer streams to a kotlinx-io sink and
  replaces the first 44 bytes through a caller-supplied random-access callback after flushing.
  The writer and parser leave caller-owned streams open. Header repair handles canonical
  writer output and recovers complete frames from interrupted captures.

## Checks

```sh
./gradlew :shared:jvmTest :shared:testAndroidHostTest apiCheck check
```

Run `./gradlew generateErrorCatalog` after changing `ErrorCode` and commit the updated
[error catalog](docs/error-catalog.json). Run `./gradlew apiDump` after changing public
signatures. The JSON contract fixtures live in `shared/src/commonTest/resources/fixtures/`.
