#!/bin/sh
# Export launcher resources from the original artwork using Inkscape 1.x.
set -eu
cd "$(dirname "$0")/.."
out=app/src/main/res/drawable-xxxhdpi
mkdir -p "$out"
export_art() {
    inkscape tools/launcher.svg --export-id="$1" --export-id-only --export-width="$2" --export-filename="$out/$3.png"
}
export_art legacy 192 icon
export_art foreground 432 bee_foreground
export_art banner 640 banner
export_art mono 432 bee_mono
