# Publication artifact audit

`verify-release-artifacts.py` uses Python 3.8+ and its standard library. Run it
after publishing all nine modules to a local Maven staging repository, then run
it again against JitPack after the tagged build completes:

```powershell
python tools/verify-release-artifacts.py `
  --version v1.4.0 --commit YOUR_FULL_GIT_COMMIT `
  --repository D:/Project/GdxUI/build/release-repository `
  --output build/release-1.3/local-audit

python tools/verify-release-artifacts.py `
  --version v1.4.0 --commit YOUR_FULL_GIT_COMMIT `
  --repository https://jitpack.io `
  --output build/release-1.3/jitpack-audit
```

The repository argument is the Maven repository root, before the group's path.
`--group` defaults to `com.github.Lzt841.GdxUI`. Use the actual Git SHA in place
of `YOUR_FULL_GIT_COMMIT`; the tool records that expected commit but does not
prove the tag-to-build relationship. Verify Git and JitPack build provenance
separately.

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
