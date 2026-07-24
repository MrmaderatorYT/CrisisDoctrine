"""
The Crisis Doctrine palette.

Recovered by sampling the 34 shipped PNGs in app/src/main/res/drawable-nodpi, whose original
generator was lost before this repository existed. Every colour below appears in that art, so
anything generated from this palette sits alongside the legacy sprites without clashing.

Each colour is bound to a single character so sprites can be authored as text grids (see
tools/grids/). The character is part of the file format: renaming one silently rewrites every
grid that used it, so append new colours rather than reassigning letters.
"""

# Character -> #RRGGBB. '.' is reserved for transparency and must not be bound to a colour.
PALETTE = {
    # Ink and shadow
    "K": "#1F1D1B",  # outline black, the single most used colour in the icon set
    "k": "#3A3A38",  # iron shadow
    "N": "#20263B",  # night blue
    "B": "#241B12",  # deep umber
    "b": "#322820",  # umber

    # Stone, metal, uniform
    "S": "#4A545F",  # slate
    "s": "#6E7B8A",  # slate light
    "G": "#9AA0A6",  # steel grey
    "D": "#5F5B54",  # stone dark
    "d": "#6B6660",  # stone
    "t": "#8A857D",  # stone light

    # Paper, bone, sand
    "W": "#F2F0E8",  # bone white
    "P": "#E8DAB0",  # parchment
    "p": "#D9C8A0",  # parchment shadow
    "A": "#C0A878",  # sand
    "a": "#8A7A50",  # khaki

    # The signature accent: gold. Used for authority, level, selection.
    "Y": "#F2C14E",
    "y": "#C98F2A",

    # Alarm
    "O": "#E67E22",  # ember
    "R": "#C0392B",  # blood red
    "r": "#D9435F",  # crisis red

    # Land
    "V": "#6B8E4E",  # moss
    "v": "#4F6B3A",  # olive
    "g": "#43663A",  # olive dark
    "E": "#2E5B33",  # forest

    # Water and sky
    "U": "#9DBFD4",  # sky
    "u": "#A8C8DA",  # sky light
    "Q": "#5B7FA6",  # steel blue
    "q": "#4E7A96",  # steel blue dark
    "I": "#E8EEF2",  # ice
    "i": "#F0F4F6",  # highlight

    # Leather and skin, for portraits
    "L": "#8A5A2B",  # leather
    "l": "#8A5A3A",  # leather light
    "m": "#5A4632",  # leather dark
    "F": "#E8B88A",  # skin light
    "f": "#C8966E",  # skin mid
}

TRANSPARENT = "."

# Nearest-neighbour scale factors the shipped art was rendered at. Icons are 16x16 at x8 and
# region scenes 32x20 at x6; both are kept so regenerated art matches the originals byte for byte
# in geometry, and so nothing has to be re-cropped in layouts.
SCALE_ICON = 8
SCALE_SCENE = 6

ICON_SIZE = (16, 16)
SCENE_SIZE = (32, 20)


def rgba(char):
    """Palette character -> (r, g, b, a). Unknown characters are treated as transparent."""
    if char == TRANSPARENT:
        return (0, 0, 0, 0)
    value = PALETTE.get(char)
    if value is None:
        return (0, 0, 0, 0)
    return (int(value[1:3], 16), int(value[3:5], 16), int(value[5:7], 16), 255)


def nearest_char(pixel):
    """
    (r, g, b, a) -> the palette character closest to it, or '.' when transparent.

    Used only when importing legacy PNGs, where colours are already exact palette members; the
    nearest-match fallback exists so a stray anti-aliased pixel snaps to something sensible
    instead of aborting the import.
    """
    r, g, b, a = pixel
    if a <= 8:
        return TRANSPARENT
    best, best_distance = TRANSPARENT, None
    for char, value in PALETTE.items():
        pr = int(value[1:3], 16)
        pg = int(value[3:5], 16)
        pb = int(value[5:7], 16)
        distance = (pr - r) ** 2 + (pg - g) ** 2 + (pb - b) ** 2
        if best_distance is None or distance < best_distance:
            best, best_distance = char, distance
    return best
