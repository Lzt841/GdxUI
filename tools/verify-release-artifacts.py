#!/usr/bin/env python3
"""Audit nine GdxUI publications from a Maven root or ZIP, using only the Python standard library."""
import argparse
import concurrent.futures
import datetime
import hashlib
import io
import json
import pathlib
import re
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

MODULES = ("ui", "ui-android", "ui-editor", "ui-freetype", "ui-ios", "ui-lwjgl3",
           "ui-markdown-commonmark", "ui-svg-android", "ui-svg-batik")
CLASSES = {
    "widget": "UiTagInput UiCheckboxGroup UiRadioGroup UiCard UiCollapse UiSearchField UiAvatarGroup "
              "UiStateView UiPasswordField UiVirtualList UiCommandPalette UiCascader UiMultiSelect "
              "UiVirtualGrid UiCalendar UiDateRangePicker",
    "layout": "UiBorderLayout UiGridLayout UiMasonryLayout UiAnchorLayout UiConstrainedBox UiDeckLayout "
              "UiResponsiveLayout UiUniformGrid UiButtonBar UiRadialLayout UiMultiSplitPane UiWeightedGrid "
              "UiDockLayout UiScaleBox",
}
RESOURCES = ["gdxui/fonts/" + name for name in (
    "Inter-OFL.txt", "JetBrainsMono-OFL.txt", "NotoSansSC-OFL.txt", "noto-sc-index.txt",
    "inter-regular.ttf", "inter-medium.ttf", "jetbrains-mono.ttf", "noto-sans-sc.ttf")]
RESOURCES += ["gdxui/fonts/" + name + extension for name in (
    "inter-regular", "inter-medium", "jetbrains-mono", *["noto-sc-" + str(i) for i in range(1, 10)])
    for extension in (".fnt", ".png")]
RESOURCES += ["gdxui/emoji/LICENSE.txt", "gdxui/emoji/CC-BY-4.0.txt", "gdxui/emoji/atlas/index.txt"]
RESOURCES += ["gdxui/emoji/atlas/emoji-%02d.png" % i for i in range(24)]
PLATFORM_APIS = {
    "ui": ["com/lzt841/gdxui/UiBackHandler.class"],
    "ui-android": ["com/lzt841/gdxui/android/UiAndroidBackHandler.class"],
}
NS = {"m": "http://maven.apache.org/POM/4.0.0"}


