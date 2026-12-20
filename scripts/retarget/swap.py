"""swap.py <repo> --old=<version> --new=<version> --old-code=<code> --new-code=<code> [--old-sha=<hex> --new-sha=<hex>] [--lite=<version>] [--write]

The old build's literals become the new build's: the version name, the version code, the
TIKTOK_<digits> constant and the dashed form, except on history lines and in release text.
With --old-sha and --new-sha (both APKs' SHA-256) a pinned APK hash moves too, as
verify-injected-registers.ps1's clean-APK pin does (the 47.9.3 retarget left 47.9.2's there).
A line is history (left alone) when it also names another build, or says what the old build changed.
Two kinds of other build don't make a line history:
- TikTok Lite's declared build (--lite, else read off AppCompatibilities.tiktokLite()): it is
  declared beside the old build, so "TikTok 48.2.3 and TikTok Lite 47.8.2" pins both (the 48.2.4
  run skipped BuildDetails.validTarget and the bundle description over it).
- A build written as a whole string literal ("47.1.4") in a negative assertion: that is a
  stand-in a test feeds in, as in record.replace("48.2.3", "47.1.4") or
  unreadAccentRefusal("47.1.4").endsWith("... TikTok 48.2.3."), and the old build there is the
  declared one. Only the old build's literals move; the stand-in stays.
Each literal is replaced only as a whole: 147.9.1, 47.9.1.5 and TIKTOK_47910 aren't 47.9.1.
"""
import json
import pathlib
import re
import subprocess
import sys

from build_history import (
    ARROW,
    TOKEN,
    VERSION_NAME,
    declared_lite,
    is_history,
    wrapped_history,
)

sys.stdout.reconfigure(encoding="utf-8")  # type: ignore[attr-defined]
REQUIRED = ("old", "new", "old-code", "new-code")
VALUED = REQUIRED + ("old-sha", "new-sha", "lite")
args = [a for a in sys.argv[1:] if not a.startswith("--")]
opts: dict[str, str] = {}
for a in sys.argv[1:]:
    if a.startswith("--"):
        key, eq, value = a[2:].partition("=")
        if key == "write" and not eq:
            opts[key] = "1"
        elif key in VALUED and value:
            opts[key] = value
        else:
            sys.exit(f"--{key}{eq}{value}: unknown option, or a missing value\n\n{__doc__}")
if len(args) != 1 or not all(k in opts for k in REQUIRED):
    sys.exit(__doc__)
if ("old-sha" in opts) != ("new-sha" in opts):
    sys.exit("--old-sha and --new-sha go together")
SHA = "[0-9a-f]{64}"
for k in ("old-sha", "new-sha"):
    if k in opts:
        opts[k] = opts[k].lower()
        if not re.fullmatch(SHA, opts[k]):
            sys.exit(f"--{k} takes a SHA-256 in hex")
# ASCII digits only: \d and isdigit() also take Arabic-Indic digits and superscripts.
if not re.fullmatch(VERSION_NAME, opts["old"]) or not re.fullmatch(VERSION_NAME, opts["new"]) \
        or not re.fullmatch("[0-9]+", opts["old-code"]) or not re.fullmatch("[0-9]+", opts["new-code"]):
    sys.exit("--old and --new take a version name like 47.9.2, --old-code and --new-code its digits")
if "lite" in opts and not re.fullmatch(VERSION_NAME, opts["lite"]):
    sys.exit("--lite takes a version name like 47.8.2")
repo = pathlib.Path(args[0])
write = "write" in opts
OLD, NEW = opts["old"], opts["new"]


LITE = opts.get("lite") or declared_lite(repo)


def whole(literal: str, before: str, after: str) -> re.Pattern:
    return re.compile(f"(?<!{before}){re.escape(literal)}(?!{after})")


# A version name isn't part of a longer one; a trailing period that ends a sentence is fine.
PAIRS = [(whole(OLD, r"[\d.]", r"\d|\.\d"), NEW),
         (whole(opts["old-code"], r"\d", r"\d"), opts["new-code"]),
         (whole("TIKTOK_" + OLD.replace(".", ""), r"\w", r"\d"), "TIKTOK_" + NEW.replace(".", "")),
         # APKMirror's slug: tiktok-47-9-1-release.
         (whole(OLD.replace(".", "-"), r"\d", r"\d|-\d"), NEW.replace(".", "-"))]
