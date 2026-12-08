"""GTCEuR's game tests: a dedicated server, clients that join it and a world saved by an older build, each a driver
of the check launch that Workbench runs under the GPU lease.

    wb play gtceur:check --driver server                      # start, place, save, restart, reload, check
    wb play gtceur:check --driver client --desktop hidden     # a client joins, opens machine screens, emissive check
    wb play gtceur:check --driver clients --desktop hidden    # two clients, one leaves and joins again
    wb play gtceur:check --driver upgrade                     # a world saved by main, loaded by this build

The server and upgrade tests start no client; the others start theirs on a hidden desktop of their own.

Each run works on copies of the instance in its session folder, keeps the logs, screenshots and its results.json
there, prints one line per check and exits 1 when a check fails. Nothing it keeps belongs in the repository.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import math
import sys
import time
import traceback
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import gt_world  # noqa: E402
from gt_session import Drive, Game, Session, SessionError, copy_tree, problems, sha256, write_json  # noqa: E402

SERVER_HEAP_MIB = 4096
CLIENT_HEAP_MIB = 3072
START_TIMEOUT = 900
DONE = r'Done \([0-9.,]+s\)!'  # a Turkish locale writes the seconds with a decimal comma
SECOND_PLAYER = 'GTTester2'

# The machines a test places in a row, each with its own screen: (MetaId, what it is).
SCREENS = [
    ('gregtech:electrolyzer.lv', 'a single-block electric machine'),
    ('gregtech:steam_macerator_bronze', 'a steam machine'),
    ('gregtech:super_chest.lv', 'a storage machine'),
    ('gregtech:workbench', 'the crafting station'),
    ('gregtech:electric_blast_furnace', 'a multiblock controller'),
]
EMISSIVE = 'gregtech:electrolyzer.lv'  # the machine the server test names and the clients test opens
GLOWING = 'gregtech:creative_chest'  # its top carries an emissive overlay whether it works or not
PLAIN = 'gregtech:hull.lv'  # no emissive texture on any face
# The emissive check: at night, the brightest part of the creative chest's top is this much brighter than the hull's.
EMISSIVE_MARGIN = 40
TOP_BOX = (0.42, 0.42, 0.58, 0.58)  # the part of the screen a top face seen from facing_top fills


def offline_uuid(name):
    """The UUID an offline-mode server gives a player name."""
    digest = bytearray(hashlib.md5(('OfflinePlayer:' + name).encode('utf-8')).digest())
    digest[6] = (digest[6] & 0x0F) | 0x30
    digest[8] = (digest[8] & 0x3F) | 0x80
    return str(uuid.UUID(bytes=bytes(digest)))


def mojangson(text):
    return '"' + text.replace('\\', '\\\\').replace('"', '\\"') + '"'


def setblock(x, y, z, meta_id, name=None):
    tag = 'MetaId:' + mojangson(meta_id) + (',CustomName:' + mojangson(name) if name else '')
    return f'setblock {x} {y} {z} gregtech:mte 0 replace {{{tag}}}'


def testforblock(x, y, z, meta_id, name=None):
    tag = 'MetaId:' + mojangson(meta_id) + (',CustomName:' + mojangson(name) if name else '')
    return f'testforblock {x} {y} {z} gregtech:mte * {{{tag}}}'


VIEW_DISTANCE = 1.6
EYE_HEIGHT = 1.62


def facing(x, y, z):
    """Where a player stands on the floor beside block (x, y, z), VIEW_DISTANCE north of its north face (a machine's
    front), to look south at the face's centre: (x, y, z, yaw, pitch)."""
    pitch = math.degrees(math.atan2(EYE_HEIGHT - 0.5, VIEW_DISTANCE))
    return x + 0.5, y, z - VIEW_DISTANCE, 0.0, round(pitch, 1)


