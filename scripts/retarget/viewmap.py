"""viewmap.py: old view name -> new view name through Propagate's R rows (old id -> new id by votes).

  viewmap.py <workdir> <names.txt>
      Prints each name's best match and the votes behind it.
  viewmap.py <workdir> --repo=<root> --build=<version> [--write]
      Finds every `<version>:<name>` in the tracked files (the names the extension looks up on the
      phone, after swap.py moved their prefix to the new build) and renames each name the tracer
      matched with every vote, in one pass so a new name that is also an old name moves once.
      Names it can't match are listed for a pick by hand: RuntimeViewIdAnchorsTest names what each
      group's owner and tell pick on the new build.
  --old-apk=<apk> --new-apk=<apk> (both, either mode)
      A name the tracer has no R row for (a view only a layout names) follows the layouts: each
      element that carries the old id as its android:id is read at the same place in the same
      layout file of the new build (same element count and tag), and the name is taken when
      every place agrees. Without them such a name is listed, never kept: an unchanged index
      names whatever sits there now (48.2.3 moved six views two ids down this way).

<workdir> holds res-old.tsv, res-new.tsv (restable.py) and propagate.tsv; only the base package's
id entries count."""
import pathlib
import re
import struct
import subprocess
import sys
import zipfile

sys.stdout.reconfigure(encoding="utf-8")  # type: ignore[attr-defined]
args = [a for a in sys.argv[1:] if not a.startswith("--")]
opts: dict[str, str] = {}
for a in sys.argv[1:]:
    if a.startswith("--"):
        key, eq, value = a[2:].partition("=")
        if key == "write" and not eq:
            opts[key] = "1"
        elif key in ("repo", "build", "old-apk", "new-apk") and value:
            opts[key] = value
        else:
            sys.exit(f"--{key}{eq}{value}: unknown option, or a missing value\n\n{__doc__}")
repo_mode = "repo" in opts or "build" in opts
if repo_mode and (len(args) != 1 or "repo" not in opts or "build" not in opts):
    sys.exit(__doc__)
if not repo_mode and (len(args) != 2 or "write" in opts):
    sys.exit(__doc__)
if repo_mode and not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", opts["build"]):
    sys.exit("--build takes a version name like 48.0.2")
if ("old-apk" in opts) != ("new-apk" in opts):
    sys.exit("--old-apk and --new-apk go together")
d = pathlib.Path(args[0])


def table(p):
    by_name, by_id = {}, {}
    for line in p.read_text(encoding="utf-8").splitlines():
        kind, n, v = line.split("\t")
        if kind != "id" or not v.startswith("0x7f"):
            continue
        by_name[n] = int(v, 16)
        by_id[int(v, 16)] = n
    return by_name, by_id


old_n, old_i = table(d / "res-old.tsv")
new_n, new_i = table(d / "res-new.tsv")
rows = {}
for line in (d / "propagate.tsv").read_text(encoding="utf-8").splitlines():
    p = line.split("\t")
    if p[0] != "R":
        continue
    a, b = int(p[1], 16) if p[1].startswith("0x") else int(p[1]), int(p[2], 16) if p[2].startswith("0x") else int(p[2])
    rows.setdefault(a, []).append((b, int(p[3]), int(p[4])))

ANDROID_ID = 0x010100D0


