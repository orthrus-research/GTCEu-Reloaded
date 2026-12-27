"""Compares the item vertices two runs of the items driver recorded, and names the first that differ.

    python3 tools/item_vertices.py [--tolerance T] A B

A and B are two vertex files, or two folders holding them (item-*vertices*.bin, as in a session's items folder; a folder
must hold the three the driver writes). Drawings are matched by name and vertices are compared by what they mean
(position, colour, texture coordinates and, where the format has them, normal and light), so two vertex formats can be
compared. The first quad, vertex and value that differ are named, or the drawings one run alone has. It ends with status
1 where something differs and 2 where there is nothing sound to compare.

A machine drawn from a mesh differs from a build without one on purpose: the run that draws it so ends its drawing's name
with " (mesh)", and that drawing is left out of both runs, by name, and listed.

Values are compared exactly. With --tolerance, positions and texture coordinates may differ by that much; colours,
normals, light, the number of quads and their order still may not. How many drawings needed it, and the largest
difference accepted, are printed.
"""

from __future__ import annotations

import argparse
import gzip
import struct
import sys
import zlib
from pathlib import Path
from typing import NamedTuple

FILES = 'item*vertices*.bin'
EXPECTED = ('item-vertices.bin', 'item-vertices-addon.bin', 'item-fixtures-vertices.bin')

# the elements of the two formats a version 1 file names, as (usage, type, index, count)
NAMED = {
    'item': (('POSITION', 'FLOAT', 0, 3), ('COLOR', 'UBYTE', 0, 4), ('UV', 'FLOAT', 0, 2),
             ('NORMAL', 'BYTE', 0, 3), ('PADDING', 'BYTE', 0, 1)),
    'block': (('POSITION', 'FLOAT', 0, 3), ('COLOR', 'UBYTE', 0, 4), ('UV', 'FLOAT', 0, 2), ('UV', 'SHORT', 1, 2)),
}
# the values a tolerance covers
TOLERATED = frozenset('xyzuv')
MESHED = ' (mesh)'
TYPES = {'FLOAT': 'f', 'UBYTE': 'B', 'BYTE': 'b', 'USHORT': 'H', 'SHORT': 'h', 'UINT': 'I', 'INT': 'i'}


class Drawing(NamedTuple):
    name: str
    any_order: bool
    elements: tuple
    size: int
    drawn: bytes


def read(path):
    """The drawings of a vertex file, in order."""
    try:
        with gzip.open(path, 'rb') as stream:
            data = stream.read()
        return parse(path, data)
    except (OSError, EOFError, zlib.error, struct.error, IndexError, KeyError) as error:
        raise ValueError(f'{path} is no whole item vertex file: {error!r}') from error


def parse(path, data):
    version = struct.unpack_from('>i', data, 4)[0] if data[:4] == b'GTIV' else None
    if version not in (1, 2):
        raise ValueError(f'{path} is no item vertex file of version 1 or 2')
    at = 8

    def take(layout):
        nonlocal at
        found = struct.unpack_from(layout, data, at)
        at += struct.calcsize(layout)
        return found

    def text():
        length = take('>H')[0]
        return take(f'>{length}s')[0].decode('utf-8')

    drawings = []
    while take('>B')[0]:
        name = text()
        if version == 1:
            any_order, elements = False, NAMED[text()]
        else:
            any_order = take('>?')[0]
            elements = tuple((text(), text(), *take('>BB')) for _ in range(take('>B')[0]))
        size, length = take('>ii')
        drawn = take(f'>{length}s')[0]
        if size <= 0 or length % (4 * size):
            raise ValueError(f'{path} is broken: {name} holds {length} bytes, not whole quads of {size}-byte vertices')
        drawings.append(Drawing(name, any_order, elements, size, drawn))
    if not drawings:
        raise ValueError(f'{path} holds no drawing')
    if len({drawing.name for drawing in drawings}) != len(drawings):
        raise ValueError(f'{path} names a drawing twice')
    return drawings


def values(elements, vertex):
    """What one vertex says, by name; padding says nothing."""
    found = {}
    at = 0
    for usage, kind, index, count in elements:
        layout = f'<{count}{TYPES[kind]}'
        read_ = struct.unpack_from(layout, vertex, at)
        at += struct.calcsize(layout)
        if usage == 'PADDING':
            continue
        if usage == 'POSITION':
            found.update(zip('xyz', read_))
        elif usage == 'COLOR':
            parts = [round(part * 255) if kind == 'FLOAT' else part & 0xFF for part in read_]
            found['colour'] = '#' + bytes(parts).hex()
        elif usage == 'UV' and index == 0:
            found['u'], found['v'] = read_[:2]
        elif usage == 'UV' and index == 1:
            found['lightmap'] = read_
        elif usage == 'NORMAL':
            # as the game packs a float normal into bytes
            found['normal'] = tuple(int(part * 127) if kind == 'FLOAT' else part for part in read_)
        else:
            found[f'{usage.lower()}{index}'] = read_
    return found