def facing_top(x, y, z):
    """Where a player stands on the floor to look down at the top face of block (x, y, z), set into the floor (its top
    at y + 1, the floor's level), from VIEW_DISTANCE north of the face's centre: (x, y, z, yaw, pitch)."""
    pitch = math.degrees(math.atan2(EYE_HEIGHT, VIEW_DISTANCE))
    return x + 0.5, y + 1, z + 0.5 - VIEW_DISTANCE, 0.0, round(pitch, 1)


class Checks:
    """The test's checks, printed as they are made and kept in results.json."""

    def __init__(self, folder, scenario):
        self.folder, self.scenario = Path(folder), scenario
        self.items = []
        self.started = time.time()

    def add(self, name, ok, detail=''):
        self.items.append({'check': name, 'ok': bool(ok), 'detail': detail})
        print(('PASS ' if ok else 'FAIL ') + name + (f': {detail}' if detail else ''), flush=True)
        return ok

    def require(self, name, ok, detail=''):
        if not self.add(name, ok, detail):
            raise SessionError(f'{name} failed: {detail}')

    def logs(self, *games, ignore=()):
        for game in games:
            found = problems(game.seen, ignore)
            self.add(f'{game.name} log has no errors', not found, '; '.join(found[:5]) or f'{len(game.seen)} lines')

    def write(self, extra=None):
        result = {'scenario': self.scenario, 'seconds': round(time.time() - self.started, 1),
                  'passed': all(i['ok'] for i in self.items) and bool(self.items), 'checks': self.items}
        result.update(extra or {})
        write_json(self.folder / f'results-{self.scenario}.json', result)
        return result['passed']


class World:
    """The test area: a floor above the spawn point, its machines in a row along x."""

    def __init__(self, spawn):
        x, y, z = spawn
        self.x, self.z = x + 4, z + 4
        self.y = min(max(y + 24, 80), 230)

    def slot(self, i):
        return self.x + 2 * i, self.y, self.z

    def park(self, server, player):
        """Moves a player off the viewing row, behind the machines, so another player's click cannot hit it."""
        server.send(f'tp {player} {self.x - 2 + 0.5} {self.y} {self.z + 2 + 0.5} 180 0')

    def prepare(self, server, count):
        x1 = self.x + 2 * count + 2
        commands = [f'fill {self.x - 3} {self.y - 1} {self.z - 4} {x1} {self.y - 1} {self.z + 2} minecraft:stone',
                    f'fill {self.x - 3} {self.y} {self.z - 4} {x1} {self.y + 4} {self.z + 2} minecraft:air',
                    'gamerule doDaylightCycle false', 'gamerule doMobSpawning false', 'gamerule doWeatherCycle false']
        for command in commands:
            server.send(command)
        server.ask('time set 18000', r'Set the time to 18000')


def spawn_of(server_folder):
    """(x, y, z) of the world spawn, from level.dat."""
    _, root = gt_world.read_nbt(gzip.decompress((Path(server_folder) / 'world/level.dat').read_bytes()))
    data = root['Data']
    return data['SpawnX'].value, data['SpawnY'].value, data['SpawnZ'].value


def start_server(session, instance, log, jvm=()):
    argv, cwd = session.command('server', instance, jvm=jvm, heap_mib=SERVER_HEAP_MIB)
    server = Game('server', argv, cwd, log)
    server.await_line(DONE, START_TIMEOUT)
    return server


def save(server):
    return server.ask('save-all flush', r'Saved the (?:game|world)', 300)


def place(server, checks, x, y, z, meta_id, name=None):
    """Places a machine and checks it is one: the game places the block for an unknown id too, empty."""
    line = server.ask(setblock(x, y, z, meta_id, name), r'Block placed|could not|couldn\'t|failed|Cannot|Unknown')
    if 'Block placed' in line:
        line = server.ask(testforblock(x, y, z, meta_id, name), r'Successfully found|The block at|Cannot|failed')
    checks.add(f'place {meta_id} at {x} {y} {z}', 'Successfully found' in line, line)


def found(server, checks, x, y, z, meta_id, name=None, label='still there'):
    line = server.ask(testforblock(x, y, z, meta_id, name), r'Successfully found|The block at|Cannot|is not|failed')
    return checks.add(f'{meta_id} {label} at {x} {y} {z}', 'Successfully found' in line, line)


