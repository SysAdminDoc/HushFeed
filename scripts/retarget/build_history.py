"""Which version mentions are observations, not the build being updated?"""
import re
from pathlib import Path

VERSION_NAME = r"[0-9]+\.[0-9]+\.[0-9]+"
BUILD = re.compile(r"(?<![\d.])\d{2,3}\.\d{1,2}\.\d{1,2}(?!\d|\.\d)")
COMMENT = re.compile(r"\s*(//|/\*|\*|#|<!--)")
# R8 also emits short lower-case packages, e.g. Lwq4/m;.
# A type can follow primitive arguments but cannot start inside another class.
TOKEN = re.compile(r"(?<![\w$/-])[ZBSCIJFD]*L([XY]|[a-z][a-z0-9]{0,2})/([A-Za-z0-9_$]+);|(?<![\w.$/])([XY])\.([0-9A-Za-z_$]+)(?![\w$])")
# Any owner: R8 renames members of classes that keep their names too (Intrinsics;->LJI), and the
# tracer writes rows for every owner owners.py lists.
SIGNATURE = r"(\([^)\s]*\)\[*(?:L[^;\s]+;|[VZBSCIJFD](?![\w$]))|:\[*(?:L[^;\s]+;|[ZBSCIJFD](?![\w$])))?"
ARROW = re.compile(r"(?<![\w$/-])(L[A-Za-z0-9_$/]+;)->([A-Za-z0-9_$]+)" + SIGNATURE)
OBSERVATION = re.compile(r'(?://|/\*|^\s*\*|#|<!--|"notes":).*\b(?:S2[25]|20\d\d-\d\d-\d\d)\b')
CHANGE = re.compile(r"(?<![\d.])(?:" + VERSION_NAME + r") (added|adds|inlined|dropped|drops|moved|moves|renamed|put|puts|split|merged|changed|stopped|started|"
                    r"introduced|removed|replaced|swapped|brought|gave|took|turned|reshuffled|shifted|reordered|folded|outlined|new)\b"
                    r"|(since|until|before|after|from|through|as of|up to) " + VERSION_NAME + r"\b|" + VERSION_NAME + r" (also |now |again )", re.IGNORECASE)


def declared_lite(repo: Path) -> str | None:
    """TikTok Lite's one declared build, from the AppTarget in AppCompatibilities.tiktokLite()."""
    compat = repo / "patches/src/main/kotlin/app/morphe/patches/shared/compat/AppCompatibilities.kt"
    try:
        text = compat.read_text(encoding="utf-8")
    except OSError:
        return None
    # Up to the next member: its KDoc or its fun.
    body = re.search(r"fun tiktokLite\(\)(.*?)(?=\n    /\*\*|\n    fun |\Z)", text, re.DOTALL)
    found = re.findall(r'AppTarget\(version = "(' + VERSION_NAME + ')"', body.group(1)) if body else []
    if len(found) != 1:
        raise SystemExit(f"Couldn't read TikTok Lite's one declared build from {compat} (found {found}); check the Lite target")
    return found[0]


def is_history(line: str, rel: str, old: str, new: str, lite: str | None) -> bool:
    if OBSERVATION.search(line) or CHANGE.search(line):
        return True
    # A line that declares the two apps is current, even though it gives two versions.
    declared_lite = lite if "TikTok Lite" in line or "com.zhiliaoapp.musically.go/" in line else None
    named = [b for b in BUILD.findall(line) if b not in (old, new, declared_lite)]
    if not named:
        return False
    # Retired builds fed into a refusal or substituted in a test record are negative inputs.
    if "/src/test/" not in rel or COMMENT.match(line) or not re.search(r"(?:\.replace|Refusal)\(", line):
        return True
    return any(line.count(f'"{b}"') != named.count(b) for b in named)


SENTENCE = re.compile(r"(?<=[.!?])\s+|</?p>")
INLINE = re.compile(r"(?<!:)//|/\*|(?<!\S)#|<!--")


def in_block(lines: list[str], index: int) -> bool:
    """A block's continuation lines needn't start with a star."""
    for pos in range(index - 1, -1, -1):
        line = lines[pos]
        start = max(line.rfind("/*"), line.rfind("<!--"))
        end = max(line.rfind("*/"), line.rfind("-->"))
        if start >= 0 or end >= 0:
            return start > end
    return False


def wrapped_history(lines: list[str], index: int, old: str, new: str, lite: str | None, rel: str = "") -> bool:
    """Look up to two lines either way in the same comment sentence.

    >>> def past(lines, index):
    ...     return wrapped_history(lines, index, "48.3.2", "48.4.0", None)
    >>> past(["// X.0GSy on", "// 46.2.3, before the change."], 0)
    True
    >>> past(["/* In 46.2.3", " * the button was", " * LX/0GSy;. */"], 2)
    True
    >>> past(["<!-- On 46.2.3", "    LX/0GSy; used #000000. -->"], 1)
    True
    >>> past(["/* On 46.2.3", "   read", "   LX/0GSy; */"], 2)
    True
    >>> past(["// X.0GSy is here.", "// 46.2.3 was different."], 0)
    False
    >>> past(["// 46.2.3 used X.0GSy.", "// Now LX/0abc; is current."], 1)
    False
    >>> past(["// 46.2.3", 'val key = "LX/0abc;"'], 1)
    False
    >>> past(["val enabled = true // On 46.2.3 it read", "// X.0GSy."], 1)
    True
    >>> past(["// On 46.2.3 it took", "// another path. Now X.0abc is current."], 1)
    False
    """
    line = lines[index]
    prose = rel.endswith((".md", ".txt"))
    marker = COMMENT.match(line)
    if not marker and not prose and not in_block(lines, index):
        marker = INLINE.search(line)
        if not marker:
            return False
    start = marker.end() if marker else 0
    parts = SENTENCE.split(line[start:].strip())
    for step in (-1, 1):
        # Only the first sentence can continue from above, and only the
        # last can continue below. Code before an inline note is separate.
        edge = parts[0 if step < 0 else -1]
        if (start and line[:marker.start()].strip() and step < 0) or not (
                TOKEN.search(edge) or ARROW.search(edge) or BUILD.search(edge)):
            continue
        current = line
        for distance in (1, 2):
            pos = index + distance * step
            if not 0 <= pos < len(lines):
                break
            other = lines[pos]
            mark = COMMENT.match(other)
            if not mark and not prose and not in_block(lines, pos):
                mark = INLINE.search(other) if step < 0 else None
                if not mark:
                    break
            note = other[mark.end() if mark else 0:].strip()
            if not note:
                break
            left, right = (other, current) if step < 0 else (current, other)
            if left.rstrip().endswith((".", "!", "?", "*/", "-->")) or re.match(r"\s*(?:/\*|<!--|\*\s*<p>)", right):
                break
            nearby = SENTENCE.split(note)
            fragment = nearby[-1 if step < 0 else 0]
            if any(build not in (old, new, lite) for build in BUILD.findall(fragment)):
                return True
            if len(nearby) > 1 or (mark and other[:mark.start()].strip()):
                break
            current = other
    return False
