"""Saved worlds and screenshots as GTCEuR's game tests read them, with nothing beyond the standard library.

- NBT: ``read_nbt`` and ``write_nbt`` turn a tag's bytes into ``Tag`` values and back, keeping every tag's type, so
  a chunk that is read and written again holds the same bytes the game wrote.
- Region files: ``read_chunk`` and ``write_chunk`` read and replace one chunk of an Anvil region (``r.X.Z.mca``).
- Cube regions: ``read_cube`` and ``write_cube`` do the same for one 16x16x16 cube of a cubic world saved as
  ``region3d/X.Y.Z.3dr``.
- Cubature's region storage: ``read_stored_cube`` and ``write_stored_cube`` do the same for one cube of a world saved
  as ``cubature:regions`` (``cubes/X.Y.Z.region`` beside ``regions.manifest``), in OrthLib's region storage format 1.1.
  ``world_layout`` tells which of the three a saved world is.
- Tile entities: ``tile_entity`` finds the one at a position in a chunk or a cube.
- Screenshots: ``read_png`` decodes the 8-bit RGB or RGBA PNG the game saves, and ``brightness`` measures a box of it.
"""
from __future__ import annotations

import gzip
import hashlib
import io
import math
import os
import struct
import time
import zlib
from compression import zstd
from contextlib import contextmanager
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


def world_layout(world):
    """How a saved dimension keeps its blocks, from what its folder holds: 'cubature:regions', 'region3d' or
    'region' (Anvil). A folder that holds none of them is refused."""
    world = Path(world)
    if (world / 'regions.manifest').is_file():
        return 'cubature:regions'
    for name in ('region3d', 'region'):
        if (world / name).is_dir():
            return name
    found = sorted(p.name for p in world.iterdir()) if world.is_dir() else []
    raise ValueError(f'{world} is saved in no layout read here (cubature:regions, region3d or region): '
                     f'it holds {found}')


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


# Cubature's region storage, OrthLib's format 1.1 (docs/region-storage-format.md there): all little-endian, every
# structure under a CRC32C. Only a group its writer closed cleanly is read or written here, so that no round is ever
# left to decide.
UNIT = 64          # offsets in a region file count these bytes
DATA_START = 8192  # the two 4 KiB root slots come first
PAGE = 800         # an index page: a 32 byte header and 64 entries of 12
_CRC32C = []
for _byte in range(256):
    for _ in range(8):
        _byte = (_byte >> 1) ^ (0x82F63B78 if _byte & 1 else 0)
    _CRC32C.append(_byte)


def crc32c(*parts):
    """CRC-32C (Castagnoli) of the parts one after another."""
    crc = 0xFFFFFFFF
    for part in parts:
        for byte in part:
            crc = _CRC32C[(crc ^ byte) & 255] ^ (crc >> 8)
    return crc ^ 0xFFFFFFFF


def seal(block, at):
    """A structure with its CRC32C written at offset ``at``, computed with that field read as zero."""
    block = bytearray(block)
    block[at:at + 4] = bytes(4)
    struct.pack_into('<I', block, at, crc32c(block))
    return bytes(block)


def _slot_block(data, slot, magic):
    """The structure of one 4 KiB slot of a manifest or a region file, or None when the slot holds no whole one."""
    block = bytes(data[4096 * slot:4096 * (slot + 1)])
    if len(block) < 128 or block[:4] != magic:
        return None
    (major, _, length, crc) = struct.unpack_from('<HHII', block, 4)
    if major != 1 or not 128 <= length <= len(block):
        return None
    block = block[:length]
    return block if struct.unpack_from('<I', seal(block, 12), 12)[0] == crc else None


@dataclass
class _Manifest:
    block: bytes       # the current slot's bytes
    sequence: int
    reservation: int   # every epoch below it may have been used
    store: int         # the position of the cube store in the store list
    aborted: list      # [start, end) epoch ranges whose roots are void
    session: int       # the tag of the writer session that the next epoch belongs to


def _manifest(folder):
    path = Path(folder) / 'regions.manifest'
    data = path.read_bytes()
    slots = [b for b in (_slot_block(data, slot, b'OSMF') for slot in (0, 1)) if b is not None]
    if not slots:
        raise ValueError(f'{path} is damaged: neither slot holds a manifest')
    block = max(slots, key=lambda b: struct.unpack_from('<Q', b, 16)[0])
    (incompat,) = struct.unpack_from('<Q', block, 40)
    (reservation, decided) = struct.unpack_from('<QQ', block, 64)
    owner = block[81:81 + block[80]].decode('utf-8', 'replace')
    if owner != 'cubature:regions' or incompat != 1:
        raise ValueError(f'{path} is of a layout not read here: owner {owner!r}, incompatible features {incompat:#x}')
    if decided != reservation:
        raise ValueError(f'{path}: the storage was not closed cleanly (a round may be undecided); open and stop the '
                         'game on this world first')
    stores, dictionaries = block[144], block[145]
    (aborted, sessions) = struct.unpack_from('<HH', block, 146)
    names = [block[160 + 32 * i:176 + 32 * i].rstrip(b'\0') for i in range(stores)]
    if b'cubes' not in names or not sessions:
        raise ValueError(f'{path} lists no cube store or no writer session')
    store = names.index(b'cubes')
    descriptor = block[176 + 32 * store:184 + 32 * store]
    if descriptor != b'cube' + bytes([3, 4, 1, 6]):
        raise ValueError(f'{path}: the cube store is of a layout not read here ({descriptor.hex()})')
    at = 160 + 32 * stores + 44 * dictionaries
    ranges = [struct.unpack_from('<QQ', block, at + 16 * i) for i in range(aborted)]
    (_, tag) = struct.unpack_from('<QQ', block, at + 16 * aborted + 16 * (sessions - 1))
    return _Manifest(block, struct.unpack_from('<Q', block, 16)[0], reservation, store, ranges, tag)