def start_client(session, instance, folder, name, drive, username=None):
    replace = {'--gameDir': folder}
    if username:
        replace.update({'--username': username, '--uuid': offline_uuid(username)})
    argv, cwd = session.command('client', instance, jvm=drive.jvm(), replace=replace, heap_mib=CLIENT_HEAP_MIB)
    return Game(name, argv, folder, Path(session.folder) / f'{name}.log', session.launcher, session.desktop)


def joined(server, name, client):
    """Waits for ``name`` to join the server; fails at once when the server turns it away or the client exits."""
    line = server.await_line(rf'{name} joined the game|name={name}.*lost connection: (.*)', START_TIMEOUT,
                             others=(client,))
    if 'joined the game' not in line:
        raise SessionError(f'the server turned {name} away: {line}')
    return line


def look_at(server, player, x, y, z, top=False):
    px, py, pz, yaw, pitch = (facing_top if top else facing)(x, y, z)
    server.send(f'tp {player} {px} {py} {pz} {yaw} {pitch}')
    time.sleep(1.5)


def open_screen(server, drive, checks, player, slot, meta_id, shot):
    """Right-clicks the machine at ``slot`` as ``player`` and checks a ModularUI screen opened; a screenshot of it."""
    look_at(server, player, *slot)
    drive.send('key', name='key.use', ticks=1)
    screen = None
    for _ in range(20):
        time.sleep(0.5)
        screen = drive.send('status').get('screen')
        if screen:
            break
    ok = bool(screen) and 'modularui' in screen.lower()
    detail = str(screen)
    if ok:
        time.sleep(1.0)
    else:  # where the player stood and looked, to tell a missed click from a screen that did not open
        detail += '; player ' + json.dumps(drive.send('status').get('player'))
    drive.send('screenshot', name=shot if ok else 'failed-' + shot)
    checks.add(f'{player} opens the {meta_id} screen', ok, detail)
    drive.send('close')
    time.sleep(0.5)
    return ok


def scenario_server(session, args, checks):
    """A dedicated server: start, place machines, save, stop; start again, check them, save and stop again."""
    instance = session.instance_copy('server-instance')
    server = start_server(session, instance, session.folder / 'server-1.log')
    games = [server]
    try:
        checks.add('the server starts', True, server.seen[-1] if server.seen else '')
        save(server)
        world = World(spawn_of(instance / 'server'))
        world.prepare(server, len(SCREENS) + 1)
        named = 'Reloaded test machine'
        machines = [(world.slot(i), meta_id) for i, (meta_id, _) in enumerate(SCREENS)]
        machines.append((world.slot(len(SCREENS)), PLAIN))
        for (x, y, z), meta_id in machines:
            place(server, checks, x, y, z, meta_id, named if meta_id == EMISSIVE else None)
        checks.add('save', 'Saved' in save(server))
        checks.add('the server stops by stop', server.stop() == 0)
        server = start_server(session, instance, session.folder / 'server-2.log')
        games.append(server)
        checks.add('the server starts again on its world', True)
        for (x, y, z), meta_id in machines:
            found(server, checks, x, y, z, meta_id, named if meta_id == EMISSIVE else None, 'kept by the restart')
        checks.add('save after the restart', 'Saved' in save(server))
        checks.add('the server stops again', server.stop() == 0)
        server = start_server(session, instance, session.folder / 'server-3.log')
        games.append(server)
        x, y, z = world.slot(0)
        found(server, checks, x, y, z, EMISSIVE, named, 'kept with its name by a second reload')
        checks.add('the server stops a third time', server.stop() == 0)
    finally:
        for game in games:
            game.kill()
    for i, game in enumerate(games):
        game.name = f'server run {i + 1}'
    checks.logs(*games)
    return {'instance': str(instance)}


