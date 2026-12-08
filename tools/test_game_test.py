"""Tests of the game tests' own logic: NBT, region files of both kinds of world, screenshots, command lines, sessions
and the drive inbox."""
import gzip
import json
import os
import struct
import sys
import tempfile
import threading
import time
import unittest
import zlib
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
            self.assertFalse(gt_world.is_cubic(server / 'world'))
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
            self.assertTrue(gt_world.is_cubic(server / 'world'))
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
