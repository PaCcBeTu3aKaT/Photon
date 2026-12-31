"""Build the Twemoji atlas from a checked-out jdecked/twemoji repository.
Usage: python tools/build_emoji_atlas.py /path/to/twemoji
Requires Pillow; the app itself has no Python dependency.
"""
from pathlib import Path
from PIL import Image
import sys
root = Path(__file__).resolve().parents[1]
src = Path(sys.argv[1]) / "assets" / "72x72"
res = root / "core/src/main/resources"
keys = [line.split("\t")[0] for line in (res / "emoji.tsv").read_text().splitlines()]
atlas = Image.new("RGBA", (2048, ((len(keys) + 63) // 64) * 32))
missing = []
for i, key in enumerate(keys):
    variants = [key, key.replace("\ufe0f", "")]
    files = [src / ("-".join(f"{ord(c):x}" for c in value) + ".png") for value in variants]
    image = next((p for p in files if p.is_file()), None)
    if image is None:
        missing.append(i)
        continue
    with Image.open(image) as icon:
        atlas.paste(icon.convert("RGBA").resize((32,32), Image.Resampling.LANCZOS), (i%64*32,i//64*32))
atlas.save(res / "emoji-twemoji.png", optimize=True)
(res / "emoji-twemoji-missing.txt").write_text("\n".join(map(str,missing))+"\n")
print(f"{len(keys)-len(missing)}/{len(keys)} mapped; {len(missing)} Noto fallback")