def scenario_client(session, args, checks):
    """A client joins a dedicated server, opens the main machine screens and sees emissive textures at night."""
    instance = session.instance_copy('client-instance')
    server = start_server(session, instance, session.folder / 'server.log')
    drive = Drive(session.folder / 'client-inbox', session.folder / 'client-outbox')
    games = [server]
    player = session.player['name']
    try:
        save(server)
        world = World(spawn_of(instance / 'server'))
        world.prepare(server, len(SCREENS) + 2)
        for i, (meta_id, _) in enumerate(SCREENS):
            place(server, checks, *world.slot(i), meta_id)
        floor = {}
        for i, meta_id in enumerate((GLOWING, PLAIN)):
            x, y, z = world.slot(len(SCREENS) + i)
            floor[meta_id] = (x, y - 1, z)  # set into the floor, its top seen from above
            place(server, checks, *floor[meta_id], meta_id)
        client = start_client(session, instance, instance / 'client', 'client', drive)
        games.append(client)
        joined(server, player, client)
        status = drive.await_world()
        checks.add('the client joins the server', True, json.dumps(status.get('player')))
        time.sleep(10)  # the chunks around the player arrive and are meshed
        for i, (meta_id, what) in enumerate(SCREENS):
            open_screen(server, drive, checks, player, world.slot(i), meta_id, f'screen-{i + 1}.png')
        shots = {}
        for label, meta_id in (('emissive', GLOWING), ('plain', PLAIN)):
            look_at(server, player, *floor[meta_id], top=True)
            time.sleep(4)
            shots[label] = Path(drive.send('screenshot', name=f'night-{label}.png')['path'])
        lit, plain = gt_world.brightness(shots['emissive'], TOP_BOX), gt_world.brightness(shots['plain'], TOP_BOX)
        checks.add('the creative chest\'s emissive top glows at night', lit['p95'] - plain['p95'] >= EMISSIVE_MARGIN,
                   f'p95 luma {lit["p95"]} against the hull\'s {plain["p95"]} (margin {EMISSIVE_MARGIN})')
        drive.send('quit')
        client.process.wait(120)
        server.await_line(rf'{player} left the game', 60)
        checks.add('the client leaves the server', True)
        checks.add('the server stops', server.stop() == 0)
    finally:
        for game in games:
            game.kill()
    checks.logs(*games)
    return {'instance': str(instance)}


def scenario_clients(session, args, checks):
    """Two clients on one server; the second leaves and joins again while the first stays."""
    instance = session.instance_copy('clients-instance')
    copy_tree(instance / 'client', instance / 'client2')
    server = start_server(session, instance, session.folder / 'server.log')
    first = session.player['name']
    drive1 = Drive(session.folder / 'client1-inbox', session.folder / 'client1-outbox')
    drive2 = Drive(session.folder / 'client2-inbox', session.folder / 'client2-outbox')
    games = [server]
    try:
        save(server)
        world = World(spawn_of(instance / 'server'))
        world.prepare(server, 2)
        place(server, checks, *world.slot(0), EMISSIVE)
        place(server, checks, *world.slot(1), 'gregtech:super_chest.lv')
        client1 = start_client(session, instance, instance / 'client', 'client1', drive1)
        games.append(client1)
        joined(server, first, client1)
        drive1.await_world()
        client2 = start_client(session, instance, instance / 'client2', 'client2', drive2, SECOND_PLAYER)
        games.append(client2)
        joined(server, SECOND_PLAYER, client2)
        drive2.await_world()
        checks.add('two clients join the server', True)
        time.sleep(10)
        world.park(server, SECOND_PLAYER)
        open_screen(server, drive1, checks, first, world.slot(0), EMISSIVE, 'first-screen.png')
        world.park(server, first)
        open_screen(server, drive2, checks, SECOND_PLAYER, world.slot(1), 'gregtech:super_chest.lv',
                    'second-screen.png')
        drive2.send('quit')
        client2.process.wait(120)
        server.await_line(rf'{SECOND_PLAYER} left the game', 60)
        checks.add('the second client leaves', True)
        checks.add('the first client stays in the world', bool(drive1.send('status').get('world')))
        client3 = start_client(session, instance, instance / 'client2', 'client2-again', drive2, SECOND_PLAYER)
        games.append(client3)
        joined(server, SECOND_PLAYER, client3)
        drive2.await_world()
        checks.add('the second client joins again', True)
        time.sleep(10)
        world.park(server, first)
        open_screen(server, drive2, checks, SECOND_PLAYER, world.slot(0), EMISSIVE, 'second-screen-again.png')
        world.park(server, SECOND_PLAYER)
        open_screen(server, drive1, checks, first, world.slot(1), 'gregtech:super_chest.lv', 'first-screen-2.png')
        for drive, game, name in ((drive2, client3, SECOND_PLAYER), (drive1, client1, first)):
            drive.send('quit')
            game.process.wait(120)
            server.await_line(rf'{name} left the game', 60)
        checks.add('both clients leave', True)
        checks.add('the server stops', server.stop() == 0)
    finally:
        for game in games:
            game.kill()
    checks.logs(*games)
    return {'instance': str(instance)}


