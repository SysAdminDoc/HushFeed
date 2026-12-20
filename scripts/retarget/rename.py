"""rename.py <propagate.tsv> <repo> --old=<version> --new=<version> [--extra=classes.tsv] [--write]
One pass over every tracked code line that names no build but the one being left (--old):
  1. member refs written Lowner;->name(desc) / Lowner;->name:type get the tracer's new member name
     (the owner's M/F row with that exact descriptor, or the only row for that name), on an LX/LY
     owner or a named one owners.py listed (Lkotlin/jvm/internal/Intrinsics;->LJI),
  2. then every LX/LY class token (and dotted X.name / Y.name) gets its new class name,
  3. then every resource id literal (0x7f0a2047, a whole token, on a line that isn't a comment) that
     product code under src/main pins gets the tracer's R row, when every vote agrees and both resource tables
     confirm its type without a conflicting name.
     Tests take the same map, so a test's own stand-in ids stay as they are.
Members first, classes second, in the same substitution, so nothing is renamed twice.
--extra adds "old new" class pairs (ClassMatch picks) on top of the tracer's accepted and seed rows.
Prints the counts, history lines skipped, lines naming the old build, unmapped names, unresolved member refs,
quoted strings equal to a renamed member of a class the same file names, the ids it moved (I) and the
pinned ids it left alone with why (N). Read the M, Q and N lines by hand."""
import pathlib
import re
import subprocess
import sys

from build_history import (
    ARROW,
    SIGNATURE,
    TOKEN,
    declared_lite,
    is_history,
    wrapped_history,
)

sys.stdout.reconfigure(encoding="utf-8")  # type: ignore[attr-defined]
args = [a for a in sys.argv[1:] if not a.startswith("--")]
opts: dict[str, str] = {}
for a in sys.argv[1:]:
    if a.startswith("--"):
        key, eq, value = a[2:].partition("=")
        if key == "write" and not eq:
            opts[key] = "1"
        elif key in ("old", "new", "extra") and value:
            opts[key] = value
        else:
            sys.exit(f"--{key}{eq}{value}: unknown option, or a missing value\n\n{__doc__}")
if len(args) != 2 or "old" not in opts or "new" not in opts:
    sys.exit(__doc__)
