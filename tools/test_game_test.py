"""Tests of the game tests' own logic: NBT, region files of each kind of world, screenshots, command lines, sessions
and the drive inbox."""
import gzip
import hashlib
import json
import os
import struct
import sys
import tempfile
import threading
import time
import unittest
import zlib
from compression import zstd
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import game_test  # noqa: E402
import gt_session  # noqa: E402
import gt_world  # noqa: E402
from gt_world import BYTE, COMPOUND, INT, INT_ARRAY, LIST, LONG, STRING, Tag  # noqa: E402


def chunk(x, z, entities, version=3):
    entity_tags = [Tag(COMPOUND, {'id': Tag(STRING, 'gregtech:machine'), 'x': Tag(INT, ex), 'y': Tag(INT, ey),
                                  'z': Tag(INT, ez), 'MetaId': Tag(STRING, meta)}) for ex, ey, ez, meta in entities]
    return Tag(COMPOUND, {
        'DataVersion': Tag(INT, 1343),
        'ForgeDataVersion': Tag(COMPOUND, {'gregtech': Tag(INT, version)}),
        'Level': Tag(COMPOUND, {'xPos': Tag(INT, x >> 4), 'zPos': Tag(INT, z >> 4),
                                'TileEntities': Tag(LIST, (COMPOUND, entity_tags)),
                                'Entities': Tag(LIST, (0, [])), 'HeightMap': Tag(INT_ARRAY, list(range(256)))}),
    })


def cube(x, y, z, entities, version=3):
    """A cube as Cubature saves it: the versions at the root as in a chunk, the cube's own position in Level."""
    root = chunk(x, z, entities, version)
    del root['Level'].value['xPos'], root['Level'].value['zPos'], root['Level'].value['HeightMap']
    root['Level'].value.update({'x': Tag(INT, x >> 4), 'y': Tag(INT, y >> 4), 'z': Tag(INT, z >> 4), 'v': Tag(BYTE, 1)})
    return root


def cube_entry(region, cx, cy, cz):
    """(first sector, sectors) of a cube, from the region's header."""
    slot = 4 * (((cx & 15) << 8) | ((cy & 15) << 4) | (cz & 15))
    packed = int.from_bytes(Path(region).read_bytes()[slot:slot + 4], 'big')
    return packed >> 8, packed & 255


def png(path, width, height, pixel, filter_kind=0, alpha=False):
    channels = 4 if alpha else 3
    raw = bytearray()
    previous = bytes(width * channels)
    for y in range(height):
        line = bytearray()
        for x in range(width):
            line += bytes(pixel(x, y)) + (b'\xff' if alpha else b'')
        if filter_kind == 1:
            encoded = bytes((line[i] - (line[i - channels] if i >= channels else 0)) & 255 for i in range(len(line)))
        elif filter_kind == 2:
            encoded = bytes((line[i] - previous[i]) & 255 for i in range(len(line)))
        else:
            encoded = bytes(line)
        raw += bytes([filter_kind]) + encoded
        previous = bytes(line)

    def part(kind, body):
        return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    header = struct.pack('>IIBBBBB', width, height, 8, 6 if alpha else 2, 0, 0, 0)
    Path(path).write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', header) + part(b'IDAT', zlib.compress(bytes(raw)))
                           + part(b'IEND', b''))


class NbtTest(unittest.TestCase):
    def test_a_document_reads_back_as_written(self):
        root = Tag(COMPOUND, {'b': Tag(BYTE, -3), 'l': Tag(LONG, 2 ** 40), 'name': Tag(STRING, 'hull.ıv \U0001F600 a\x00b'),
                              'list': Tag(LIST, (INT, [Tag(INT, 1), Tag(INT, 2)])), 'empty': Tag(LIST, (0, []))})
        raw = gt_world.write_nbt(root, 'root')
        name, again = gt_world.read_nbt(raw)
        self.assertEqual('root', name)
        self.assertEqual(root, again)
        self.assertEqual(raw, gt_world.write_nbt(again, 'root'))

    def test_strings_are_java_modified_utf8(self):
        raw = gt_world._encode_mutf8('a\x00\U0001F600')
        self.assertEqual(b'a\xc0\x80\xed\xa0\xbd\xed\xb8\x80', raw)
        self.assertEqual('a\x00\U0001F600', gt_world._decode_mutf8(raw))


class RegionTest(unittest.TestCase):
    def test_a_chunk_is_replaced_in_place_or_moved_when_it_grows(self):
        with tempfile.TemporaryDirectory() as folder:
            region = Path(folder) / 'r.0.0.mca'
            gt_world.write_chunk(region, 1, 2, chunk(16, 32, [(17, 70, 33, 'gregtech:hull.lv')]))
            gt_world.write_chunk(region, 3, 3, chunk(48, 48, []))
            name, root = gt_world.read_chunk(region, 1, 2)
            self.assertEqual('gregtech:hull.lv', gt_world.tile_entity(root, 17, 70, 33)['MetaId'].value)
            self.assertIsNone(gt_world.tile_entity(root, 0, 0, 0))
            self.assertIsNone(gt_world.read_chunk(region, 0, 0))
            many = [(17, 70, 33, 'gregtech:x' * 400)] * 40  # does not fit its old sector
            gt_world.write_chunk(region, 1, 2, chunk(16, 32, many))
            self.assertEqual(40, len(gt_world.read_chunk(region, 1, 2)[1]['Level']['TileEntities'].value[1]))
            self.assertEqual(Tag(LIST, (COMPOUND, [])), gt_world.read_chunk(region, 3, 3)[1]['Level']['TileEntities'])

    def test_blocks_map_to_their_region_and_chunk(self):
        self.assertEqual(('r.0.0.mca', 0, 0), gt_world.region_of(15, 15))
        self.assertEqual(('r.-1.1.mca', -1, 32), gt_world.region_of(-1, 512))

    def test_a_machine_becomes_one_of_a_removed_mod(self):
        with tempfile.TemporaryDirectory() as folder:
            server = Path(folder)
            (server / 'world/region').mkdir(parents=True)
            self.assertEqual('region', gt_world.world_layout(server / 'world'))
            region = server / 'world/region/r.0.0.mca'
            gt_world.write_chunk(region, 1, 1, chunk(20, 20, [(20, 90, 20, 'gregtech:hull.lv')]))
            before, version = game_test.rename_machine(server, 20, 90, 20, game_test.REMOVED)
            self.assertEqual(('gregtech:hull.lv', 3), (before, version))
            root = gt_world.read_chunk(region, 1, 1)[1]
            self.assertEqual(game_test.REMOVED, gt_world.tile_entity(root, 20, 90, 20)['MetaId'].value)
            game_test.rename_machine(server, 20, 90, 20, 'gregtech:hull.\u0131v')
            root = gt_world.read_chunk(region, 1, 1)[1]
            self.assertEqual('gregtech:hull.\u0131v', gt_world.tile_entity(root, 20, 90, 20)['MetaId'].value)
            with self.assertRaises(gt_session.SessionError):
                game_test.rename_machine(server, 21, 90, 20, game_test.REMOVED)