def utc_now():
    return datetime.datetime.now(datetime.timezone.utc).isoformat()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--commit", required=True, help="Expected Git commit; recorded, not inferred from artifacts")
    parser.add_argument("--repository", required=True, help="Maven repository root URL, directory or release ZIP")
    parser.add_argument("--output", required=True, type=pathlib.Path)
    parser.add_argument("--group", default="com.github.Lzt841.GdxUI")
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_][A-Za-z0-9_.-]*", args.version):
        parser.error("version must be a safe Maven path segment")
    if not re.fullmatch(r"[A-Fa-f0-9]{7,64}", args.commit):
        parser.error("commit must be a hexadecimal Git revision")
    if not re.fullmatch(r"[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)+", args.group):
        parser.error("group must be a dotted Maven group")
    parsed = urllib.parse.urlsplit(args.repository) if "://" in args.repository else None
    remote = parsed is not None and parsed.scheme in ("https", "http")
    if parsed and (parsed.username or parsed.password or parsed.query or parsed.fragment):
        parser.error("repository credentials, query parameters and fragments are not accepted")
    if parsed and not remote and (parsed.scheme != "file" or parsed.netloc not in ("", "localhost")):
        parser.error("repository must be an HTTP(S) Maven root or local directory")
    root = args.repository.rstrip("/") if remote else pathlib.Path(
        urllib.request.url2pathname(parsed.path) if parsed else args.repository).resolve()
    zipped = not remote and root.is_file() and zipfile.is_zipfile(root)
    if not remote and root.is_file() and not zipped:
        parser.error("local repository files must be Maven repository ZIP archives")
    is_jitpack = remote and parsed.hostname == "jitpack.io"
    args.output.mkdir(parents=True, exist_ok=True)
    checks, compatibility, records = [], [], []

    def check(ok, module, label, details=None):
        item = {"module": module, "check": label, "pass": bool(ok)}
        if details is not None:
            item["details"] = details
        checks.append(item)

    def load(job):
        module, kind, suffix = job
        filename = module + "-" + args.version + suffix
        relative = "/".join((args.group.replace(".", "/"), module, args.version, filename))
        target = args.output / "artifacts" / module / filename
        target.parent.mkdir(parents=True, exist_ok=True)
        record = {"module": module, "kind": kind, "file": "artifacts/" + module + "/" + filename,
                  "repositoryFile": relative, "loaded": False, "attempts": []}
        for attempt in range(3 if remote else 1):
            try:
                if remote:
                    request = urllib.request.Request(root + "/" + relative,
                        headers={"User-Agent": "GdxUI-Release-Artifact-Audit/1.2"})
                    with urllib.request.urlopen(request, timeout=30) as response:
                        data = response.read()
                elif zipped:
                    with zipfile.ZipFile(root) as repository_archive:
                        data = repository_archive.read(relative)
                else:
                    data = (root / relative).read_bytes()
                if not data:
                    raise ValueError("empty artifact")
                target.write_bytes(data)
                record.update(loaded=True, bytes=len(data), sha256=hashlib.sha256(data).hexdigest())
                break
            except Exception as error:
                # Exception messages can expose local usernames, URL credentials or proxy details.
                failure = {"attempt": attempt + 1, "errorType": type(error).__name__}
                if isinstance(error, urllib.error.HTTPError):
                    failure["httpStatus"] = error.code
                record["attempts"].append(failure)
                if remote and attempt < 2:
                    time.sleep(2 ** (attempt + 1))
        print(("OK " if record["loaded"] else "FAIL ") + module + " " + kind, flush=True)
        return record

    started = utc_now()
    jobs = [(module, kind, suffix) for module in MODULES for kind, suffix in (
        ("binary", ".aar" if module in ("ui-android", "ui-svg-android") else ".jar"),
        ("sources", "-sources.jar"), ("javadoc", "-javadoc.jar"), ("pom", ".pom"), ("metadata", ".module"))]
    repository_record = {"type": "http" if remote else "zip" if zipped else "local"}
    if remote:
        repository_record["url"] = root
    elif zipped:
        # Audit the distributed container itself, rather than reconstructing
        # Maven paths from flattened filenames and masking a packaging defect.
        with zipfile.ZipFile(root) as repository_archive:
            entries = repository_archive.namelist()
            files = [name for name in entries if not name.endswith("/")]
            expected_paths = {"/".join((args.group.replace(".", "/"), module,
                              args.version, module + "-" + args.version + suffix))
                              for module, _, suffix in jobs}
            check(len(entries) == len(set(entries)), "repository", "ZIP has no duplicate entry names")
            check(all(not pathlib.PurePosixPath(name).is_absolute()
                      and ".." not in pathlib.PurePosixPath(name).parts and "\\" not in name
                      for name in entries), "repository", "ZIP uses safe relative Maven paths")
            check(len(files) == len(jobs) and set(files) == expected_paths,
                  "repository", "ZIP preserves all 45 Maven artifact paths",
                  {"missing": sorted(expected_paths - set(files)), "unexpected": sorted(set(files) - expected_paths)})
            check(repository_archive.testzip() is None, "repository", "repository ZIP archive CRC")
        repository_record["fileCount"] = len(files)
        repository_record["sha256"] = hashlib.sha256(root.read_bytes()).hexdigest()
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        downloads = list(pool.map(load, jobs))
    by_module = {module: {a["kind"]: a for a in downloads if a["module"] == module} for module in MODULES}
    for module, artifacts in by_module.items():
        for kind, artifact in artifacts.items():
            check(artifact["loaded"], module, kind + " available")
        if not all(a["loaded"] for a in artifacts.values()):
            continue
        data = {kind: (args.output / artifact["file"]).read_bytes() for kind, artifact in artifacts.items()}
        record = {"module": module, "pomDependencies": [], "metadataDependencies": []}
        expected_coords = {"group": args.group, "module": module, "version": args.version}
        expected_packaging = "aar" if module in ("ui-android", "ui-svg-android") else "jar"
        for kind in ("binary", "sources", "javadoc"):
            try:
                with zipfile.ZipFile(io.BytesIO(data[kind])) as archive:
                    check(archive.testzip() is None, module, kind + " archive CRC")
                    names = set(archive.namelist())
                    if kind == "sources":
                        check(any(n.endswith(".java") for n in names), module, "sources contain Java")
                    elif kind == "javadoc":
                        check("index.html" in names, module, "Javadoc index")
                    elif module in ("ui-android", "ui-svg-android"):
                        check({"AndroidManifest.xml", "classes.jar"} <= names, module, "AAR structure")
                        with zipfile.ZipFile(io.BytesIO(archive.read("classes.jar"))) as classes:
                            class_names = set(classes.namelist())
                            check(classes.testzip() is None and any(n.endswith(".class") for n in class_names),
                                  module, "AAR nested classes archive CRC and classes")
                            expected_platform = PLATFORM_APIS.get(module, [])
                            check(set(expected_platform) <= class_names, module, "release platform API classes",
                                  sorted(set(expected_platform) - class_names))
                    else:
                        check(any(n.endswith(".class") for n in names), module, "main archive contains classes")
                    if kind == "binary" and module == "ui":
                        expected = ["com/lzt841/gdxui/" + package + "/" + name + ".class"
                                    for package, values in CLASSES.items() for name in values.split()]
                        check(set(expected) <= names, module, "all thirty added API classes", sorted(set(expected) - names))
                        expected_platform = PLATFORM_APIS.get(module, [])
                        check(set(expected_platform) <= names, module, "release platform API classes",
                              sorted(set(expected_platform) - names))
                        missing = [name for name in RESOURCES if name not in names or archive.getinfo(name).file_size == 0]
                        check(not missing, module, "runtime font, Emoji and license resources", missing)
            except Exception as error:
                check(False, module, kind + " archive inspection", type(error).__name__)
        try:
            pom = ET.fromstring(data["pom"])
            coords = {key: pom.findtext("m:" + tag, namespaces=NS) for key, tag in (
                ("group", "groupId"), ("module", "artifactId"), ("version", "version"))}
            check(coords == expected_coords, module, "POM coordinates", coords)
            packaging = pom.findtext("m:packaging", default="jar", namespaces=NS)
            check(packaging == expected_packaging, module, "POM packaging")
            for dep in pom.findall("m:dependencies/m:dependency", NS):
                item = {key: dep.findtext("m:" + tag, namespaces=NS) for key, tag in (
                    ("group", "groupId"), ("module", "artifactId"), ("version", "version"), ("scope", "scope"))}
                record["pomDependencies"].append(item)
                if item["group"] == args.group or item["module"] in MODULES:
                    check(item["group"] == args.group and item["module"] in MODULES and item["version"] == args.version,
                          module, "POM internal dependency coordinates", item)
            if module != "ui":
                check(any(d["module"] == "ui" and d["group"] == args.group and d["version"] == args.version
                          for d in record["pomDependencies"]), module, "POM depends on published core")
        except Exception as error:
            check(False, module, "POM inspection", type(error).__name__)
        try:
            metadata = json.loads(data["metadata"])
            coords = {key: metadata.get("component", {}).get(key) for key in ("group", "module", "version")}
            root_group, _, root_name = args.group.rpartition(".")
            known_coords = {"group": root_group, "module": root_name, "version": args.version}
            if coords != expected_coords and is_jitpack and coords == known_coords:
                compatibility.append({"module": module, "issue": "JitPack component coordinates rewritten to root", "actual": coords})
            else:
                check(coords == expected_coords, module, "Gradle metadata coordinates", coords)
            # JitPack removes documentation classifiers but keeps their JAR
            # extension, including when the library's main artifact is an AAR.
            rewritten_doc_name = module + "-" + args.version + ".jar"
            usages, doc_types = set(), set()
            for variant in metadata.get("variants", []):
                for dep in variant.get("dependencies", []):
                    record["metadataDependencies"].append(dep)
                    if dep.get("group") == args.group or dep.get("module") in MODULES:
                        versions = dep.get("version", {})
                        selected = [v for k, v in versions.items() if k in ("requires", "strictly", "prefers")]
                        check(dep.get("group") == args.group and dep.get("module") in MODULES and selected
                              and all(v == args.version for v in selected), module, "metadata internal dependency coordinates", dep)
                attrs = variant.get("attributes", {})
                doc = attrs.get("org.gradle.docstype") if attrs.get("org.gradle.category") == "documentation" else None
                kind = doc if doc in ("sources", "javadoc") else "binary"
                expected_name = pathlib.PurePosixPath(artifacts[kind]["file"]).name
                files = variant.get("files", [])
                if kind == "binary":
                    usages.add(attrs.get("org.gradle.usage"))
                else:
                    doc_types.add(kind)
                check(len(files) == 1 and "available-at" not in variant, module, "metadata variant has one local artifact", variant.get("name"))
                for item in files:
                    match = item.get("name") == expected_name and item.get("url") == expected_name
                    known_rewrite = (is_jitpack and kind != "binary" and item.get("name") == rewritten_doc_name and item.get("url") == rewritten_doc_name)
                    if not match and known_rewrite:
                        compatibility.append({"module": module, "issue": "JitPack documentation filename rewritten", "variant": variant.get("name"), "actual": rewritten_doc_name, "expected": expected_name})
                    else:
                        check(match, module, "metadata variant artifact name", variant.get("name"))
                    file_data = data[kind]
                    valid = "size" in item and item["size"] == len(file_data)
                    hashes = [a for a in ("sha512", "sha256", "sha1", "md5") if a in item]
                    valid = valid and bool(hashes) and all(hashlib.new(a, file_data).hexdigest() == item[a] for a in hashes)
                    check(valid, module, "metadata declared size and hashes match actual " + kind, variant.get("name"))
            check({"java-api", "java-runtime"} <= usages, module, "metadata contains API and runtime variants")
            check({"sources", "javadoc"} <= doc_types, module, "metadata contains source and Javadoc variants")
            if module != "ui":
                check(any(d.get("group") == args.group and d.get("module") == "ui" for d in record["metadataDependencies"]),
                      module, "metadata depends on published core")
        except Exception as error:
            check(False, module, "Gradle metadata inspection", type(error).__name__)
        records.append(record)
    report = {"startedAtUtc": started, "finishedAtUtc": utc_now(), "version": args.version,
              "expectedCommit": args.commit.lower(), "commitProvenanceVerified": False, "group": args.group,
              "repository": repository_record,
              "expectedModuleCount": 9, "expectedArtifactCount": 45,
              "loadedArtifactCount": sum(a["loaded"] for a in downloads),
              "passedChecks": sum(c["pass"] for c in checks), "failedChecks": sum(not c["pass"] for c in checks),
              "allRequiredChecksPassed": all(c["pass"] for c in checks),
              "knownMetadataCompatibility": compatibility, "artifacts": downloads, "modules": records, "checks": checks}
    (args.output / "artifact-audit.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps({k: report[k] for k in ("loadedArtifactCount", "failedChecks", "allRequiredChecksPassed")}))
    print("Report: artifact-audit.json (paths relative to --output; commit provenance requires separate Git verification)")
    return 0 if report["allRequiredChecksPassed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
