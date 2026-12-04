"""Optional font-source preparation, requiring the build-only fonttools package.

The committed static TTF files let the Java baker run without Python. This
script reproduces those files from the upstream variable Inter font.
"""
from pathlib import Path
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

source_directory = Path(__file__).parent / "font-source"
source = TTFont(source_directory / "Inter.ttf")
for name, weight in (("Regular", 400), ("Medium", 500)):
    static = instantiateVariableFont(source, {"wght": weight, "opsz": 14}, inplace=False)
    destination = source_directory / f"Inter-{name}.ttf"
    static.save(destination)
    print(destination)
