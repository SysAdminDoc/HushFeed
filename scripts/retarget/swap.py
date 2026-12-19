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
import pathlib
import re
import subprocess
import sys

from build_history import VERSION_NAME, declared_lite, is_history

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
    for i, line in enumerate(text.split("\n"), 1):
        if not any(pattern.search(line) for pattern, _ in PAIRS):
            out.append(line)
            continue
        if is_history(line, rel, OLD, NEW, LITE):
            history.append(f"{rel}:{i}: {line.strip()[:170]}")
            out.append(line)
            continue
        new = line
        for pattern, replacement in PAIRS:
            new = pattern.sub(replacement, new)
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
