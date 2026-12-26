"""Saved worlds and screenshots as GTCEuR's game tests read them, with nothing beyond the standard library.

- NBT: ``read_nbt`` and ``write_nbt`` turn a tag's bytes into ``Tag`` values and back, keeping every tag's type, so
  a chunk that is read and written again holds the same bytes the game wrote.
- Region files: ``read_chunk`` and ``write_chunk`` read and replace one chunk of an Anvil region (``r.X.Z.mca``).
- Cube regions: ``read_cube`` and ``write_cube`` do the same for one 16x16x16 cube of a cubic world, which Cubature
  saves in ``region3d/X.Y.Z.3dr``; ``is_cubic`` tells which of the two a saved world is.
- Tile entities: ``tile_entity`` finds the one at a position in a chunk or a cube.
- Screenshots: ``read_png`` decodes the 8-bit RGB or RGBA PNG the game saves, and ``brightness`` measures a box of it.
"""
from __future__ import annotations

import gzip
import io
import math
import struct
import time
import zlib
from dataclasses import dataclass
from pathlib import Path
from typing import Any

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY, LONG_ARRAY = range(13)
_SCALAR = {BYTE: '>b', SHORT: '>h', INT: '>i', LONG: '>q', FLOAT: '>f', DOUBLE: '>d'}
SECTOR = 4096
CUBE_SECTOR = 512
CUBES = 4096  # the cubes of one cube region, 16 a side: its header is one int for each


@dataclass
class Tag:
    """One NBT tag: its type and value. A compound's value is a dict of tags by name, a list's is (element type,
    [tags]), an array's a list of ints, a string's a str and a number's a number."""
    type: int
    value: Any

    def __getitem__(self, key):
        return self.value[key] if self.type == COMPOUND else self.value[1][key]

    def get(self, key, default=None):
        return self.value.get(key, default)


def string(text):
    return Tag(STRING, text)


def _read(stream, kind):
    if kind in _SCALAR:
        fmt = _SCALAR[kind]
        return struct.unpack(fmt, stream.read(struct.calcsize(fmt)))[0]
    if kind == BYTE_ARRAY:
        (length,) = struct.unpack('>i', stream.read(4))
        return list(struct.unpack(f'>{length}b', stream.read(length)))
    if kind in (INT_ARRAY, LONG_ARRAY):
        (length,) = struct.unpack('>i', stream.read(4))
        code, size = ('i', 4) if kind == INT_ARRAY else ('q', 8)
        return list(struct.unpack(f'>{length}{code}', stream.read(length * size)))
    if kind == STRING:
        (length,) = struct.unpack('>H', stream.read(2))
        return _decode_mutf8(stream.read(length))
    if kind == LIST:
        element, length = struct.unpack('>bi', stream.read(5))
        return element, [Tag(element, _read(stream, element)) for _ in range(length)]
    if kind == COMPOUND:
        found = {}
        while True:
            (child,) = struct.unpack('>b', stream.read(1))
            if child == END:
                return found
            name = _read(stream, STRING)
            found[name] = Tag(child, _read(stream, child))
    raise ValueError(f'no NBT tag type {kind}')


def _write(stream, tag):
    kind, value = tag.type, tag.value
    if kind in _SCALAR:
        stream.write(struct.pack(_SCALAR[kind], value))
    elif kind == BYTE_ARRAY:
        stream.write(struct.pack(f'>i{len(value)}b', len(value), *value))
    elif kind in (INT_ARRAY, LONG_ARRAY):
        stream.write(struct.pack(f'>i{len(value)}' + ('i' if kind == INT_ARRAY else 'q'), len(value), *value))
    elif kind == STRING:
        raw = _encode_mutf8(value)
        stream.write(struct.pack('>H', len(raw)) + raw)
    elif kind == LIST:
        element, items = value
        stream.write(struct.pack('>bi', element, len(items)))
        for item in items:
            _write(stream, item)
    elif kind == COMPOUND:
        for name, child in value.items():
            stream.write(struct.pack('>b', child.type))
            _write(stream, string(name))
            _write(stream, child)
        stream.write(b'\x00')
    else:
        raise ValueError(f'no NBT tag type {kind}')


def _decode_mutf8(raw):
    """Java's modified UTF-8: NUL as two bytes and characters outside the BMP as surrogate pairs."""
    text = raw.replace(b'\xc0\x80', b'\x00').decode('utf-8', 'surrogatepass')
    return text.encode('utf-16', 'surrogatepass').decode('utf-16')


def _encode_mutf8(text):
    units = text.encode('utf-16-be', 'surrogatepass')
    paired = ''.join(chr(int.from_bytes(units[i:i + 2], 'big')) for i in range(0, len(units), 2))
    return paired.encode('utf-8', 'surrogatepass').replace(b'\x00', b'\xc0\x80')


def read_nbt(raw):
    """(root name, root compound tag) of an uncompressed NBT document."""
    stream = io.BytesIO(raw)
    (kind,) = struct.unpack('>b', stream.read(1))
    if kind != COMPOUND:
        raise ValueError('an NBT document starts with a compound')
    name = _read(stream, STRING)
    return name, Tag(COMPOUND, _read(stream, COMPOUND))