# Audit patterns quote the dots as regex literals, then JSON escapes the backslashes.
PAIRS.append((whole(json.dumps(re.escape(OLD))[1:-1], r"[\d.]", r"\d|\\\\\.\d"),
              json.dumps(re.escape(NEW))[1:-1]))
if "old-sha" in opts:
    PAIRS.append((whole(opts["old-sha"], "[0-9a-fA-F]", "[0-9a-fA-F]"), opts["new-sha"]))
SKIP_PREFIX = ("l10n/", "CHANGELOG", "concepts/assets/", "audit/results/", "README.md", "patches-list.json", "patches-bundle.json",
               ".github/", "extensions/tiktok/src/main/l10n/notes/", "scripts/retarget/")
SKIP_NAME = ("ReleaseNotesData.java",)
# The generated gate catalogs, which their generator rewrites; their tests (GeneratedCatalogShapeTest
# pins the running build) are swapped like any other.
SKIP_PART = ("/src/main/java/app/morphe/extension/tiktok/featuregatelab/Generated",)
files = subprocess.run(["git", "-C", str(repo), "ls-files"], check=True, capture_output=True, text=True, encoding="utf-8").stdout.splitlines()
changed, history = [], []
nfiles = 0
# The release dry run and device scripts read this catalog before a bundle is built.
# Move only the app declarations. The project version, Lite and the published index stay put.
catalog = repo / "patches-list.json"
if catalog.is_file():
    source = catalog.read_text(encoding="utf-8")
    data = json.loads(source)
    package = "com.zhiliaoapp.musically"
    targets_changed = 0
    for patch in data["patches"]:
        packages = patch["compatiblePackages"]
        targets = [target for app in patch["compatibility"] if app["packageName"] == package
                   for target in app["targets"] if target["version"] == OLD]
        versions = packages.get(package, [])
        if not targets and OLD not in versions:
            continue
        if len(targets) != 1 or versions.count(OLD) != 1:
            sys.exit(f"Inconsistent {OLD} declaration in {patch['name']}")
        codes = targets[0]["versionCodes"]
        if not codes or set(codes.values()) != {int(opts["old-code"])}:
            sys.exit(f"Unexpected {OLD} version codes in {patch['name']}: {codes}")
        versions[versions.index(OLD)] = NEW
        targets[0]["version"] = NEW
        targets[0]["versionCodes"] = dict.fromkeys(codes, int(opts["new-code"]))
        targets_changed += 1
    if targets_changed:
        nfiles += 1
        changed.append(f"{catalog.name}: {targets_changed} patch declarations for {NEW}")
        if write:
            text = json.dumps(data, indent=2, ensure_ascii=False) + ("\n" if source.endswith("\n") else "")
            catalog.write_text(text, encoding="utf-8", newline="\n")
for rel in files:
    if rel.startswith(SKIP_PREFIX) or rel.endswith(SKIP_NAME) or any(p in rel for p in SKIP_PART):
        continue
    path = repo / rel
    try:
        raw = path.read_bytes()
        text = raw.decode("utf-8")
    except (UnicodeDecodeError, OSError):
        continue
    if not any(pattern.search(text) for pattern, _ in PAIRS):
        continue
    out = []
    dirty = False
    lines = text.split("\n")
    for i, line in enumerate(lines, 1):
        if not any(pattern.search(line) for pattern, _ in PAIRS):
            out.append(line)
            continue
        # A remaining build label next to an obfuscated name was not vouched
        # for by rename.py. Do not undo that decision in the literal pass.
        if (is_history(line, rel, OLD, NEW, LITE)
                or wrapped_history(lines, i - 1, OLD, NEW, LITE, rel)
                or OLD in line and (TOKEN.search(line) or ARROW.search(line))):
            history.append(f"{rel}:{i}: {line.strip()[:170]}")
            out.append(line)
            continue
        new = line
        for pattern, replacement in PAIRS:
            new = pattern.sub(lambda _, value=replacement: value, new)
        changed.append(f"{rel}:{i}: {new.strip()[:170]}")
        out.append(new)
        dirty = True
    if dirty:
        nfiles += 1
        if write:
            path.write_bytes("\n".join(out).encode("utf-8"))
print(f"== {nfiles} files, {len(changed)} lines {'written' if write else '(dry run)'}")
print(f"== TikTok Lite's declared build, kept as is: {LITE or 'none found'}")
print(f"== {len(history)} history lines left alone")
for h in history:
    print("  H " + h)
print("== changed")
for c in changed:
    print("  C " + c)
