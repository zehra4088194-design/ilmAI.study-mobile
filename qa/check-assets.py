"""Validate the Gradle bootstrap and offline project assets without using the network."""
import hashlib
from pathlib import Path, PurePosixPath
import re
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
checksums = {
    "gradle/wrapper/gradle-wrapper.jar": "81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f",
    "lessons/plants.zip": "edbfb683b34efe38fa3070fc7b5c5d1b4a486e63b1c0b36956d301a2ca785dd0",
    "lessons/plants-runtime.zip": "52eeb8e6d1e0619c1d47661e9b87a8d50860e836310c5fd8a2fc41b120508874",
    "lessons/space-exploration.zip": "02861dc332fe0248f100a22c5659348ef07fe4c606cc8095155afd7e897d3112",
}
files = {}
for name, expected in checksums.items():
    path = root / name
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise SystemExit("Checksum mismatch for " + name)
    with ZipFile(path) as z:
        if z.testzip():
            raise SystemExit("Corrupt archive " + name)
        if path.suffix == ".jar":
            continue
        for entry in z.namelist():
            asset = PurePosixPath(entry)
            if (entry in files or ".." in asset.parts or "\\" in entry or not entry.startswith(
                    ("project-experiences/plants/", "project-experiences/space-exploration/"))
                    or asset.suffix not in {".html", ".js", ".css"}):
                raise SystemExit("Unexpected asset " + entry)
            files[entry] = z.read(entry)
for slug in ("plants", "space-exploration"):
    document = files["project-experiences/" + slug + "/index.html"].decode()
    references = re.findall(r'(?:src|href)="/(project-experiences/[^"]+)"', document)
    if not references or any(ref not in files for ref in references):
        raise SystemExit("Missing dependencies for " + slug)
print("Gradle wrapper and", len(files), "local project assets verified.")

import json
assets = root / "app/src/main/assets"
codex = json.loads((assets / "codex.json").read_text(encoding="utf8"))
plants = json.loads((assets / "plant.json").read_text(encoding="utf8"))
assert len(codex) >= 454 and len({entry["id"] for entry in codex}) == len(codex)
assert all(entry.get("title") and entry.get("body") for entry in codex)
assert len(plants["curves"]) == 4
assert len(plants["viva"]) == 5
for quiz in plants["viva"]:
    assert len(quiz) == 5
    for question in quiz:
        assert 0 <= question["correct"] < len(question["options"])
        assert all(question["q"].get(language) for language in ("en", "ur"))
assert not list(assets.rglob("*.html"))
print("Native lab datasets verified.")

# SoundPool decodes each short sample into memory before playback.
import wave
for sample in ("motor", "pickup", "collision", "boost", "finish"):
    path = root / "app/src/main/res/raw" / f"race_{sample}.wav"
    with wave.open(str(path), "rb") as audio:
        assert audio.getnchannels() == 1 and audio.getsampwidth() == 2, path
        assert audio.getframerate() == 22050 and 0 < audio.getnframes() <= 22050, path
        data = audio.readframes(audio.getnframes())
        assert len(data) == audio.getnframes() * 2 and any(data), path
print("Redline audio samples verified.")

atlas = json.loads((assets / "atlas.json").read_text(encoding="utf8"))["items"]
craft = [x for x in atlas if "launch" in x]
assert len(craft) >= 133 and len({x["id"] for x in craft}) == len(craft)
tracks = [x for x in craft if "escape" in x]
assert len(tracks) == 5
for item in tracks:
    points = item["track"]
    assert all(p[0] < q[0] for p, q in zip(points,points[1:]))
    assert abs(sum(v*v for v in points[-1][1:])**0.5 - item["escape"]["r"]) < .001
    assert abs(sum(v*v for v in points[0][1:])**0.5 - 1) < .05
print("Spacecraft catalogue and five mission tracks verified.")