def xml_elements(buf):
    """Each start element of a binary XML file in order, as (tag, android:id or None)."""
    def text(pool_at, index):
        _, header, _ = struct.unpack_from("<HHI", buf, pool_at)
        count, _, flags, starts, _ = struct.unpack_from("<IIIII", buf, pool_at + 8)
        if index >= count:
            return "?"
        (o,) = struct.unpack_from("<I", buf, pool_at + header + 4 * index)
        p = pool_at + starts + o
        if flags & 0x100:
            p += 2 if buf[p] & 0x80 else 1
            n = buf[p]
            if n & 0x80:
                n, p = ((n & 0x7F) << 8) | buf[p + 1], p + 2
            else:
                p += 1
            return buf[p:p + n].decode("utf-8", "replace")
        (n,) = struct.unpack_from("<H", buf, p)
        return buf[p + 2:p + 2 + 2 * n].decode("utf-16-le", "replace")

    out, resmap, pool_at, off = [], [], None, 8
    (total,) = struct.unpack_from("<I", buf, 4)
    while off + 8 <= min(total, len(buf)):
        kind, header, size = struct.unpack_from("<HHI", buf, off)
        if size == 0:
            break
        if kind == 0x0001 and pool_at is None:
            pool_at = off
        elif kind == 0x0180:
            resmap = list(struct.unpack_from("<%dI" % ((size - header) // 4), buf, off + header))
        elif kind == 0x0102:
            _, name, attr_start, attr_size, attr_count = struct.unpack_from("<IIHHH", buf, off + 16)
            vid = None
            for a in range(attr_count):
                _, aname, _, _, _, vtype, vdata = struct.unpack_from("<IIIHBBI", buf, off + 16 + attr_start + a * attr_size)
                if aname < len(resmap) and resmap[aname] == ANDROID_ID and vtype == 0x01:
                    vid = vdata
            out.append((text(pool_at, name) if pool_at is not None else "?", vid))
        off += size
    return out


layout_places: dict[int, list[int | None]] = {}


def read_layouts(wanted):
    """Old id -> the new build's android:id at each place a layout gives the old id (None where the
    file or its shape differs)."""
    needles = [struct.pack("<HBBI", 8, 0, 1, w) for w in wanted]
    with zipfile.ZipFile(opts["old-apk"]) as old, zipfile.ZipFile(opts["new-apk"]) as new:
        new_files = set(new.namelist())
        for name in old.namelist():
            if not (name.startswith("res/") and name.endswith(".xml")):
                continue
            buf = old.read(name)
            if not any(n in buf for n in needles):
                continue
            before = xml_elements(buf)
            after = xml_elements(new.read(name)) if name in new_files else []
            for i, (tag, vid) in enumerate(before):
                if vid in wanted:
                    # An obfuscated view class (X.0G8D) is renamed by every build, so any two count as one tag.
                    same = len(after) == len(before) and (after[i][0] == tag or
                                                          (after[i][0].startswith("X.") and tag.startswith("X.")))
                    layout_places.setdefault(vid, []).append(after[i][1] if same else None)


def match(n):
    """(new name or None, report line). A name comes back only when every vote agreed on it."""
    oid = old_n.get(n)
    if oid is None:
        return None, f"{n}\t-\tNOT IN THE OLD BUILD'S ID TABLE"
    cands = sorted(rows.get(oid, []), key=lambda r: -r[1])
    if not cands:
        places = layout_places.get(oid, [])
        found = {new_i.get(p) for p in places}
        if places and len(found) == 1 and None not in found:
            name = found.pop()
            return name, f"{n}\t{name}\tlayout {len(places)}/{len(places)}\told {oid:#x} new {new_n[name]:#x}"
        seen = ", ".join(sorted(str(new_i.get(p, p)) for p in places)) or "none"
        return None, f"{n}\t?\told {oid:#x}, no R row; layouts give {seen}"
    best = cands[0]
    alt = "; ".join(f"{new_i.get(b, '?')}={v}/{t}" for b, v, t in cands[1:4])
    name = new_i.get(best[0])
    line = f"{n}\t{name or '?'}\t{best[1]}/{best[2]}\told {oid:#x} new {best[0]:#x}{(' | alt ' + alt) if alt else ''}"
    return (name if name and best[1] == best[2] and len(cands) == 1 else None), line


def follow_layouts(candidates):
    if "old-apk" in opts:
        read_layouts({old_n[n] for n in candidates if n in old_n and not rows.get(old_n[n])})


if not repo_mode:
    listed_names = [n.strip() for n in pathlib.Path(args[1]).read_text(encoding="utf-8").split()]
    follow_layouts(listed_names)
    for n in listed_names:
        print(match(n)[1])
    sys.exit(0)

root = pathlib.Path(opts["repo"])
build = opts["build"]
token = re.compile(r"(?<![0-9.])" + re.escape(build) + r":([A-Za-z0-9_]+)")
listed = subprocess.run(["git", "-C", str(root), "ls-files", "-z"], capture_output=True, check=True).stdout
texts = {}
for rel in filter(None, listed.decode("utf-8").split("\0")):
    try:
        text = (root / rel).read_bytes().decode("utf-8")
    except (OSError, UnicodeDecodeError):
        continue
    if token.search(text):
        texts[rel] = text
names = sorted({m.group(1) for text in texts.values() for m in token.finditer(text)})
follow_layouts(names)
mapping, unmapped = {}, []
for n in names:
    new_name, line = match(n)
    if new_name is None:
        unmapped.append(line)
    elif new_name != n:
        mapping[n] = new_name
total = 0
for rel, text in sorted(texts.items()):
    hits = sum(1 for m in token.finditer(text) if m.group(1) in mapping)
    if not hits:
        continue
    total += hits
    print(f"{hits:4d}  {rel}")
    if "write" in opts:
        renamed = token.sub(lambda m: f"{build}:{mapping.get(m.group(1), m.group(1))}", text)
        (root / rel).write_bytes(renamed.encode("utf-8"))
print(f"== renamed {len(mapping)} of {len(names)} names, {total} places{'' if 'write' in opts else ' (dry run)'}")
for line in unmapped:
    print(f"unmapped {line}")
if unmapped:
    print(f"== {len(unmapped)} names to pick by hand: RuntimeViewIdAnchorsTest names what each owner and tell pick on {build}")