def quads(drawing, ordered):
    """The drawing's quads, each the values of its four vertices; sorted by them where their order says nothing."""
    size = drawing.size
    vertices = [values(drawing.elements, drawing.drawn[at:at + size]) for at in range(0, len(drawing.drawn), size)]
    found = [vertices[at:at + 4] for at in range(0, len(vertices), 4)]
    if not ordered:
        found.sort(key=lambda quad: [sorted(vertex.items()) for vertex in quad])
    return found


def same(one, two):
    # not a number is the same value on both sides
    return one == two or (one != one and two != two)


def vertex_difference(one, two, tolerance=0.0, accepted=None):
    for key in [*one, *(key for key in two if key not in one)]:
        if key not in two or key not in one:
            return f'{key} is in the {"first" if key in one else "second"} alone'
        if not same(one[key], two[key]):
            apart = abs(one[key] - two[key]) if key in TOLERATED else None
            # not a number is near nothing
            if apart is None or not apart <= tolerance:
                return f'{key}: {one[key]} against {two[key]}'
            if accepted is not None:
                accepted.append(apart)
    return None


def drawing_difference(one, two, tolerance=0.0, accepted=None):
    if (one.elements, one.drawn) == (two.elements, two.drawn):
        return None
    ordered = not (one.any_order or two.any_order)
    left, right = quads(one, ordered), quads(two, ordered)
    for quad, (first, second) in enumerate(zip(left, right)):
        for vertex, (a, b) in enumerate(zip(first, second)):
            difference = vertex_difference(a, b, tolerance, accepted)
            if difference:
                return f'{one.name}: quad {quad} vertex {vertex} {difference}'
    counts = [sum(map(len, side)) for side in (left, right)]
    if counts[0] != counts[1]:
        return f'{one.name}: {counts[0]} vertices against {counts[1]}'
    return None


def first_difference(left, right, tolerance=0.0, needed=None):
    """What differs first between two lists of drawings, as a sentence, or None.

    needed takes the largest accepted difference of every drawing that is the same only within the tolerance.
    """
    others = {drawing.name: drawing for drawing in right}
    found = None
    for drawing in left:
        if drawing.name in others:
            accepted = []
            difference = drawing_difference(drawing, others[drawing.name], tolerance, accepted)
            if difference:
                found = found or difference
            elif accepted and needed is not None:
                needed[drawing.name] = max(accepted)
    if found:
        return found
    names = {drawing.name for drawing in left}
    alone = [f'in the {side} alone: {", ".join(found)}' for side, found in (
        ('first', [drawing.name for drawing in left if drawing.name not in others]),
        ('second', [drawing.name for drawing in right if drawing.name not in names])) if found]
    if not alone:
        return None
    return f'the {len(names & others.keys())} drawings of both are the same; {"; ".join(alone)}'


def without_meshed(left, right):
    """The two lists without the drawings either run drew from a mesh, and the names left out."""
    meshed = {drawing.name.removesuffix(MESHED) for drawing in [*left, *right] if drawing.name.endswith(MESHED)}
    kept = [[drawing for drawing in side if drawing.name.removesuffix(MESHED) not in meshed] for side in (left, right)]
    return *kept, sorted(meshed)


def pairs(left, right):
    """The files to compare: (name, path, path), a path None where its folder lacks the file."""
    if left.resolve() == right.resolve():
        raise ValueError(f'{left} and {right} are the same: compare two runs')
    if left.is_dir() != right.is_dir():
        raise ValueError(f'{left} and {right} must both be folders or both files')
    if not left.is_dir():
        return [(left.name, left, right)]
    missing = [str(folder / name) for folder in (left, right) for name in EXPECTED if not (folder / name).is_file()]
    if missing:
        raise ValueError(f'missing: {", ".join(missing)}')
    names = sorted({path.name for folder in (left, right) for path in folder.glob(FILES)})
    return [(name, *(folder / name if (folder / name).is_file() else None for folder in (left, right)))
            for name in names]


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('first', type=Path)
    parser.add_argument('second', type=Path)
    parser.add_argument('--tolerance', type=float, default=0.0,
                        help='how far positions and texture coordinates may differ (default: not at all)')
    args = parser.parse_args(argv)
    if not args.tolerance >= 0:
        parser.error('the tolerance is not negative')
    try:
        found = [(name, one and read(one), two and read(two)) for name, one, two in pairs(args.first, args.second)]
    except ValueError as error:
        parser.error(str(error))
    status = 0
    needed = {}
    for name, left, right in found:
        if left is None or right is None:
            difference = f'the {"first" if left is None else "second"} run has no such file'
        else:
            left, right, meshed = without_meshed(left, right)
            if meshed:
                print(f'{name}: {len(meshed)} drawn from a mesh, not compared: {", ".join(meshed)}')
            within = {}
            difference = first_difference(left, right, args.tolerance, within)
            needed.update(((name, drawing), apart) for drawing, apart in within.items())
        if difference:
            status = 1
        print(f'{name}: {difference or f"same, {len(left)} drawings"}')
    if args.tolerance:
        largest = f', the largest difference {max(needed.values())}' if needed else ''
        print(f'{len(needed)} drawings needed the tolerance of {args.tolerance}{largest}')
    return status


if __name__ == '__main__':
    sys.exit(main())