# What the upgrade places with main's build, and what this build must find after loading main's world. Main cannot start
# in a Turkish locale (its tier marker materials lowercase to names with a dotless i, which it refuses), so a machine
# named as a build that lowercased in that locale named it ('hull.\u0131v') is written into main's saved world, and
# another machine becomes one of a mod that is no longer installed. This build then loads the world in a Turkish locale.
TURKISH = ['-Duser.language=tr', '-Duser.country=TR']
UPGRADE = [('gregtech:hull.iv', 'gregtech:hull.\u0131v', 'gregtech:hull.iv'),
           ('gregtech:electrolyzer.lv', None, 'gregtech:electrolyzer.lv'),
           ('gregtech:hull.lv', 'removedaddon:widget', None)]
REMOVED = 'removedaddon:widget'


def store_file(session, digest):
    """The Store's file of a SHA-256: out/store/files/<sha256>/<name>, beside the runtime cache."""
    store = Path(session.roots['cache']).parents[1] / 'store/files' / digest
    files = sorted(store.glob('*.jar')) if store.is_dir() else []
    if len(files) != 1 or sha256(files[0]) != digest:
        raise SessionError(f'the Store holds no JAR {digest} (in {store}): build main with the line\'s project.toml '
                           'and wb check, which stores it')
    return files[0]


def rename_machine(server_folder, x, y, z, meta_id):
    """Rewrites the id of the machine at (x, y, z) in a saved world: (its id before, the GregTech data version of
    the chunk that holds it, or of the cube in a cubic world). Both keep that version in the same place."""
    world = Path(server_folder) / 'world'
    if gt_world.is_cubic(world):
        name, *at = gt_world.cube_region_of(x, y, z)
        part, region, read, write = 'cube', world / 'region3d' / name, gt_world.read_cube, gt_world.write_cube
    else:
        name, *at = gt_world.region_of(x, z)
        part, region, read, write = 'chunk', world / 'region' / name, gt_world.read_chunk, gt_world.write_chunk
    saved = read(region, *at)
    if saved is None:
        raise SessionError(f'{region} holds no {part} {",".join(map(str, at))}')
    root_name, root = saved
    entity = gt_world.tile_entity(root, x, y, z)
    if entity is None or 'MetaId' not in entity.value:
        raise SessionError(f'the saved {part} holds no machine at {x} {y} {z}')
    before = entity['MetaId'].value
    entity.value['MetaId'] = gt_world.string(meta_id)
    versions = root.get('ForgeDataVersion')
    version = versions.get('gregtech') if versions is not None else None
    write(region, *at, root, root_name)
    return before, None if version is None else version.value


