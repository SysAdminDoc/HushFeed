"""owners.py <repo> <out> : every class whose members the tracked code names by an R8 name, for Propagate's member rows.

That is every LX/LY class a tracked code file names (Lx/y; or dotted X.name), and every other class the
code calls an obfuscated-looking member on (Lkotlin/jvm/internal/Intrinsics;->LJI(, InputFieldVM;->F72(),
since R8 renames members of classes that keep their own names too. A class written through a string
template ("${INPUT}misc/InputIconBtn;") or as a dotted TikTok name for reflection counts as well: 48.3.3's
retarget kept some twenty old member names because only literal descriptors were read."""
import pathlib
import re
import subprocess
import sys

from build_history import TOKEN

repo, out = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
EXT = (".kt", ".kts", ".java", ".json", ".txt", ".py", ".ps1", ".md", ".smali", ".xml")
SKIP_PREFIX = ("l10n/", "CHANGELOG", "concepts/assets/", "audit/results/")
# A named class, then an R8 member name: LIZ, LJJIJLIJ, or one to three characters (F72, xd2, Ti).
NAMED_OWNER = re.compile(r"(?<![\w/$])(L[a-z][A-Za-z0-9_$]*/[A-Za-z0-9_$/]+;)->(?:L[IJLZF]{1,19}|[A-Za-z][A-Za-z0-9]{0,2})[(:]")
# The class constant and the member literal can be on separate lines.
APP_OWNER = re.compile(r'"(Lcom/(?:ss/android|bytedance)/[A-Za-z0-9_$/]+;)"')
CONSTANT = re.compile(r'(?:const val|val|String)\s+([A-Z][A-Z0-9_]+)\s*(?::\s*String\s*)?=\s*"((?:[^"\\]|\\.)*)"')
STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')
TEMPLATE = re.compile(r'(?<!\\)\$(?:\{([A-Z][A-Z0-9_]*)\}|([A-Z][A-Z0-9_]*))')
DESCRIPTOR = re.compile(r'(?<![A-Za-z0-9_/$])L(?:com/(?:ss|bytedance|zhiliaoapp)|kotlin|X|Y)/[A-Za-z0-9_$/]+;')
DOTTED = re.compile(r'"(com\.(?:ss|bytedance|zhiliaoapp)\.[A-Za-z0-9_.$]+)"')
files = subprocess.run(["git", "-C", str(repo), "ls-files"], check=True, capture_output=True, text=True, encoding="utf-8").stdout.splitlines()
names = set()
sources = {}


def expand(text, own, shared, depth=0):
    """[text] with every constant it names filled in, or None when one is unknown or has two values."""
    def value(m):
        name = m.group(1) or m.group(2)
        found = own.get(name) or (next(iter(shared[name])) if len(shared.get(name, ())) == 1 else None)
        filled = expand(found, own, shared, depth + 1) if found is not None and depth < 5 else None
        if filled is None:
            raise KeyError(name)
        return filled
    try:
        return TEMPLATE.sub(value, text).replace("\\$", "$")
    except KeyError:
        return None


for rel in files:
    if not rel.endswith(EXT) or rel.startswith(SKIP_PREFIX):
        continue
    try:
        text = (repo / rel).read_text(encoding="utf-8")
    except (UnicodeDecodeError, OSError):
        continue
    for m in TOKEN.finditer(text):
        names.add(f"L{m.group(1)}/{m.group(2)};" if m.group(1) else f"L{m.group(3)}/{m.group(4)};")
    names.update(m.group(1) for m in NAMED_OWNER.finditer(text))
    if rel.endswith((".kt", ".java")):
        names.update(APP_OWNER.findall(text))
        names.update("L" + dotted.replace(".", "/") + ";" for dotted in DOTTED.findall(text))
        sources[rel] = text
constants = {rel: dict(CONSTANT.findall(text)) for rel, text in sources.items()}
shared = {}
for own in constants.values():
    for name, value in own.items():
        shared.setdefault(name, set()).add(value)
for rel, text in sources.items():
    for string in STRING.findall(text):
        if "$" in string:
            names.update(DESCRIPTOR.findall(expand(string, constants[rel], shared) or ""))
out.write_text("\n".join(sorted(names)) + "\n", encoding="utf-8", newline="\n")
print(f"{len(names)} owners -> {out}")