# ASCII digits only, the same check swap.py makes.
if not all(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", opts[key]) for key in ("old", "new")):
    sys.exit("--old and --new take a version name like 47.9.2")
write = "write" in opts
tsv, repo = pathlib.Path(args[0]), pathlib.Path(args[1])
OLD_BUILD = opts["old"]
NEW_BUILD = opts["new"]
LITE = declared_lite(repo)

cmap = {}
members = {}  # (owner, name) -> {desc: (newName, newDesc, votes, total, newOwner)}
idrows = {}  # old resource id -> (new id, votes, total)
for line in tsv.read_text(encoding="utf-8").splitlines():
    p = line.split("\t")
    if p[0] == "C" and p[5] in ("accepted", "seed"):
        cmap[p[1]] = p[2]
    elif p[0] in ("M", "F"):
        members.setdefault((p[1], p[2]), {})[p[3]] = (p[5], p[6], int(p[7]), int(p[8]), p[4])
    elif p[0] == "R" and len(p) >= 5:
        idrows[int(p[1], 16)] = (int(p[2], 16), int(p[3]), int(p[4]))


def resources(path):
    """restable.py's table beside the tracer's output: id -> (type, name) and (type, name) -> ids."""
    if not path.is_file():
        return None
    by_id, by_name = {}, {}
    for row in path.read_text(encoding="utf-8").splitlines():
        kind, name, rid = row.split("\t")
        by_id[int(rid, 16)] = (kind, name)
        by_name.setdefault((kind, name), []).append(int(rid, 16))
    return by_id, by_name


res_old, res_new = resources(tsv.parent / "res-old.tsv"), resources(tsv.parent / "res-new.tsv")
if "extra" in opts:
    for line in pathlib.Path(opts["extra"]).read_text(encoding="utf-8").splitlines():
        parts = line.split()
        if len(parts) >= 2 and not line.startswith("#"):
            cmap[parts[0]] = parts[1]

SKIP_PREFIX = ("l10n/", "CHANGELOG", "concepts/assets/", "audit/results/", "scripts/retarget/")
EXT = (".kt", ".kts", ".java", ".json", ".txt", ".py", ".ps1", ".md", ".smali", ".xml")
OLD_WHOLE = re.compile(r"(?<![\d.])" + re.escape(OLD_BUILD) + r"(?!\d|\.\d)")
# Dotted names in source notes rarely include a full DEX descriptor. Only
# rename a member there when every overload agrees.
MEMBER = re.compile(ARROW.pattern + r"|(?<![\w.$/])([XY])\.([0-9A-Za-z_$]+)\.([0-9A-Za-z_$]+)" + SIGNATURE)
QUOTED = re.compile(r'"([A-Za-z0-9_$]{1,24})"')
# A resource id written as a whole literal: 0x7f0a2047, never part of 0x7f0a20471 or a name.
RESID = re.compile(r"(?<![0-9A-Za-z_])0[xX]7[fF][0-9a-fA-F]{6}(?![0-9A-Za-z_])")

changed_names = {}
for (owner, name), rows in members.items():
    for new_name, *_ in rows.values():
        if new_name != name:
            changed_names.setdefault(owner, {}).setdefault(name, set()).add(new_name)

files = subprocess.run(["git", "-C", str(repo), "ls-files"], check=True, capture_output=True, text=True, encoding="utf-8").stdout.splitlines()


def mapped_type(match):
    """Preserve any primitive parameters that precede a mapped object."""
    if not match[1]:
        return match[0]
    owner = f"L{match[1]}/{match[2]};"
    return match[0][:-len(owner)] + cmap.get(owner, owner)


def tracked_lines():
    """(rel, path, raw, lines) for every file the pass reads."""
    for rel in files:
        if not rel.endswith(EXT) or rel.startswith(SKIP_PREFIX):
            continue
        path = repo / rel
        try:
            raw = path.read_bytes()
            text = raw.decode("utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        yield rel, path, raw, text.replace("\r\n", "\n").split("\n")


COMMENT = re.compile(r"//|/\*|^\s*(?:\*|#)|<!--")


def ids_in(line):
    """The resource id literals in code: a comment line's ids are prose, often about an older build named
    a line above (CommentMenuBlockHooks' 47.9.3 Report icon), so they stay as written."""
    comment = COMMENT.search(line)
    return list(RESID.finditer(line, 0, comment.start() if comment else len(line)))


def map_id(old):
    """(new id, None) for a literal the tracer moved for certain, (None, reason) for one to read by hand,
    (None, None) for a number that isn't a resource of the old build (a view tag, a test's stand-in)."""
    if res_old is not None and old not in res_old[0]:
        return None, None
    row = idrows.get(old)
    if row is None:
        return (None, None) if res_old is None else (None, "no tracer row")
    new, votes, total = row
    if votes <= 0 or votes != total:
        return None, f"the tracer's votes split, {votes} of {total} for {new:#010x}"
    if res_old is not None and res_new is not None:
        kind, name = res_old[0][old]
        now = res_new[0].get(new)
        if now is None:
            return None, f"{new:#010x} isn't in the new build"
        if now[0] != kind:
            return None, f"the tracer's {new:#010x} is a {now[0]}, not a {kind}"
        # A shrunk name (a3y, bri) means nothing across builds; a real one that kept its type does.
        same = [rid for rid in res_new[1].get((kind, name), []) if rid != new]
        if (len(name) > 3 or "_" in name) and now[1] != name and same:
            return None, f"{kind}/{name} is {same[0]:#010x} by name, the tracer says {new:#010x} ({now[1]})"
    else:
        return None, "need both resource tables"
    return new, None


# Resource ids the product code pins (feature code, never a test's stand-in), and where each goes.
# Tests follow the same map, so a fixture that pins the product's id moves with it.
pinned = {}
for rel, _, _, lines in tracked_lines():
    if "/src/main/" not in rel:
        continue
    for i, line in enumerate(lines):
        if is_history(line, rel, OLD_BUILD, NEW_BUILD, LITE):
            continue
        for m in ids_in(line):
            pinned.setdefault(int(m.group(0), 16), f"{rel}:{i + 1}")
id_map, id_left = {}, {}
for old, where in pinned.items():
    new, reason = map_id(old)
    if new is not None:
        id_map[old] = new
    elif reason:
        kind_name = "/".join(res_old[0][old]) if res_old and old in res_old[0] else "?"
        id_left[old] = f"{old:#010x} ({kind_name}) at {where}: {reason}"
moved_ids = []

history, review, unmapped, unresolved, quoted, per_file = [], [], {}, [], [], {}
member_hits = 0
for rel, path, raw, lines in tracked_lines():
    crlf = b"\r\n" in raw
    source = lines.copy()
    text = "\n".join(lines)
    owners_here = {f"L{m.group(1)}/{m.group(2)};" for m in TOKEN.finditer(text) if m.group(1)}
    owners_here |= {owner for owner in changed_names if not owner.startswith(("LX/", "LY/")) and owner in text}
    changed = 0
    for i, line in enumerate(lines):
        if owners_here:
            for q in QUOTED.finditer(line):
                for owner in owners_here:
                    new = changed_names.get(owner, {}).get(q.group(1))
                    if new:
                        quoted.append(f"{rel}:{i + 1}: \"{q.group(1)}\" of {owner} -> {sorted(new)} | {line.strip()[:110]}")
        if not TOKEN.search(line):
            named_member = ARROW.search(line)
            pinned_id = any(int(m.group(0), 16) in id_map for m in ids_in(line))
            if not named_member and not pinned_id:
                continue
        if is_history(line, rel, OLD_BUILD, NEW_BUILD, LITE) or wrapped_history(
                source, i, OLD_BUILD, NEW_BUILD, LITE, rel):
            history.append(f"{rel}:{i + 1}: {line.strip()[:150]}")
            continue

        # A version label attests to every reference on the line. The swap pass
        # leaves such labels to this pass, which has the actual mapping.
        before = len(unresolved)
        complete = all((f"L{m[1]}/{m[2]};" if m[1] else f"L{m[3]}/{m[4]};") in cmap
                       for m in TOKEN.finditer(line))
        complete = complete and all((m[1], m[2]) in members for m in ARROW.finditer(line))

        def arrow(m, rel=rel, i=i, line=line):
            global member_hits
            dotted = m[4] is not None
            owner, name, desc = (f"L{m[4]}/{m[5]};", m[6], m[7]) if dotted else (m[1], m[2], m[3])
            rows = members.get((owner, name))
            if not rows:
                if dotted or not owner.startswith(("LX/", "LY/")) and re.fullmatch(r"L[IJLZF]{1,19}|[A-Za-z][A-Za-z0-9]{0,2}", name):
                    unresolved.append(f"{rel}:{i + 1}: {m.group(0)} (no member row)")
                return m.group(0)
            if desc:
                key = desc.removeprefix(":")
                if key not in rows:
                    unresolved.append(f"{rel}:{i + 1}: {m.group(0)} (descriptor not in tracer rows)")
                    return m.group(0)
                rows = {key: rows[key]}
            elif line.startswith(("(", ":"), m.end()):
                # A partial descriptor can't establish the signature. Report it rather than
                # substituting the one overload that happened to get a vote.
                unresolved.append(f"{rel}:{i + 1}: {m.group(0)} (partial descriptor)")
                return m.group(0)
            names = {r[0] for r in rows.values()}
            if len(names) != 1:
                unresolved.append(f"{rel}:{i + 1}: {m.group(0)} (overloads disagree: {sorted(names)})")
                return m.group(0)
            mapped_owner = cmap.get(owner, owner)
            if mapped_owner != owner and not TOKEN.fullmatch(owner):
                unresolved.append(f"{rel}:{i + 1}: {m.group(0)} (named owner moved)")
                return m.group(0)
            for old_desc, (_, new_desc, votes, total, new_owner) in rows.items():
                mapped = TOKEN.sub(mapped_type, old_desc)
                if votes <= 0 or votes != total or new_owner != mapped_owner or mapped != new_desc:
                    unresolved.append(f"{rel}:{i + 1}: {m.group(0)} (check votes, owner and type)")
                    return m.group(0)
            new_name = names.pop()
            if new_name != name:
                member_hits += 1
            if dotted:
                return f"{m[4]}.{m[5]}.{new_name}{desc or ''}"
            return f"{owner}->{new_name}{desc or ''}"

        def sub(m, rel=rel, i=i):
            old = f"L{m.group(1)}/{m.group(2)};" if m.group(1) else f"L{m.group(3)}/{m.group(4)};"
            new = cmap.get(old)
            if new is None:
                if m.group(1):
                    unmapped.setdefault(old, []).append(f"{rel}:{i + 1}")
                return m.group(0)
            return mapped_type(m) if m.group(1) else new[1:-1].replace("/", ".")

        # A rejected signature must stay intact, including any mapped types inside it.
        parts = []
        start = 0
        for match in MEMBER.finditer(line):
            parts.append(TOKEN.sub(sub, line[start:match.start()]))
            count = len(unresolved)
            value = arrow(match)
            parts.append(value if len(unresolved) != count else TOKEN.sub(sub, value))
            start = match.end()
        parts.append(TOKEN.sub(sub, line[start:]))
        out = "".join(parts)

        def resid(m, rel=rel, i=i):
            old = int(m.group(0), 16)
            new = id_map.get(old)
            if new is None or new == old:
                return m.group(0)
            moved_ids.append(f"{rel}:{i + 1}: {old:#010x} -> {new:#010x}")
            digits = f"{new:08x}"
            return m.group(0)[:2] + (digits.upper() if m.group(0)[2:].isupper() else digits)

        comment = COMMENT.search(out)
        end = comment.start() if comment else len(out)
        out = RESID.sub(resid, out[:end]) + out[end:]
        if OLD_WHOLE.search(line) and complete and len(unresolved) == before:
            out = OLD_WHOLE.sub(NEW_BUILD, out)
            review.append(f"{rel}:{i + 1}: {line.strip()[:150]}")
        if out != line:
            lines[i] = out
            changed += 1
    if changed:
        per_file[rel] = changed
        if write:
            body = "\n".join(lines)
            if crlf:
                body = body.replace("\n", "\r\n")
            path.write_bytes(body.encode("utf-8"))

print(f"== {len(per_file)} files, {sum(per_file.values())} lines changed, {member_hits} member renames{' (written)' if write else ' (dry run)'}")
print(f"== {len(history)} history lines skipped")
for h in history:
    print("  H", h)
print(f"== {len(review)} lines naming {OLD_BUILD} (changed, read them)")
for r in review:
    print("  R", r)
print(f"== {len(unresolved)} member refs left alone")
for u in unresolved:
    print("  M", u)
print(f"== {len(quoted)} quoted strings equal to a renamed member of a class the file names")
for q in quoted:
    print("  Q", q)
print(f"== {len(moved_ids)} resource id literals moved, {sum(1 for o, n in id_map.items() if o == n)} of the "
      f"{len(pinned)} the product code pins kept their id")
for line in moved_ids:
    print("  I", line)
print(f"== {len(id_left)} pinned resource ids left alone (map them by hand)")
for old in sorted(id_left):
    print("  N", id_left[old])
print(f"== {len(unmapped)} class names with no mapping, outside history")
for name, where in sorted(unmapped.items(), key=lambda kv: -len(kv[1])):
    print(f"  U {name} x{len(where)} {where[:3]}")