def scenario_upgrade(session, args, checks):
    """A world saved by main's build, with a machine named in a Turkish locale and one of a removed mod, loaded by
    this build in a Turkish locale."""
    base = store_file(session, args.base_jar_sha256)
    instance = session.instance_copy('upgrade-instance')
    mods = instance / 'server/mods'
    line_jars = sorted(mods.glob('gtceu-reloaded-*.jar'))
    checks.require('the instance holds one GTCEuR JAR', len(line_jars) == 1, str(line_jars))
    line_jar = line_jars[0]
    held = instance / 'line-jar'
    held.mkdir()
    line_jar.rename(held / line_jar.name)
    (mods / ('main-' + base.name)).write_bytes(base.read_bytes())
    games = []
    try:
        server = start_server(session, instance, session.folder / 'server-main.log')
        games.append(server)
        checks.add('main\'s build starts', True)
        save(server)
        world = World(spawn_of(instance / 'server'))
        world.prepare(server, len(UPGRADE))
        for i, (placed, _, _) in enumerate(UPGRADE):
            place(server, checks, *world.slot(i), placed)
        checks.add('main saves the world', 'Saved' in save(server))
        checks.add('main\'s server stops', server.stop() == 0)
        for i, (placed, saved, _) in enumerate(UPGRADE):
            if saved:
                before, version = rename_machine(instance / 'server', *world.slot(i), saved)
                checks.add(f'main\'s saved {before} is rewritten as {saved}', version is not None and version < 6,
                           f'in a chunk of GregTech data version {version}, before this build\'s 6')
        (mods / ('main-' + base.name)).unlink()
        (held / line_jar.name).rename(line_jar)
        server = start_server(session, instance, session.folder / 'server-line.log', jvm=TURKISH)
        games.append(server)
        checks.add('this build starts on main\'s world in a Turkish locale', True)
        for i, (_, saved, now) in enumerate(UPGRADE):
            if now:
                found(server, checks, *world.slot(i), now, label='named as this build names it')
        x, y, z = world.slot(len(UPGRADE) - 1)
        line = server.ask(f'testforblock {x} {y} {z} gregtech:mte', r'Successfully found|The block at|Cannot|failed')
        checks.add('the removed mod\'s machine keeps its block', 'Successfully found' in line, line)
        checks.add('the upgraded world saves', 'Saved' in save(server))
        checks.add('this build\'s server stops', server.stop() == 0)
    finally:
        for game in games:
            game.kill()
    if len(games) > 1:
        datafix = [line for line in games[1].seen if 'MigrateMTEBlockTE' in line or 'GTDataFixers' in line]
        checks.add('the data fixer upgrades every chunk without an exception', not datafix, '; '.join(datafix[:3]))
    if games:
        games[0].name = 'main server'
        checks.logs(games[0])
    if len(games) > 1:
        games[1].name = 'upgraded server'
        # the holder drops the removed mod's machine data when it loads, and says so; anything else is a problem
        checks.logs(games[1], ignore=(REMOVED.split(':')[0],))
    return {'instance': str(instance), 'base_jar': {'path': str(base), 'sha256': args.base_jar_sha256}}


SCENARIOS = {'server': scenario_server, 'client': scenario_client, 'clients': scenario_clients,
             'upgrade': scenario_upgrade}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('scenario', choices=sorted(SCENARIOS) + ['all'])
    parser.add_argument('--base-jar-sha256', help='upgrade: the SHA-256 of main\'s mod JAR in the Store')
    args = parser.parse_args(argv)
    if args.scenario in ('upgrade', 'all') and not args.base_jar_sha256:
        parser.error('upgrade needs --base-jar-sha256')
    session = Session.from_environment()
    names = ['server', 'client', 'clients', 'upgrade'] if args.scenario == 'all' else [args.scenario]
    passed = True
    for name in names:
        print(f'== {name}', flush=True)
        checks, extra = Checks(session.folder, name), {}
        try:
            extra = SCENARIOS[name](session, args, checks)
        except Exception as failure:  # one scenario's failure is reported, and the next still runs
            traceback.print_exc()
            checks.add(f'{name} runs to its end', False, f'{type(failure).__name__}: {failure}')
        ok = checks.write(extra)
        passed = passed and ok
        print(f'== {name}: {"passed" if ok else "FAILED"}', flush=True)
    return 0 if passed else 1


if __name__ == '__main__':
    sys.exit(main())