def write_nbt(root, name=''):
    stream = io.BytesIO()
    stream.write(struct.pack('>b', COMPOUND))
    _write(stream, string(name))
    _write(stream, root)
    return stream.getvalue()


def region_of(x, z):
    """The region file name and chunk coordinates of block (x, z)."""
    cx, cz = x >> 4, z >> 4
    return f'r.{cx >> 5}.{cz >> 5}.mca', cx, cz


def _slot(cx, cz):
    return 4 * ((cx & 31) + (cz & 31) * 32)


def read_chunk(region, cx, cz):
    """(root name, root tag) of chunk (cx, cz) in a region file, or None when the region does not hold it."""
    data = Path(region).read_bytes()
    slot = _slot(cx, cz)
    offset = int.from_bytes(data[slot:slot + 3], 'big')
    if offset == 0:
        return None
    start = offset * SECTOR
    length = int.from_bytes(data[start:start + 4], 'big')
    compression, payload = data[start + 4], data[start + 5:start + 4 + length]
    if compression == 2:
        raw = zlib.decompress(payload)
    elif compression == 1:
        raw = gzip.decompress(payload)
    else:
        raise ValueError(f'chunk {cx},{cz} uses compression {compression}')
    return read_nbt(raw)


def write_chunk(region, cx, cz, root, name=''):
    """Replaces chunk (cx, cz) of a region file: in its own sectors when it fits, else in new ones at the end."""
    path = Path(region)
    data = bytearray(path.read_bytes()) if path.exists() else bytearray(2 * SECTOR)
    payload = zlib.compress(write_nbt(root, name))
    body = (len(payload) + 1).to_bytes(4, 'big') + b'\x02' + payload
    sectors = math.ceil(len(body) / SECTOR)
    if sectors > 255:
        raise ValueError(f'chunk {cx},{cz} needs {sectors} sectors, more than a region file can name')
    slot = _slot(cx, cz)
    offset, count = int.from_bytes(data[slot:slot + 3], 'big'), data[slot + 3]
    if offset == 0 or sectors > count:
        offset = math.ceil(len(data) / SECTOR)
    end = (offset + sectors) * SECTOR
    if len(data) < end:
        data.extend(b'\x00' * (end - len(data)))
    data[offset * SECTOR:end] = body + b'\x00' * (sectors * SECTOR - len(body))
    data[slot:slot + 4] = offset.to_bytes(3, 'big') + bytes([sectors])
    data[SECTOR + slot:SECTOR + slot + 4] = int(time.time()).to_bytes(4, 'big')
    path.write_bytes(bytes(data))


def is_cubic(world):
    """Whether a saved world is a cubic one: it has a region3d folder, where a column world has region."""
    return (Path(world) / 'region3d').is_dir()


def cube_region_of(x, y, z):
    """The cube region file name and cube coordinates of block (x, y, z)."""
    cx, cy, cz = x >> 4, y >> 4, z >> 4
    return f'{cx >> 4}.{cy >> 4}.{cz >> 4}.3dr', cx, cy, cz


def _cube_id(cx, cy, cz):
    return ((cx & 15) << 8) | ((cy & 15) << 4) | (cz & 15)


def _overflow(region, cx, cy, cz):
    """The file a cube too large for its region is saved in, alone: <region>.ext/<the cube's number>."""
    region = Path(region)
    return region.with_name(region.name + '.ext') / str(_cube_id(cx, cy, cz))


def _cube_entry(data, cx, cy, cz):
    """(first sector, sectors) of a cube in a cube region's bytes; (0, 0) when the region does not hold it."""
    slot = 4 * _cube_id(cx, cy, cz)
    packed = int.from_bytes(data[slot:slot + 4], 'big')
    return packed >> 8, packed & 255


def read_cube(region, cx, cy, cz):
    """(root name, root tag) of cube (cx, cy, cz) in a cube region file, or None when nothing holds it. A cube region
    starts with one int for each cube, its first sector and its sectors, of 512 bytes; the cube is its length and
    then its NBT, gzipped. A cube of more than 255 sectors is a file of its own beside the region."""
    path = Path(region)
    data = path.read_bytes() if path.exists() else b''
    offset, count = _cube_entry(data, cx, cy, cz)
    if offset == 0 and count == 0:
        overflow = _overflow(path, cx, cy, cz)
        return read_nbt(gzip.decompress(overflow.read_bytes())) if overflow.exists() else None
    start = offset * CUBE_SECTOR
    length = int.from_bytes(data[start:start + 4], 'big')
    if offset < CUBES * 4 // CUBE_SECTOR or length > count * CUBE_SECTOR - 4 or start + 4 + length > len(data):
        raise ValueError(f'{path} is damaged at cube {cx},{cy},{cz}: {length} bytes in {count} sectors from {offset}')
    return read_nbt(gzip.decompress(data[start + 4:start + 4 + length]))