GROUP = bytes(range(16))
SESSION = 0x1122334455667788


def dictionary():
    samples = [gt_world.write_nbt(cube(16 * i, 80, 32 * i, [(16 * i, 80, 32 * i, f'gregtech:hull.{i}')]))
               for i in range(200)]
    return zstd.train_dict(samples, 2048).dict_content


def stored_world(folder, cubes):
    """A cleanly closed cubature:regions dimension, laid out by hand as the format describes: a manifest and one cube
    region at 0.0.0 holding {(cx, cy, cz): (codec, root tag)}, written against one dictionary. The region file."""
    words = dictionary()
    digest = hashlib.sha256(words).digest()
    listed = struct.pack('<BBHII32s', 1, 1, 0, len(words), struct.unpack_from('<I', words, 4)[0], digest)
    for name in ('cubes', 'region-dicts'):
        (folder / name).mkdir(parents=True, exist_ok=True)
    (folder / 'region-dicts' / f'{digest.hex()}.dict').write_bytes(words)

    store = struct.pack('<16s4sBBBBII', b'cubes', b'cube', 3, 4, 1, 6, 1 << 24, 1 << 25)
    length = 160 + len(store) + len(listed) + 16
    manifest = struct.pack('<4sHHIIQ16sQQQQQB63sBBHH10x', b'OSMF', 1, 1, length, 0, 1, GROUP, 1, 0, 0, 7, 7, 16,
                           b'cubature:regions', 1, 1, 0, 1)
    manifest += store + b'\0' + listed[1:] + struct.pack('<QQ', 1, SESSION)  # no file-local slot
    (folder / 'regions.manifest').write_bytes(bytes(4096) + gt_world.seal(manifest, 12).ljust(4096, b'\0'))

    data, pages = bytearray(8192), {}
    for (cx, cy, cz), (codec, root) in cubes.items():
        raw = gt_world.write_nbt(root)
        if codec == 1:
            deflate = zlib.compressobj(6, wbits=-15, zdict=words)
            payload = deflate.compress(raw) + deflate.flush()
        else:
            payload = zstd.compress(raw, zstd_dict=zstd.ZstdDict(words))
        header = struct.pack('<4sBBHIIIII', b'OSRC', codec, 1, cx << 8 | cy << 4 | cz, len(payload), len(raw), 2, 6, 0)
        record = header + struct.pack('<I', gt_world.crc32c(header, payload)) + payload
        page = (cx >> 2) << 4 | (cy >> 2) << 2 | cz >> 2
        pages.setdefault(page, {})[(cx & 3) << 4 | (cy & 3) << 2 | cz & 3] = (len(data) // 64, len(record))
        data += record + bytes(-len(record) % 64)
    table = bytearray(64 * 12)
    for number, entries in pages.items():
        page = bytearray(struct.pack('<4sHHIII8xI', b'OSIX', number, 1, 2, 6, len(entries), 0)) + bytes(64 * 12)
        for at, (offset, size) in entries.items():
            struct.pack_into('<III', page, 32 + 12 * at, offset, size, 2)
        page = gt_world.seal(page, 28)
        struct.pack_into('<III', table, 12 * number, len(data) // 64, struct.unpack_from('<I', page, 28)[0], 2)
        data += page + bytes(-len(page) % 64)
    root = struct.pack('<4sHHIIQQQQQ16s4sBBBBiiiIIIIHBxIIQ', b'OSRT', 1, 1, 128 + len(table) + 44, 0, 2, 6, 0, 0, 0,
                       GROUP, b'cube', 3, 4, 1, 6, 0, 0, 0, 1 << 24, 1 << 25, len(data) // 64, len(cubes), 64, 1, 1,
                       0, SESSION) + table + listed
    data[:len(root)] = gt_world.seal(root, 12)
    region = folder / 'cubes/0.0.0.region'
    region.write_bytes(bytes(data))
    return region


def stored(region, *at):
    """The record bytes of a cube in a region file, as its current root names them."""
    return gt_world._stored_cube(region, *at).record


class StoredCubeTest(unittest.TestCase):
    def cubes(self):
        return {(3, 5, 1): (2, cube(51, 88, 16, [(51, 88, 16, 'gregtech:hull.iv')])),
                (3, 5, 2): (2, cube(51, 88, 32, [(51, 88, 32, 'gregtech:hull.lv')])),  # the same index page
                (9, 5, 1): (1, cube(144, 88, 16, []))}  # another page

    def test_the_checksum_is_crc32c(self):
        self.assertEqual(0xE3069283, gt_world.crc32c(b'12345', b'6789'))

    def test_a_cube_is_found_read_written_and_read_back(self):
        with tempfile.TemporaryDirectory() as temporary:
            server = Path(temporary)
            world = server / 'world'
            cubes = self.cubes()
            region = stored_world(world, cubes)
            self.assertEqual('cubature:regions', gt_world.world_layout(world))
            for at, (_, root) in cubes.items():
                self.assertEqual(('', root), gt_world.read_stored_cube(region, *at))
            self.assertIsNone(gt_world.read_stored_cube(region, 3, 5, 3))
            self.assertIsNone(gt_world.read_stored_cube(world / 'cubes/1.0.0.region', 19, 5, 1))
            others = {at: stored(region, *at) for at in cubes if at != (3, 5, 1)}
            before = region.read_bytes()

            self.assertEqual(('gregtech:hull.iv', 3),
                             game_test.rename_machine(server, 51, 88, 16, 'gregtech:hull.\u0131v'))
            root = gt_world.read_stored_cube(region, 3, 5, 1)[1]
            self.assertEqual('gregtech:hull.\u0131v', gt_world.tile_entity(root, 51, 88, 16)['MetaId'].value)
            self.assertEqual(1, stored(region, 3, 5, 1)[4])  # written as codec 1
            for at, record in others.items():
                self.assertEqual(record, stored(region, *at))
                self.assertEqual(cubes[at][1], gt_world.read_stored_cube(region, *at)[1])
            # nothing but the other root slot changed in what the file held, and the manifest has the round's epoch
            self.assertEqual(before[:4096], region.read_bytes()[:4096])
            self.assertEqual(before[8192:], region.read_bytes()[8192:len(before)])
            manifest = gt_world._manifest(world)
            self.assertEqual((8, 2), (manifest.reservation, manifest.sequence))
            game_test.rename_machine(server, 51, 88, 32, game_test.REMOVED)  # and a second round after it
            root = gt_world.read_stored_cube(region, 3, 5, 1)[1]
            self.assertEqual('gregtech:hull.\u0131v', gt_world.tile_entity(root, 51, 88, 16)['MetaId'].value)
            root = gt_world.read_stored_cube(region, 3, 5, 2)[1]
            self.assertEqual(game_test.REMOVED, gt_world.tile_entity(root, 51, 88, 32)['MetaId'].value)
            with self.assertRaises(gt_session.SessionError):
                game_test.rename_machine(server, 51, 88, 48, game_test.REMOVED)  # no cube there
            with self.assertRaisesRegex(ValueError, 'no cube 3,5,3'):
                gt_world.write_stored_cube(region, 3, 5, 3, cube(51, 88, 48, []))

    def test_a_damaged_record_or_dictionary_is_refused(self):
        with tempfile.TemporaryDirectory() as temporary:
            world = Path(temporary)
            region = stored_world(world, self.cubes())
            whole = region.read_bytes()
            at = whole.index(stored(region, 3, 5, 1))
            region.write_bytes(whole[:at + 40] + bytes([whole[at + 40] ^ 1]) + whole[at + 41:])
            for use in (lambda: gt_world.read_stored_cube(region, 3, 5, 1),
                        lambda: gt_world.write_stored_cube(region, 3, 5, 1, cube(51, 88, 16, []))):
                with self.assertRaisesRegex(ValueError, 'fails its check'):
                    use()
            region.write_bytes(whole)
            words = next((world / 'region-dicts').iterdir())
            held = words.read_bytes()
            words.write_bytes(held[:-1] + bytes([held[-1] ^ 1]))
            with self.assertRaisesRegex(ValueError, 'dictionary'):
                gt_world.read_stored_cube(region, 3, 5, 1)
            words.unlink()
            with self.assertRaisesRegex(ValueError, 'dictionary'):
                gt_world.read_stored_cube(region, 3, 5, 1)

    def test_an_unclean_or_unknown_storage_is_refused(self):
        with tempfile.TemporaryDirectory() as temporary:
            world = Path(temporary)
            with self.assertRaisesRegex(ValueError, 'no layout read here'):
                gt_world.world_layout(world)
            (world / 'cubes').mkdir()
            with self.assertRaisesRegex(ValueError, r"it holds \['cubes'\]"):
                gt_world.world_layout(world)
            region = stored_world(world, self.cubes())
            manifest = world / 'regions.manifest'
            current = manifest.read_bytes()[4096:]
            for offset, value, message in ((72, 6, 'not closed cleanly'), (81, ord('x'), 'not read here')):
                other = bytearray(current[:struct.unpack_from('<I', current, 8)[0]])
                other[offset] = value
                manifest.write_bytes(bytes(4096) + gt_world.seal(other, 12).ljust(4096, b'\0'))
                with self.assertRaisesRegex(ValueError, message):
                    gt_world.read_stored_cube(region, 3, 5, 1)


class CubeRegionTest(unittest.TestCase):
    def test_blocks_map_to_their_cube_region_and_cube(self):
        self.assertEqual(('0.0.0.3dr', 0, 0, 0), gt_world.cube_region_of(15, 15, 15))
        self.assertEqual(('0.0.0.3dr', 7, 5, 15), gt_world.cube_region_of(116, 88, 252))
        self.assertEqual(('-1.-1.-1.3dr', -1, -1, -1), gt_world.cube_region_of(-1, -1, -1))
        self.assertEqual(('1.0.-2.3dr', 16, 15, -17), gt_world.cube_region_of(256, 255, -257))
        self.assertEqual(4095, gt_world._cube_id(-1, -1, -1))
        self.assertEqual(0x75f, gt_world._cube_id(7, 5, 15))

    def test_a_region_the_game_wrote_is_read(self):
        # laid out by hand as the game does: 4096 ints of (first sector << 8 | sectors), sectors of 512 bytes, and
        # a cube as its length then its gzip, which the game starts with a fixed header
        raw = gt_world.write_nbt(cube(116, 88, 252, [(116, 88, 252, 'gregtech:hull.iv')]))
        deflate = zlib.compressobj(wbits=-15)
        packed = (bytes.fromhex('1f8b08000000000000ff') + deflate.compress(raw) + deflate.flush()
                  + struct.pack('<II', zlib.crc32(raw), len(raw)))
        body = struct.pack('>i', len(packed)) + packed
        header = bytearray(4096 * 4)
        header[4 * 0x75f:4 * 0x75f + 4] = struct.pack('>i', (40 << 8) | 1)
        self.assertLessEqual(len(body), 512)
        with tempfile.TemporaryDirectory() as folder:
            region = Path(folder) / '0.0.0.3dr'
            region.write_bytes(bytes(header) + bytes(8 * 512) + body + bytes(512 - len(body)))
            name, root = gt_world.read_cube(region, 7, 5, 15)
            self.assertEqual('', name)
            self.assertEqual(raw, gt_world.write_nbt(root, name))
            self.assertEqual('gregtech:hull.iv', gt_world.tile_entity(root, 116, 88, 252)['MetaId'].value)
            self.assertIsNone(gt_world.read_cube(region, 7, 5, 14))
            self.assertIsNone(gt_world.read_cube(Path(folder) / '0.0.1.3dr', 7, 5, 15))
            header[4 * 0x75f:4 * 0x75f + 4] = struct.pack('>i', (41 << 8) | 1)  # past the end of the file
            region.write_bytes(bytes(header) + bytes(8 * 512) + body + bytes(512 - len(body)))
            with self.assertRaises(ValueError):
                gt_world.read_cube(region, 7, 5, 15)

    def test_a_cube_is_replaced_in_place_or_moved_when_it_grows(self):
        with tempfile.TemporaryDirectory() as folder:
            region = Path(folder) / '0.0.0.3dr'
            gt_world.write_cube(region, 1, 5, 2, cube(16, 80, 32, [(17, 85, 33, 'gregtech:hull.lv')]))
            gt_world.write_cube(region, 3, 5, 3, cube(48, 80, 48, []))
            self.assertEqual([(32, 1), (33, 1)], [cube_entry(region, 1, 5, 2), cube_entry(region, 3, 5, 3)])
            self.assertEqual(34 * 512, region.stat().st_size)
            self.assertEqual(bytes.fromhex('1f8b'), region.read_bytes()[32 * 512 + 4:32 * 512 + 6])
            name, root = gt_world.read_cube(region, 1, 5, 2)
            self.assertEqual('gregtech:hull.lv', gt_world.tile_entity(root, 17, 85, 33)['MetaId'].value)
            self.assertIsNone(gt_world.tile_entity(root, 17, 86, 33))
            self.assertIsNone(gt_world.read_cube(region, 1, 6, 2))
            neighbour = region.read_bytes()[33 * 512:34 * 512]
            root.value['Level'].value['TileEntities'].value[1][0].value['MetaId'] = gt_world.string('gregtech:hull.mv')
            gt_world.write_cube(region, 1, 5, 2, root, name)  # fits its sector: stays
            self.assertEqual((32, 1), cube_entry(region, 1, 5, 2))
            many = [(17, 85, 33, f'gregtech:{i}' + str(i * 7919) * 40) for i in range(40)]  # does not fit it
            gt_world.write_cube(region, 1, 5, 2, cube(16, 80, 32, many))
            first, sectors = cube_entry(region, 1, 5, 2)
            self.assertEqual(34, first)
            self.assertGreater(sectors, 1)
            data = region.read_bytes()
            self.assertEqual((34 + sectors) * 512, len(data))
            self.assertEqual(bytes(512), data[32 * 512:33 * 512])  # the sector it left
            self.assertEqual(neighbour, data[33 * 512:34 * 512])
            self.assertEqual(40, len(gt_world.read_cube(region, 1, 5, 2)[1]['Level']['TileEntities'].value[1]))
            self.assertEqual(Tag(LIST, (COMPOUND, [])), gt_world.read_cube(region, 3, 5, 3)[1]['Level']['TileEntities'])
            gt_world.write_cube(region, 1, 5, 2, cube(16, 80, 32, []))  # shrinks where it is, the rest zeroed
            self.assertEqual((34, 1), cube_entry(region, 1, 5, 2))
            self.assertEqual(bytes((sectors - 1) * 512), region.read_bytes()[35 * 512:])

    def test_a_cube_too_large_for_its_region_is_read_from_its_own_file_and_not_written(self):
        with tempfile.TemporaryDirectory() as folder:
            region = Path(folder) / '0.0.0.3dr'
            large = cube(16, 80, 32, [(17, 85, 33, 'gregtech:hull.lv')])
            large['Level'].value['Noise'] = Tag(INT_ARRAY, [(i * 2654435761) % 2 ** 31 for i in range(40000)])
            with self.assertRaisesRegex(ValueError, r'0\.0\.0\.3dr\.ext'):
                gt_world.write_cube(region, 1, 5, 2, large)
            self.assertFalse(region.exists())
            own = Path(folder) / '0.0.0.3dr.ext' / str(gt_world._cube_id(1, 5, 2))
            own.parent.mkdir()
            own.write_bytes(gzip.compress(gt_world.write_nbt(large)))
            self.assertEqual(large, gt_world.read_cube(region, 1, 5, 2)[1])
            gt_world.write_cube(region, 3, 5, 3, cube(48, 80, 48, []))
            self.assertEqual(large, gt_world.read_cube(region, 1, 5, 2)[1])
            gt_world.write_cube(region, 1, 5, 2, cube(16, 80, 32, []))  # small again: the region's is the one read
            self.assertFalse(own.exists())
            self.assertEqual(Tag(LIST, (COMPOUND, [])), gt_world.read_cube(region, 1, 5, 2)[1]['Level']['TileEntities'])

    def test_a_machine_of_a_cubic_world_becomes_one_of_a_removed_mod(self):
        with tempfile.TemporaryDirectory() as folder:
            server = Path(folder)
            (server / 'world/region3d').mkdir(parents=True)
            self.assertEqual('region3d', gt_world.world_layout(server / 'world'))
            region = server / 'world/region3d/0.0.-1.3dr'
            machines = [(20, 90, -20, 'gregtech:hull.lv'), (22, 90, -20, 'gregtech:hull.iv')]
            gt_world.write_cube(region, 1, 5, -2, cube(20, 90, -20, machines, version=5))
            gt_world.write_cube(region, 1, 6, -2, cube(20, 96, -20, [(20, 96, -20, 'gregtech:hull.hv')]))
            above = gt_world.read_cube(region, 1, 6, -2)
            before, version = game_test.rename_machine(server, 20, 90, -20, game_test.REMOVED)
            self.assertEqual(('gregtech:hull.lv', 5), (before, version))
            root = gt_world.read_cube(region, 1, 5, -2)[1]
            self.assertEqual(game_test.REMOVED, gt_world.tile_entity(root, 20, 90, -20)['MetaId'].value)
            self.assertEqual('gregtech:hull.iv', gt_world.tile_entity(root, 22, 90, -20)['MetaId'].value)
            self.assertEqual(('gregtech:hull.iv', 5),
                             game_test.rename_machine(server, 22, 90, -20, 'gregtech:hull.\u0131v'))
            root = gt_world.read_cube(region, 1, 5, -2)[1]
            self.assertEqual('gregtech:hull.\u0131v', gt_world.tile_entity(root, 22, 90, -20)['MetaId'].value)
            self.assertEqual(above, gt_world.read_cube(region, 1, 6, -2))
            with self.assertRaises(gt_session.SessionError):
                game_test.rename_machine(server, 21, 90, -20, game_test.REMOVED)  # no machine there
            with self.assertRaises(gt_session.SessionError):
                game_test.rename_machine(server, 20, 122, -20, game_test.REMOVED)  # no cube there
            with self.assertRaises(gt_session.SessionError):
                game_test.rename_machine(server, 20, 90, 20, game_test.REMOVED)  # no region there
            self.assertFalse((server / 'world/region').exists())

    def test_a_cube_without_gregtechs_version_gives_none(self):
        with tempfile.TemporaryDirectory() as folder:
            server = Path(folder)
            (server / 'world/region3d').mkdir(parents=True)
            root = cube(20, 90, 20, [(20, 90, 20, 'gregtech:hull.lv')])
            del root.value['ForgeDataVersion']
            gt_world.write_cube(server / 'world/region3d/0.0.0.3dr', 1, 5, 1, root)
            self.assertEqual(('gregtech:hull.lv', None),
                             game_test.rename_machine(server, 20, 90, 20, game_test.REMOVED))


class ScreenshotTest(unittest.TestCase):
    def test_every_filter_and_alpha_decode_to_the_same_pixels(self):
        def pixel(x, y):
            return (x * 20) % 256, (y * 30) % 256, (x + y) % 256
        with tempfile.TemporaryDirectory() as folder:
            decoded = []
            for kind, alpha in ((0, False), (1, False), (2, True)):
                path = Path(folder) / f'{kind}.png'
                png(path, 7, 5, pixel, kind, alpha)
                decoded.append(gt_world.read_png(path))
            self.assertEqual(decoded[0], decoded[1])
            self.assertEqual(decoded[0], decoded[2])
            self.assertEqual(bytes(pixel(3, 2)), decoded[0][2][2][9:12])

    def test_brightness_measures_the_box(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'shot.png'
            png(path, 40, 40, lambda x, y: (250, 250, 250) if 12 <= x < 28 and 12 <= y < 28 else (10, 10, 10))
            centre = gt_world.brightness(path)
            self.assertEqual(250, centre['p95'])
            self.assertGreater(gt_world.brightness(path, (0, 0, 1, 1))['mean'], 10)
            self.assertEqual(10, gt_world.brightness(path, (0, 0, 0.25, 0.25))['p95'])


class CommandTest(unittest.TestCase):
    def test_machines_are_placed_and_found_by_their_id(self):
        self.assertEqual('setblock 1 2 3 gregtech:mte 0 replace {MetaId:"gregtech:hull.lv"}',
                         game_test.setblock(1, 2, 3, 'gregtech:hull.lv'))
        self.assertEqual('testforblock 1 2 3 gregtech:mte * {MetaId:"gregtech:a",CustomName:"say \\"hi\\""}',
                         game_test.testforblock(1, 2, 3, 'gregtech:a', 'say "hi"'))

    def test_the_player_looks_at_the_front_face(self):
        x, y, z, yaw, pitch = game_test.facing(10, 64, 20)
        self.assertEqual((10.5, 64, 20 - game_test.VIEW_DISTANCE, 0.0), (x, y, z, yaw))
        self.assertAlmostEqual(35.0, pitch, delta=0.5)
        self.assertEqual((10.5, 65, 20.5 - game_test.VIEW_DISTANCE, 0.0), game_test.facing_top(10, 64, 20)[:4])
        self.assertAlmostEqual(45.4, game_test.facing_top(10, 64, 20)[4], delta=0.5)

    def test_hits_are_compared_by_part_face_and_point(self):
        line = ('[Server thread/INFO] [gregtech-hits]: hit: side=server action=use pos=1,2,3 part=cover-north index=4 '
                'face=north point=1.5,2.5,3.0')
        server = game_test.HIT_LINE.search(line).groups()
        client = ('client',) + server[1:]
        self.assertEqual(('server', 'use', '1,2,3'), server[:3])
        same, pairs = game_test.agree([client], [server])
        self.assertTrue(same)
        self.assertEqual(0.0, pairs[0]['point_gap'])
        moved = client[:3] + (client[3].replace('point=1.5,', 'point=1.5000001,'),)
        self.assertFalse(game_test.agree([moved], [server])[0])
        other = client[:3] + (client[3].replace('cover-north', 'body'),)
        self.assertFalse(game_test.agree([other], [server])[0])
        self.assertFalse(game_test.agree([client, client], [server])[0])
        self.assertFalse(game_test.agree([], [])[0])

    def test_costs_are_read_by_side_and_kind(self):
        class Lines:
            seen = ['x picking cost: side=client kind=look-pipe traces=2000 ns/trace=812.5 bytes/trace=1024.0',
                    'y picking cost: side=server kind=click-pipe traces=100 ns/trace=5000.0 bytes/trace=2048.5']
        self.assertEqual({'client/look-pipe': [(2000, 812.5, 1024.0)], 'server/click-pipe': [(100, 5000.0, 2048.5)]},
                         game_test.costs(Lines))

    def test_classes_loaded_under_a_frame_are_found(self):
        lines = ['[0.1s][info][class,load,cause] Java stack when loading codechicken.lib.vec.Cuboid6:',
                 '[0.1s][info][class,load,cause] \tat java.lang.ClassLoader.loadClass(java.base/ClassLoader.java:502)',
                 '[0.1s][info][class,load,cause] \tat gregtech.api.capability.IMiner.<clinit>(IMiner.java:20)',
                 '[0.1s][info][class,load,cause] \tat gregtech.Other.run(Other.java:3)',
                 '[0.2s][info][class,load,cause] Java stack when loading codechicken.lib.CodeChickenLib:',
                 '[0.2s][info][class,load,cause] \tat net.minecraftforge.fml.common.Loader.loadMods(Loader.java:1)',
                 '[0.3s][info][class,load,cause] Java stack when loading gregtech.api.GTValues:',
                 '[0.3s][info][class,load,cause] \tat gregtech.GregTechMod.<init>(GregTechMod.java:1)']
        self.assertEqual(({'codechicken.lib.vec.Cuboid6': 'gregtech.api.capability.IMiner'}, 2),
                         game_test.loaded_by(lines))

    def test_look_parity_lines_are_read_by_policy(self):
        lines = ['[12:00:00] [Client thread/INFO] [gregtech]: look parity: policy=FALLBACK renderers=10 states=240 '
                 'same=240 differ=0',
                 'noise',
                 '[12:00:01] [Client thread/INFO] [gregtech]: look parity: policy=PLAIN renderers=10 states=240 '
                 'same=239 differ=1']
        found = game_test.look_parity(lines)
        self.assertEqual((10, 240, 0), found['FALLBACK'][:3])
        self.assertEqual((10, 240, 1), found['PLAIN'][:3])
        self.assertTrue(found['PLAIN'][3].startswith('look parity: policy=PLAIN'))

    def test_machine_parity_line_is_read(self):
        line = ('[12:00:02] [Client thread/INFO] [gregtech]: machine parity: machines=12 described=0 covered=2 same=60 '
                'differ=0 unmodelled=3; registered described=40 same=120 differ=1')
        self.assertEqual((12, 0, 2, 60, 0, 3, 40, 120, 1), game_test.machine_parity(line))
        self.assertIsNone(game_test.machine_parity('noise'))

    def test_pipe_parity_line_is_read(self):
        line = ('[12:00:04] [Client thread/INFO] [gregtech]: pipe parity: pipes=17 looks=16 framed=3 covered=2 '
                'active=0 same=85 differ=0 unmodelled=0; swept states=78660 same=78660 differ=0; '
                'zero-area=164640 ms=13897')
        self.assertEqual((17, 16, 3, 2, 0, 85, 0, 0, 78660, 78660, 0), game_test.pipe_parity(line))
        self.assertIsNone(game_test.pipe_parity('noise'))

    def test_scene_preview_line_is_read(self):
        line = ('[12:00:03] [Client thread/INFO] [gregtech]: scene preview: machines=3 empty=0 missing=1 unmodelled=0; '
                'gregtech:hull.lv pixels=9000 magenta=0 p95=180 model=MachineModel')
        self.assertEqual((3, 0, 1, 0), game_test.scene_preview(line))
        self.assertIsNone(game_test.scene_preview('noise'))

    def test_item_parity_line_is_read(self):
        line = ('[12:00:05] [Client thread/INFO] [gregtech]: item parity: items=3000 quads=120000 empty=2 failed=0 '
                'digest=0f1e2d3c4b5a6978')
        self.assertEqual((3000, 120000, 2, 0, '0f1e2d3c4b5a6978'), game_test.item_parity(line))
        self.assertIsNone(game_test.item_parity('noise'))

    def test_item_counts_must_be_the_expected_ones_with_none_empty(self):
        own, addon = game_test.ITEM_COUNT, game_test.ADDON_ITEM_COUNT
        line = game_test.item_addon('item addon: items=10 quads=70 empty=0 failed=0 digest=00')
        self.assertEqual((10, 70, 0, 0), line)
        held = (own, 27000, 0, 0, '00'), (addon, 70, 0, 0)
        self.assertTrue(game_test.item_counts_hold(held))
        for wrong in ((own - 1, 27000, 0, 0, '00'), (own, 27000, 1, 0, '00'), (own, 27000, 0, 1, '00'), None):
            self.assertFalse(game_test.item_counts_hold((wrong, held[1])))
        for wrong in ((addon - 1, 70, 0, 0), (addon, 70, 1, 0), (addon, 70, 0, 1), None):
            self.assertFalse(game_test.item_counts_hold((held[0], wrong)))

    def test_a_throwing_drawing_must_be_caught_every_time_and_leave_nothing_behind(self):
        def report(calls, outcome, context='false', after='as before', quads=6):
            return [f"throwing item quads: {quads} of the missing model's 6",
                    f'throwing drawing calls: {calls}', f'outcome: {outcome}', f'context stack left set: {context}',
                    'tessellator left drawing: false',
                    'matrices left pushed: modelview=0 projection=0; item depth left raised by 0.0',
                    f'next item: {after}', 'next item once mended: as before']

        self.assertEqual((100, 'caught'), game_test.item_throw(report(100, 'caught')))
        self.assertTrue(game_test.item_throw_holds(report(100, 'caught')))
        self.assertFalse(game_test.item_throw_holds(report(1, 'caught')))
        self.assertFalse(game_test.item_throw_holds(report(100, 'escaped')))
        self.assertFalse(game_test.item_throw_holds(report(100, 'caught', context='true')))
        self.assertFalse(game_test.item_throw_holds(report(100, 'caught', after='differs')))
        self.assertFalse(game_test.item_throw_holds([]))
        self.assertFalse(game_test.item_throw_holds(report(100, 'caught', quads=12)))

    def test_item_poses_line_is_read(self):
        line = ('[12:00:06] [Client thread/INFO] [gregtech]: item poses: stacks=28 shots=224 empty=0 failed=0 '
                'differ=8 max_delta=0.125000')
        self.assertEqual((28, 224, 0, 0, 8, 0.125), game_test.item_poses(line))
        self.assertIsNone(game_test.item_poses('noise'))

    def test_item_screen_line_is_read(self):
        line = ('[12:00:07] [Client thread/INFO] [gregtech]: item screen: stacks=54 frames=9000 draws_min=60 '
                'draws_max=60 frame_ms_median=6.500 frame_ms_mean=6.700 frame_ms_p95=8.000 submit_ms_median=2.100 '
                'submit_ms_p95=2.900 frame_alloc_bytes_median=4000 submit_alloc_bytes_median=3000 '
                'draw_alloc_bytes_median=50')
        expected = (54, 9000, 60, 60, 6.5, 6.7, 8.0, 2.1, 2.9, 4000, 3000, 50)
        self.assertEqual(expected, game_test.item_screen(line))
        self.assertEqual(expected, game_test.item_screen(line.replace('item screen:', 'item screen live:')))
        self.assertIsNone(game_test.item_screen('noise'))

    def test_item_fixtures_are_read_and_compared(self):
        found = game_test.item_fixtures([
            'fixture count-1 draws=1 quads=6 sha=00ff picture=ab pixels=100',
            'fixture count-2 draws=1 quads=6 sha=00ff picture=cd pixels=100',
            'fixture helper-placed draws=8 quads=8 sha=11aa look=captured',
            'item fixtures: entries=3 empty=0 failed=0'])
        self.assertEqual(['count-1', 'count-2', 'helper-placed'], list(found))
        self.assertEqual('captured', found['helper-placed']['look'])
        self.assertFalse(game_test.fixtures_alike(found, 'count-1', 'count-2'))
        self.assertTrue(game_test.fixtures_alike(found, 'count-1', 'count-1'))

    def test_textures_loading_is_found_with_its_loader(self):
        lines = ['[0.1s][info][class,load,cause] Java stack when loading gregtech.api.GTValues:',
                 '[0.1s][info][class,load,cause] \tat gregtech.GregTechMod.<init>(GregTechMod.java:1)',
                 '[0.2s][info][class,load,cause] Java stack when loading gregtech.client.renderer.texture.Textures:',
                 '[0.2s][info][class,load,cause] \tat java.lang.ClassLoader.loadClass(java.base/ClassLoader.java:502)',
                 '[0.2s][info][class,load,cause] \tat gregtech.common.Boiler.<init>(Boiler.java:28)',
                 '[0.3s][info][class,load,cause] Java stack when loading gregtech.api.Other:']
        self.assertEqual('gregtech.common.Boiler', game_test.textures_loaded(iter(lines)))
        self.assertIsNone(game_test.textures_loaded(iter(lines[:2] + lines[5:])))

    def test_offline_players_get_the_servers_uuid(self):
        self.assertEqual('b50ad385-829d-3141-a216-7e7d7539ba7f', game_test.offline_uuid('Notch'))

    def test_problems_are_found_and_ignored_on_request(self):
        lines = ['[Server thread/INFO] Done (3.2s)!', 'java.lang.IllegalArgumentException: No MTE registry exists for modid removedaddon',
                 '\tat gregtech.api.metatileentity.MetaTileEntityHolder.readFromNBT(MetaTileEntityHolder.java:142)',
                 '[Server thread/INFO] Saved the game']
        self.assertEqual(lines[1:3], gt_session.problems(lines))
        self.assertEqual([], gt_session.problems(lines, ignore=('removedaddon',)))
        later = lines + ['java.lang.IllegalStateException: boom', '\tat gregtech.X.y(X.java:1)']
        self.assertEqual(later[4:], gt_session.problems(later, ignore=('removedaddon',)))


class SessionTest(unittest.TestCase):
    def make(self, folder):
        folder = Path(folder)
        cache = folder / 'out/cache/runtime'
        (cache / 'assets/indexes').mkdir(parents=True)
        (cache / 'assets/indexes/1.12.json').write_text('{}')
        instance = folder / 'lab/instances/gtceur-check'
        for side in ('server/mods', 'server/world', 'client/mods', 'server/logs'):
            (instance / side).mkdir(parents=True)
        (instance / 'server/mods/gtceu-reloaded-x.jar').write_bytes(b'jar')
        (instance / 'server/world/level.dat').write_bytes(b'w')
        (instance / 'server/server.properties').write_text('server-port=25565\nlevel-name=world\n')
        receipt = {'schema': 'wb.lab.instance/1', 'jdk': {'26': {'build': '26.0.2.1+1'}},
                   'runtime': {'asset_index': {'path': '{cache}/assets/indexes/1.12.json'}},
                   'files': {'{cache}/assets/indexes/1.12.json': {'sha256': gt_session.sha256(cache / 'assets/indexes/1.12.json')}},
                   'player': {'name': 'CubicLab', 'uuid': 'u'},
                   'server': {'cwd': '{instance}/server', 'jvm_at': 1,
                              'command': ['{jdk:26}/bin/java', '-Xms8192M', '-Xmx8G', 'nogui']},
                   'client': {'cwd': '{instance}/client', 'jvm_at': 1,
                              'command': ['{jdk:26}/bin/java', '-Xmx8G', 'Main', '--username', 'CubicLab', '--gameDir',
                                          '{instance}/client', '--assetsDir', '{cache}/assets', '--port', '{port}']}}
        (instance / 'instance.json').write_text(json.dumps(receipt))
        session = folder / 'session'
        session.mkdir()
        (session / 'session.json').write_text(json.dumps({'jdk': {'home': '/jdk'}, 'inputs': {
            'port': 41234, 'jvm': {'server': ['-Dserver.option=1'], 'client': []}}}))
        return gt_session.Session(instance / 'instance.json', session, environ={})

    def test_command_lines_are_filled_in_for_a_copy(self):
        with tempfile.TemporaryDirectory() as folder:
            session = self.make(folder)
            copy = session.instance_copy('copy')
            self.assertFalse((copy / 'server/world').exists())
            self.assertFalse((copy / 'server/logs').exists())
            self.assertEqual(os.stat(session.instance / 'server/mods/gtceu-reloaded-x.jar').st_ino,
                             os.stat(copy / 'server/mods/gtceu-reloaded-x.jar').st_ino)
            self.assertIn('server-port=41234', (copy / 'server/server.properties').read_text())
            self.assertIn('max-players=8\nspawn-protection=0', (copy / 'server/server.properties').read_text())
            argv, cwd = session.command('server', copy, jvm=['-Dtest=1'], heap_mib=4096)
            self.assertEqual(['/jdk/bin/java', '-Dserver.option=1', '-Dtest=1', '-Xms4096M', '-Xmx4096M', 'nogui'], argv)
            self.assertEqual(copy / 'server', cwd)
            argv, _ = session.command('client', copy, replace={'--username': 'Other', '--gameDir': copy / 'client2'})
            self.assertEqual(['Other', str(copy / 'client2'), str(Path(folder) / 'out/cache/runtime/assets'), '41234'],
                             [argv[argv.index(f) + 1] for f in ('--username', '--gameDir', '--assetsDir', '--port')])
            with self.assertRaises(gt_session.SessionError):
                session.command('client', copy, replace={'--nothing': 1})
            # the receipt here names no collector, so none can be swapped
            with self.assertRaises(gt_session.SessionError):
                session.command('server', copy, collector='G1')

    def test_a_collector_is_swapped_for_another(self):
        with tempfile.TemporaryDirectory() as folder:
            session = self.make(folder)
            session.receipt['server']['command'].insert(3, '-XX:+UseZGC')
            copy = session.instance_copy('copy')
            argv, _ = session.command('server', copy, heap_mib=10240, collector='G1')
            self.assertEqual(['/jdk/bin/java', '-Dserver.option=1', '-Xms10240M', '-Xmx10240M', '-XX:+UseG1GC',
                              'nogui'], argv)

    def test_a_collector_is_swapped_in_the_servers_argument_file(self):
        with tempfile.TemporaryDirectory() as folder:
            session = self.make(folder)
            session.receipt['server']['command'][1:3] = ['@user_jvm_args.txt']
            args = session.instance / 'server/user_jvm_args.txt'
            args.write_text('# options\n-Xms8192M\n-Xmx8G\n-XX:+UseZGC\n')
            copy = session.instance_copy('copy')
            argv, _ = session.command('server', copy, heap_mib=10240, collector='G1')
            self.assertEqual(['/jdk/bin/java', '-Dserver.option=1', '@user_jvm_args.txt', 'nogui'], argv)
            self.assertEqual('# options\n-Xms10240M\n-Xmx10240M\n-XX:+UseG1GC\n',
                             (copy / 'server/user_jvm_args.txt').read_text())
            # the template's file is not touched
            self.assertEqual('# options\n-Xms8192M\n-Xmx8G\n-XX:+UseZGC\n', args.read_text())

    def test_a_session_needs_workbenchs_variables(self):
        with self.assertRaises(gt_session.SessionError):
            gt_session.Session.from_environment({})


class ProcessTest(unittest.TestCase):
    def test_console_lines_are_awaited_and_answered(self):
        with tempfile.TemporaryDirectory() as folder:
            script = ('import sys\nprint("Done (1.0s)!", flush=True)\nfor line in sys.stdin:\n'
                      '    if line.strip() == "stop": break\n    print("got " + line.strip(), flush=True)\n')
            game = gt_session.Game('server', [sys.executable, '-c', script], folder, Path(folder) / 'log.txt')
            game.await_line(game_test.DONE, 30)
            self.assertRegex("Done (0,743s)!", game_test.DONE)
            self.assertEqual('got save-all flush', game.ask('save-all flush', r'^got', 30))
            self.assertEqual(0, game.stop(30))
            self.assertIn('got save-all flush', (Path(folder) / 'log.txt').read_text())
            with self.assertRaises(gt_session.SessionError):
                game.await_line('never', 5)


class DriveTest(unittest.TestCase):
    def test_requests_are_answered_through_the_folders(self):
        with tempfile.TemporaryDirectory() as folder:
            drive = gt_session.Drive(Path(folder) / 'wb-inbox', Path(folder) / 'wb-outbox')
            stop = threading.Event()

            def agent():
                while not stop.is_set():
                    for request in drive.inbox.glob('*.json'):
                        body = json.loads(request.read_text())
                        ok = body['action'] != 'click'
                        reply = {'ok': ok, 'result': {'echo': body}, 'error': None if ok else 'no screen is open'}
                        (drive.outbox / request.name).write_text(json.dumps(reply))
                        request.unlink()
                    time.sleep(0.05)
            threading.Thread(target=agent, daemon=True).start()
            try:
                self.assertEqual({'action': 'key', 'name': 'key.use', 'ticks': 1},
                                 drive.send('key', name='key.use', ticks=1)['echo'])
                with self.assertRaises(gt_session.SessionError):
                    drive.send('click', x=1, y=2)
            finally:
                stop.set()
            with self.assertRaises(gt_session.SessionError):
                drive.send('status', timeout=0.5)
            self.assertEqual([], list(drive.inbox.glob('*.json')))
            self.assertIn('-Dwb.driver.inbox=' + str(drive.inbox), drive.jvm())


class LevelTest(unittest.TestCase):
    def test_the_spawn_is_read_from_level_dat(self):
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / 'world').mkdir()
            data = Tag(COMPOUND, {'Data': Tag(COMPOUND, {'SpawnX': Tag(INT, -40), 'SpawnY': Tag(INT, 71),
                                                         'SpawnZ': Tag(INT, 12)})})
            (Path(folder) / 'world/level.dat').write_bytes(gzip.compress(gt_world.write_nbt(data)))
            self.assertEqual((-40, 71, 12), game_test.spawn_of(folder))
            world = game_test.World((-40, 71, 12))
            self.assertEqual((-36, 95, 16), world.slot(0))
            self.assertEqual((-32, 95, 16), world.slot(2))


if __name__ == '__main__':
    unittest.main()