@dataclass
class _StoredCube:
    manifest: _Manifest
    data: bytes           # the region file
    root: bytes           # its current root
    page: int             # the page and the entry of the cube
    entry: int
    index: bytes          # that page
    record: bytes         # the record's header and stored payload
    dictionary: bytes     # the dictionary it was written against, or b''


def _stored_cube(region, cx, cy, cz):
    """The cube's place in a region file, checked, or None when the storage does not hold it."""
    path = Path(region)
    folder = path.parent.parent
    manifest = _manifest(folder)
    if not path.exists():
        return None
    data = path.read_bytes()
    at = (cx >> 4, cy >> 4, cz >> 4)
    roots = []
    for slot in (0, 1):
        root = _slot_block(data, slot, b'OSRT')
        if root is None:
            continue
        (sequence, epoch, incompat) = struct.unpack_from('<QQQ', root, 16)
        (files,) = struct.unpack_from('<I', root, 112)
        if (incompat or root[56:72] != manifest.block[24:40] or root[72:80] != b'cube' + bytes([3, 4, 1, 6])
                or struct.unpack_from('<iii', root, 80) != at):
            raise ValueError(f'{path} is not a cube region of this storage at {at}')
        if files and any(start <= epoch < end for start, end in manifest.aborted):
            continue
        if epoch >= manifest.reservation:
            raise ValueError(f'{path} holds a root its manifest never issued (epoch {epoch})')
        roots.append((sequence, root))
    if not roots:
        raise ValueError(f'{path} is damaged: neither slot holds a root')
    root = max(roots)[1]
    x, y, z = cx & 15, cy & 15, cz & 15
    page = ((x >> 2) << 4) | ((y >> 2) << 2) | (z >> 2)
    entry = ((x & 3) << 4) | ((y & 3) << 2) | (z & 3)
    (offset, crc, _) = struct.unpack_from('<III', root, 128 + 12 * page)
    if offset == 0:
        return None
    index = data[offset * UNIT:offset * UNIT + PAGE]
    if (len(index) != PAGE or index[:4] != b'OSIX' or struct.unpack_from('<H', index, 4)[0] != page
            or struct.unpack_from('<I', index, 28)[0] != crc or seal(index, 28) != index):
        raise ValueError(f'{path}: index page {page} fails its check')
    (offset, length, sequence) = struct.unpack_from('<III', index, 32 + 12 * entry)
    if offset == 0:
        return None
    record = data[offset * UNIT:offset * UNIT + length]
    damaged = f'{path}: the record of cube {cx},{cy},{cz} fails its check'
    if (length < 32 or len(record) != length or record[:4] != b'OSRC'
            or struct.unpack_from('<I', record, 28)[0] != crc32c(record[:28], record[32:])
            or struct.unpack_from('<H', record, 6)[0] != (x << 8 | y << 4 | z)
            or struct.unpack_from('<I', record, 8)[0] != length - 32
            or struct.unpack_from('<I', record, 16)[0] != sequence
            or struct.unpack_from('<I', record, 24)[0]):
        raise ValueError(damaged)
    dictionary = b''
    if record[5]:
        table = 128 + 12 * struct.unpack_from('<H', root, 108)[0]
        listed = {root[at]: root[at + 4:at + 44] for at in range(table, table + 44 * root[110], 44)}
        if record[5] not in listed:
            raise ValueError(f'{damaged}: its root lists no dictionary {record[5]}')
        (size, _, digest) = struct.unpack('<II32s', listed[record[5]])
        copy = folder / 'region-dicts' / f'{digest.hex()}.dict'
        dictionary = copy.read_bytes() if copy.exists() else b''
        if len(dictionary) != size or hashlib.sha256(dictionary).digest() != digest:
            raise ValueError(f'{copy} is missing or is not the dictionary the region names')
    return _StoredCube(manifest, data, root, page, entry, index, record, dictionary)