def write_cube(region, cx, cy, cz, root, name=''):
    """Replaces cube (cx, cy, cz) of a cube region file: in its own sectors when it fits, else in new ones at the
    end, with the sectors it leaves zeroed as the game leaves them."""
    path = Path(region)
    header = CUBES * 4
    data = bytearray(path.read_bytes()) if path.exists() else bytearray(header)
    payload = gzip.compress(write_nbt(root, name), mtime=0)
    body = len(payload).to_bytes(4, 'big') + payload
    sectors = math.ceil(len(body) / CUBE_SECTOR)
    if sectors > 255:
        raise ValueError(f'cube {cx},{cy},{cz} needs {sectors} sectors, more than a cube region can name: the game '
                         f'saves such a cube in {_overflow(path, cx, cy, cz)}, which is not written here')
    offset, count = _cube_entry(data, cx, cy, cz)
    if (offset or count) and offset < header // CUBE_SECTOR:
        raise ValueError(f'{path} is damaged at cube {cx},{cy},{cz}: {count} sectors from {offset}, in the header')
    old, old_end = offset * CUBE_SECTOR, min((offset + count) * CUBE_SECTOR, len(data))
    if old < old_end:
        data[old:old_end] = bytes(old_end - old)
    if offset == 0 or sectors > count:
        offset = math.ceil(max(len(data), header) / CUBE_SECTOR)
    end = (offset + sectors) * CUBE_SECTOR
    if len(data) < end:
        data.extend(bytes(end - len(data)))
    data[offset * CUBE_SECTOR:offset * CUBE_SECTOR + len(body)] = body
    slot = 4 * _cube_id(cx, cy, cz)
    data[slot:slot + 4] = ((offset << 8) | sectors).to_bytes(4, 'big')
    path.write_bytes(bytes(data))
    _overflow(path, cx, cy, cz).unlink(missing_ok=True)  # the region's cube is the one the game reads


def tile_entity(chunk_root, x, y, z):
    """The tile entity at (x, y, z) in the root tag of a chunk or of a cube, or None."""
    for entity in chunk_root['Level']['TileEntities'].value[1]:
        if (entity['x'].value, entity['y'].value, entity['z'].value) == (x, y, z):
            return entity
    return None


def read_png(path):
    """(width, height, rows) of an 8-bit, non-interlaced RGB or RGBA PNG; each row is bytes of RGB(A) samples."""
    data = Path(path).read_bytes()
    if data[:8] != b'\x89PNG\r\n\x1a\n':
        raise ValueError(f'{path} is not a PNG')
    at, idat, header = 8, bytearray(), None
    while at < len(data):
        (length,) = struct.unpack('>I', data[at:at + 4])
        kind, body = data[at + 4:at + 8], data[at + 8:at + 8 + length]
        if kind == b'IHDR':
            header = struct.unpack('>IIBBBBB', body)
        elif kind == b'IDAT':
            idat += body
        at += 12 + length
    if header is None:
        raise ValueError(f'{path} has no IHDR')
    width, height, depth, colour, _, _, interlace = header
    if depth != 8 or colour not in (2, 6) or interlace:
        raise ValueError(f'{path}: only 8-bit non-interlaced RGB or RGBA PNGs are read')
    channels = 3 if colour == 2 else 4
    stride = width * channels
    raw = zlib.decompress(bytes(idat))
    rows, previous = [], bytearray(stride)
    for row in range(height):
        start = row * (stride + 1)
        kind, line = raw[start], bytearray(raw[start + 1:start + 1 + stride])
        for i in range(stride):
            left = line[i - channels] if i >= channels else 0
            up = previous[i]
            corner = previous[i - channels] if i >= channels else 0
            if kind == 1:
                line[i] = (line[i] + left) & 255
            elif kind == 2:
                line[i] = (line[i] + up) & 255
            elif kind == 3:
                line[i] = (line[i] + (left + up) // 2) & 255
            elif kind == 4:
                guess = left + up - corner
                pa, pb, pc = abs(guess - left), abs(guess - up), abs(guess - corner)
                line[i] = (line[i] + (left if pa <= pb and pa <= pc else up if pb <= pc else corner)) & 255
        rows.append(bytes(line))
        previous = line
    return width, height, [row if channels == 3 else bytes(b for i, b in enumerate(row) if i % 4 != 3) for row in rows]


def brightness(path, box=(0.3, 0.3, 0.7, 0.7)):
    """The mean and the 95th-percentile luma (0-255) of a box of a screenshot, given as fractions of its size."""
    width, height, rows = read_png(path)
    left, top, right, bottom = (int(box[0] * width), int(box[1] * height), int(box[2] * width),
                                int(box[3] * height))
    values = []
    for row in rows[top:bottom]:
        for x in range(left, right, 2):
            r, g, b = row[3 * x:3 * x + 3]
            values.append((299 * r + 587 * g + 114 * b) // 1000)
    values.sort()
    return {'mean': sum(values) / len(values), 'p95': values[int(0.95 * (len(values) - 1))], 'samples': len(values)}
