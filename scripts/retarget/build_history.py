"""Which version mentions are observations, not the build being updated?"""
import re
from pathlib import Path

VERSION_NAME = r"[0-9]+\.[0-9]+\.[0-9]+"
BUILD = re.compile(r"(?<![\d.])\d{2,3}\.\d{1,2}\.\d{1,2}(?!\d|\.\d)")
COMMENT = re.compile(r"\s*(//|/\*|\*|#|<!--)")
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