def read_stored_cube(region, cx, cy, cz):
    """(root name, root tag) of cube (cx, cy, cz) in a cube region file of Cubature's region storage, or None when the
    storage does not hold it."""
    cube = _stored_cube(region, cx, cy, cz)
    if cube is None:
        return None
    codec, payload = cube.record[4], cube.record[32:]
    (size,) = struct.unpack_from('<I', cube.record, 12)
    if size > struct.unpack_from('<I', cube.root, 96)[0]:
        raise ValueError(f'{region}: cube {cx},{cy},{cz} claims {size} bytes, over the store\'s limit')
    if codec == 0:
        raw, whole = payload, True
    elif codec in (1, 2):
        if codec == 1:
            inflater = (zlib.decompressobj(-15, zdict=cube.dictionary[-32768:]) if cube.dictionary
                        else zlib.decompressobj(-15))
        else:
            inflater = zstd.ZstdDecompressor(zstd.ZstdDict(cube.dictionary) if cube.dictionary else None)
        try:
            raw = inflater.decompress(payload, size + 1)
        except (zlib.error, zstd.ZstdError) as error:
            raise ValueError(f'{region}: cube {cx},{cy},{cz} does not decode: {error}') from error
        whole = inflater.eof and not inflater.unused_data
    else:
        raise ValueError(f'{region}: cube {cx},{cy},{cz} is of codec {codec}, which is not read here')
    if not whole or len(raw) != size:
        raise ValueError(f'{region}: cube {cx},{cy},{cz} does not decode to its {size} bytes')
    return read_nbt(raw)


@contextmanager
def _writer_lock(folder):
    """The storage's process lock, which the game holds while it has the dimension open."""
    import fcntl
    with open(Path(folder) / 'regions.lock', 'a+b') as lock:
        try:
            fcntl.lockf(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError as error:
            raise ValueError(f'{folder} is open in another process') from error
        yield


def _write_at(path, offset, block):
    with open(path, 'r+b') as file:
        file.seek(offset)
        file.write(block)
        file.flush()
        os.fsync(file.fileno())


def write_stored_cube(region, cx, cy, cz, root, name=''):
    """Replaces cube (cx, cy, cz), which the storage must already hold, as one round of one file. The record and its
    index page are appended, so that nothing the current root names is overwritten, and are deflated (codec 1, which
    the game reads beside zstd) against the dictionary the old record named. The manifest takes the round's epoch
    first: a stop at any point leaves the cube as it was or as written."""
    path = Path(region)
    folder = path.parent.parent
    with _writer_lock(folder):
        cube = _stored_cube(path, cx, cy, cz)
        if cube is None:
            raise ValueError(f'{path} holds no cube {cx},{cy},{cz} to replace')
        manifest = cube.manifest
        epoch = manifest.reservation
        sequence = struct.unpack_from('<Q', cube.root, 16)[0] + 1
        low, low_epoch = sequence & 0xFFFFFFFF, epoch & 0xFFFFFFFF

        raw = write_nbt(root, name)
        (max_record, max_raw) = struct.unpack_from('<II', cube.root, 92)
        deflate = (zlib.compressobj(6, wbits=-15, zdict=cube.dictionary[-32768:]) if cube.dictionary
                   else zlib.compressobj(6, wbits=-15))
        codec, slot, payload = 1, cube.record[5], deflate.compress(raw) + deflate.flush()
        if len(payload) >= len(raw):
            codec, slot, payload = 0, 0, raw
        if len(raw) > max_raw or len(payload) + 32 > max_record:
            raise ValueError(f'cube {cx},{cy},{cz} is over the store\'s size limits')
        header = struct.pack('<4sBBHIIIII', b'OSRC', codec, slot, struct.unpack_from('<H', cube.record, 6)[0],
                             len(payload), len(raw), low, low_epoch, 0)
        record = header + struct.pack('<I', crc32c(header, payload)) + payload

        start = math.ceil(len(cube.data) / UNIT)
        page_at = start + math.ceil(len(record) / UNIT)
        end = page_at + math.ceil(PAGE / UNIT)
        index = bytearray(cube.index)
        struct.pack_into('<IIII', index, 8, low, low_epoch, struct.unpack_from('<I', index, 16)[0], 0)
        struct.pack_into('<III', index, 32 + 12 * cube.entry, start, len(record), low)
        index = seal(index, 28)
        data = bytearray((end - start) * UNIT)
        data[:len(record)] = record
        data[(page_at - start) * UNIT:(page_at - start) * UNIT + PAGE] = index

        new_root = bytearray(cube.root)
        struct.pack_into('<QQ', new_root, 16, sequence, epoch)
        struct.pack_into('<I', new_root, 100, end)
        digest = crc32c(struct.pack('<Biii', manifest.store, cx >> 4, cy >> 4, cz >> 4))
        struct.pack_into('<IIQ', new_root, 112, 1, digest, manifest.session)
        struct.pack_into('<III', new_root, 128 + 12 * cube.page, page_at, struct.unpack_from('<I', index, 28)[0], low)

        new_manifest = bytearray(manifest.block)
        struct.pack_into('<Q', new_manifest, 16, manifest.sequence + 1)
        struct.pack_into('<QQ', new_manifest, 64, epoch + 1, epoch + 1)
        _write_at(folder / 'regions.manifest', 4096 * ((manifest.sequence + 1) & 1),
                  seal(new_manifest, 12).ljust(4096, b'\0'))
        _write_at(path, start * UNIT, data)
        _write_at(path, 4096 * (sequence & 1), seal(new_root, 12).ljust(4096, b'\0'))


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
