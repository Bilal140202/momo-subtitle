#!/usr/bin/env python3
"""Write the launcher icon from one 512x512 PNG.

The launcher icon is three layers (background, foreground, monochrome) at five
densities, fifteen files, which is why changing it used to mean a hunt through
the tree. This script is the single place: give it one square image and it
writes every layer, so a new icon is one command.

    python3 tools/icon/make_icon.py path/to/mark-512.png

The mark is drawn inside the 66% safe zone the launcher crops to, and the
background is the ink field. The monochrome layer is the mark flattened to one
colour, which is what Android's themed icons tint.

Needs Pillow: pip install pillow
"""
import os
import sys

from PIL import Image

SIZES = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
RES = os.path.join(os.path.dirname(__file__), '..', '..', 'app', 'src', 'main', 'res')
INK = (20, 20, 22, 255)


def load(path):
    mark = Image.open(path).convert('RGBA')
    side = max(mark.size)
    square = Image.new('RGBA', (side, side), (0, 0, 0, 0))
    square.paste(mark, ((side - mark.width) // 2, (side - mark.height) // 2))
    return square


def foreground(mark, size):
    inner = int(size * 0.66)
    out = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    scaled = mark.resize((inner, inner), Image.LANCZOS)
    off = (size - inner) // 2
    out.paste(scaled, (off, off), scaled)
    return out


def monochrome(mark, size):
    layer = foreground(mark, size)
    flat = Image.new('RGBA', layer.size, (0, 0, 0, 0))
    alpha = layer.split()[3]
    white = Image.new('RGBA', layer.size, (255, 255, 255, 255))
    flat.paste(white, (0, 0), alpha)
    return flat


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    mark = load(sys.argv[1])
    for bucket, size in SIZES.items():
        folder = os.path.join(RES, f'mipmap-{bucket}')
        os.makedirs(folder, exist_ok=True)
        background = Image.new('RGBA', (size, size), INK)
        background.save(os.path.join(folder, 'ic_launcher_background.png'))
        fg = foreground(mark, size)
        fg.save(os.path.join(folder, 'ic_launcher_foreground.png'))
        monochrome(mark, size).save(os.path.join(folder, 'ic_launcher_monochrome.png'))
        flat = background.copy()
        flat.paste(fg, (0, 0), fg)
        flat.save(os.path.join(folder, 'ic_launcher.png'))
        flat.save(os.path.join(folder, 'ic_launcher_round.png'))
        print(f'mipmap-{bucket}: {size}px')


if __name__ == '__main__':
    main()
