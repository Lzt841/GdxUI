# Publication artifact audit

`verify-release-artifacts.py` uses Python 3.8+ and its standard library. Run it
after publishing all nine modules to a local Maven staging repository, then run
it against the distributed libraries ZIP and JitPack after the tagged build completes:

```powershell
python tools/verify-release-artifacts.py `
  --version v1.5.0 --commit YOUR_FULL_GIT_COMMIT `
  --repository D:/Project/GdxUI/build/release-repository `
  --output build/release-1.5.0/local-audit

python tools/verify-release-artifacts.py `
  --version v1.5.0 --commit YOUR_FULL_GIT_COMMIT `
  --repository https://jitpack.io `
  --output build/release-1.5.0/jitpack-audit
```

The repository argument is the Maven repository root, before the group's path.
`--group` defaults to `com.github.Lzt841.GdxUI`. Use the actual Git SHA in place
of `YOUR_FULL_GIT_COMMIT`; the tool records that expected commit but does not
prove the tag-to-build relationship. Verify Git and JitPack build provenance
separately.

Use the actual Python executable if Windows exposes only the Microsoft Store
`python.exe` alias. The tool needs Python 3.8+ and no third-party packages.

## Package and audit the libraries ZIP

After publishing all nine libraries with version `v1.5.0`, create the release
bundle from the Maven repository root with `package-release.ps1`:

```powershell
.\tools\package-release.ps1 -Version v1.5.0 `
  -Repository C:/Users/YOUR_USER/.m2/repository `
  -OutputDirectory build/release-1.5.0 `
  -ShowcaseJar lwjgl3/build/libs/GdxUI-1.5.0.jar

python tools/verify-release-artifacts.py `
  --version v1.5.0 --commit YOUR_FULL_GIT_COMMIT `
  --repository build/release-1.5.0/GdxUI-1.5.0-libraries.zip `
  --output build/release-1.5.0/zip-audit
```

`ShowcaseJar` is optional. When provided, it is copied to the release directory
as `GdxUI-1.5.0-showcase.jar` and included in `SHA256SUMS.txt`. This does not
replace the packaged showcase runtime checks. The script also writes
`libraries-manifest.json` with every Maven path, byte count and SHA-256.

The ZIP must contain exactly 45 files with the full paths preserved, for example:

```text
com/github/Lzt841/GdxUI/ui/v1.5.0/ui-v1.5.0.jar
com/github/Lzt841/GdxUI/ui/v1.5.0/ui-v1.5.0-sources.jar
com/github/Lzt841/GdxUI/ui/v1.5.0/ui-v1.5.0-javadoc.jar
com/github/Lzt841/GdxUI/ui/v1.5.0/ui-v1.5.0.pom
com/github/Lzt841/GdxUI/ui/v1.5.0/ui-v1.5.0.module
com/github/Lzt841/GdxUI/ui-android/v1.5.0/ui-android-v1.5.0.aar
```

Extracting this archive yields a Maven repository root. Passing an enumerated
list of individual files to `Compress-Archive` can flatten their directories;
the packaging script creates each ZIP entry using its Maven path explicitly
and verifies all 45 entries against the source bytes. It refuses to overwrite
existing final outputs. Use a fresh output directory for a repeated experiment.
The ZIP audit checks the exact Maven paths, duplicate entries, unsafe paths and
container CRC before applying the same artifact checks as a local or remote
repository. It never reconstructs missing paths from flattened filenames.

Each run copies or downloads all 45 expected main artifacts, source JARs,
Javadoc JARs, POMs and Gradle module metadata files. It checks coordinates,
internal dependency versions, packaging, ZIP CRCs, Android nested `classes.jar`,
documentation contents, all thirty added core API classes, the v1.3 Android
back-navigation classes, bundled fonts,
24 Emoji atlas pages and font/Emoji license notices. Gradle metadata's API and
runtime files must name the correct main artifact and match its size and hashes.

For `jitpack.io` only, two exact upstream metadata rewrites are recorded as
compatibility findings: the component rewritten to the root repository
coordinates, and documentation file names rewritten to the unclassified JAR name.
For Android modules this is `module-version.jar`, while the correct main
publication remains `module-version.aar`.
The latter is accepted only when the declared size and hashes match the actual
separately verified source/Javadoc JAR. Arbitrary metadata errors, incorrect
main variants and missing or incorrect POM/ZIP files fail the run. Consumers
still need the documented Maven POM metadata configuration for JitPack.

The process exits zero only when all required checks pass. `artifact-audit.json`
and the copied artifacts are written below `--output`. Report file paths are
relative; local repository paths and exception messages are omitted. Repository
URLs with credentials, query parameters or fragments are rejected. This audit
complements the independent release-consumer build; it does not compile code,
launch a showcase, or validate mobile devices.
