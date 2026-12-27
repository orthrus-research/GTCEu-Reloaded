"""GTCEuR's game tests: a dedicated server, clients that join it and a world saved by an older build, each a driver
of the check launch that Workbench runs under the GPU lease.

    wb play gtceur:check --driver server                      # start, place, save, restart, reload, check
    wb play gtceur:check --driver client --desktop hidden     # a client joins: screens, emissive, collision, tool clicks, shaders
    wb play gtceur:check --driver clients --desktop hidden    # two clients: collision, tool clicks, one leaves and joins again
    wb play gtceur:check --driver upgrade                     # a world saved by main, loaded by this build
    wb play gtceur:check --driver picking --desktop hidden    # picking cost, hits agree

The server and upgrade tests start no client; the others start theirs on a hidden desktop of their own.

Each run works on copies of the instance in its session folder, keeps the logs, screenshots and its results.json
there, prints one line per check and exits 1 when a check fails. Nothing it keeps belongs in the repository.
"""
from __future__ import annotations

import argparse
import fnmatch
import gzip
import hashlib
import json
import math
import os
import re
import shutil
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
# A pipe that needs no material, placed with nothing to join: its middle alone, 6/16 of a block on a side, which is too
# high to step onto, from 5/16 to 11/16 of the block on every axis.
PIPE = 'gregtech:optical_pipe_normal'
PIPE_NEAR, PIPE_TOP = 0.3125, 0.6875
PLAYER_HALF_WIDTH = 0.3
STOPPED = 0.02  # how near a player's position must be to where a box stops it
# GTCEuR's picking probe: each side writes the hit of every click on a machine or a pipe, and what its traces cost.
HITS = ['-Dgregtech.hits=true']
# GTCEuR's look parity probe: the client draws every cube renderer through CodeChickenLib and compares it with the
# renderer's baked look, writing look-parity.txt and a line for each emissive policy.
LOOK_PARITY = ['-Dgregtech.lookParity=true']
LOOK_POLICIES = ('FALLBACK', 'PLAIN')
# Machines the machine parity probe compares besides the others placed: painted and covered, as their tags give them.
PARITY_MACHINES = [
    ('gregtech:hull.lv', 'PaintingColor:16711680,Covers:[{CoverId:"gregtech:conveyor.lv",Side:2b}]'),
    ('gregtech:electrolyzer.lv', 'Covers:[{CoverId:"gregtech:conveyor.lv",Side:3b}]'),
    ('gregtech:electrolyzer.lv', 'FrontFacing:3,OutputFacing:5,OutputFacingF:4,AutoOutputItems:1b,AutoOutputFluids:1b'),
    ('gregtech:electric_blast_furnace', 'FrontFacing:2,UpwardsFacing:5b'),
    ('gregtech:electric_blast_furnace', 'FrontFacing:0,UpwardsFacing:3b'),
    ('gregtech:electric_blast_furnace', 'FrontFacing:1,UpwardsFacing:4b'),
    ('gregtech:transformer.hi_amp.mv', 'FrontFacing:4,Inverted:1b,ampIndex:0'),
    ('gregtech:maintenance_hatch', 'FrontFacing:5,IsTaped:1b'),
    ('gregtech:steam_compressor_bronze', 'FrontFacing:5,PaintingColor:65280'),
    ('gregtech:quantum_chest.iv', 'FrontFacing:2,PaintingColor:255,OutputFacing:4,AutoOutputItems:1b'),
    ('gregtech:quantum_chest.luv', 'FrontFacing:5'),
    ('gregtech:creative_chest', 'FrontFacing:4'),
    ('gregtech:quantum_tank.iv', 'FrontFacing:3,PaintingColor:16776960'),
]
# Pipes the pipe parity probe compares, each in a slot of its own: (block, tag, neighbour), the neighbour a thinner pipe
# placed east of it and joined to it, or None. Connections and blocked sides are bits by side index: down 1, up 2,
# north 4, south 8, west 16, east 32.
PARITY_PIPES = [
    ('gregtech:fluid_pipe_normal', 'PipeType:2,PipeMaterial:"steel",Connections:12', None),
    ('gregtech:fluid_pipe_small', 'PipeType:1,PipeMaterial:"wood",Connections:63,BlockedConnections:5', None),
    ('gregtech:fluid_pipe_tiny', 'PipeType:0,PipeMaterial:"bronze",Connections:1,FrameMaterial:"gregtech:steel"', None),
    ('gregtech:fluid_pipe_huge',
     'PipeType:4,PipeMaterial:"steel",Connections:63,Covers:[{CoverId:"gregtech:conveyor.lv",Side:2b}]', None),
    ('gregtech:fluid_pipe_large', 'PipeType:3,PipeMaterial:"steel",Connections:33',
     ('gregtech:fluid_pipe_small', 'PipeType:1,PipeMaterial:"steel",Connections:16')),
    ('gregtech:fluid_pipe_quadruple', 'PipeType:5,PipeMaterial:"steel",Connections:12', None),
    ('gregtech:item_pipe_normal_restrictive',
     'PipeType:5,PipeMaterial:"steel",Connections:48,BlockedConnections:16,InsulationColor:16711680', None),
    ('gregtech:item_pipe_large', 'PipeType:2,PipeMaterial:"brass",FrameMaterial:"gregtech:aluminium"', None),
    ('gregtech:cable_single', 'PipeType:5,PipeMaterial:"copper",Connections:15,InsulationColor:255', None),
    ('gregtech:cable_hex',
     'PipeType:9,PipeMaterial:"copper",Connections:63,Covers:[{CoverId:"gregtech:conveyor.lv",Side:3b}]', None),
    ('gregtech:cable_octal', 'PipeType:8,PipeMaterial:"copper"', None),
    ('gregtech:wire_single', 'PipeType:0,PipeMaterial:"tin",Connections:3,FrameMaterial:"gregtech:steel"', None),
    ('gregtech:optical_pipe_normal', 'PipeType:0,Connections:12', None),
    ('gregtech:laser_pipe_normal', 'PipeType:0,Connections:48,InsulationColor:65280', None),
    ('gregtech:laser_pipe_normal', 'PipeType:0,Connections:63', None),
]
# Whether pipes draw with the pipe model rather than their renderers (step G5's switch).
PIPES_SWITCHED = True
PIPE_PARITY_LINE = re.compile(
    r'pipe parity: pipes=(\d+) looks=(\d+) framed=(\d+) covered=(\d+) active=(\d+) same=(\d+) differ=(\d+)'
    r' unmodelled=(\d+); swept states=(\d+) same=(\d+) differ=(\d+)')
MACHINE_PARITY_LINE = re.compile(
    r'machine parity: machines=(\d+) described=(\d+) covered=(\d+) same=(\d+) differ=(\d+) unmodelled=(\d+)'
    r'; registered described=(\d+) same=(\d+) differ=(\d+)')
SCENE_PREVIEW_LINE = re.compile(r'scene preview: machines=(\d+) empty=(\d+) missing=(\d+) unmodelled=(\d+)')
ITEM_PARITY_LINE = re.compile(r'item parity: items=(\d+) quads=(\d+) empty=(\d+) failed=(\d+) digest=([0-9a-f]+)')
ITEM_POSES_LINE = re.compile(
    r'item poses: stacks=(\d+) shots=(\d+) empty=(\d+) failed=(\d+) differ=(\d+) max_delta=([\d.]+)')
ITEM_SCREEN_LINE = re.compile(
    r'item screen(?: tagged| live| pipes| facades| variants)?: stacks=(\d+) frames=(\d+) draws_min=(\d+) draws_max=(\d+)'
    r' frame_ms_median=([\d.]+) frame_ms_mean=([\d.]+) frame_ms_p95=([\d.]+) submit_ms_median=([\d.]+)'
    r' submit_ms_p95=([\d.]+) frame_alloc_bytes_median=(\d+) submit_alloc_bytes_median=(\d+)'
    r' draw_alloc_bytes_median=(\d+)')
ITEM_MODELS_LINE = re.compile(r' models: built=(\d+) drawn_afresh=(\d+) kept=(\d+)')
ITEM_STACKS, ITEM_POSES = 29, 8  # what the item pose probe draws
# What the item parity probe records: this mod's items, the test addon's, and how many of either draw nothing. A new
# item is added here alone.
ITEM_COUNT, ADDON_ITEM_COUNT, ITEM_EMPTY = 2306, 10, 0
ITEM_ADDON_LINE = re.compile(r'item addon: items=(\d+) quads=(\d+) empty=(\d+) failed=(\d+)')
# the quads the helper fixture has and the generator it extends has not, and how many of them face up
ITEM_OWN_FACE = 'face helper-own-face own=1 up=1'
ITEM_THROW_QUADS = re.compile(r"throwing item quads: (\d+) of the missing model's (\d+)")
# the one log entry the item of the pipe whose renderer throws leaves until the next reload, its two placed, and the
# one of the pipe whose look names no pipe look
ITEM_BROKEN_PIPE_LOGGED = 'Could not draw the item of gtaddon:broken_pipe'
PIPE_BROKEN_LOGGED = 'Could not draw the pipe block gtaddon:broken_pipe'
PIPE_UNKNOWN_LOGGED = 'The pipe block gtaddon:unknown_look_pipe names the look gtaddon:no_such_look'
# how often the throwing drawing is run, and the one log entry it may leave behind until the next reload
ITEM_THROWS = 100
ITEM_BROKEN_LOGGED = 'Could not draw the item of gtaddon:broken_block'
# two facades that differ, drawn in both orders, each drawn as when it was drawn first
ITEM_SAME = [('facade-blue-after-red', 'facade-blue-first'), ('facade-red-after-blue', 'facade-red-first'),
             ('facade-model-b-after-a', 'facade-model-b-first'), ('facade-model-a-after-b', 'facade-model-a-first'),
             ('facade-live-after', 'facade-blue-first')]
ITEM_CACHE = ['facade cache colours=300 size=256', 'facade cache reloaded size=0']
ITEM_THROW_LOGGED = 'Could not draw the item of gtaddon:throwing'
ITEM_FIXTURE_LINE = re.compile(r'fixture (\S+) draws=(\d+) quads=(\d+) sha=([0-9a-f]+)(.*)$')
ITEM_SCREENS = [('', 'item-screen.txt'), (' tagged', 'item-screen-tagged.txt'), (' live', 'item-screen-live.txt'),
                (' pipes', 'item-screen-pipes.txt'), (' facades', 'item-screen-facades.txt'),
                (' variants', 'item-screen-variants.txt')]
# What the item fixture probe records. A pair is two drawings that differ: two moments of a clock, two stack counts, two
# tags or two partial ticks.
ITEM_MOVING = [f'{fixture}-clock{clock}-partial{partial}' for fixture in ('animated', 'time_pipe')
               for clock in (0, 10) for partial in (25, 75)]
# the animated machine in the hand and dropped, and at the start of a tick
ITEM_POSED = [f'animated-clock{clock}-partial25-{pose}' for clock in (0, 10) for pose in ('hand', 'dropped')]
ITEM_FIXTURES = ITEM_MOVING + ITEM_POSED + ['animated-clock0-partial0', 'animated-clock10-partial0'] + [
    'clock_look-clock0', 'clock_look-clock20', 'count-1', 'count-2', 'tag_pipe-red', 'tag_pipe-green', 'helper-item',
    'helper-placed', 'plain_machine', 'enchanted_machine', 'plain_pipe', 'enchanted_pipe', 'undescribed_pipe',
    'beam_pipe', 'broken_pipe',
    'facade-red-first', 'facade-blue-after-red',
    'facade-blue-first', 'facade-red-after-blue', 'facade-model-a-first', 'facade-model-b-after-a',
    'facade-model-b-first', 'facade-model-a-after-b', 'facade-live-before', 'facade-live-again', 'facade-live-after',
    'facade-broken', 'facade-next', 'toolbelt-plain', 'toolbelt-enchanted-tool', 'toolbelt-enchanted-belt']
ITEM_PAIRS = ([(f'{fixture}-clock0-partial{partial}', f'{fixture}-clock10-partial{partial}')
               for fixture in ('animated', 'time_pipe') for partial in (25, 75)]
              + [(f'{fixture}-clock{clock}-partial25', f'{fixture}-clock{clock}-partial75')
                 for fixture in ('animated', 'time_pipe') for clock in (0, 10)]
              + [(f'animated-clock0-partial25-{pose}', f'animated-clock10-partial25-{pose}')
                 for pose in ('hand', 'dropped')]
              + [('clock_look-clock0', 'clock_look-clock20'), ('count-1', 'count-2'),
                 ('tag_pipe-red', 'tag_pipe-green'), ('facade-red-first', 'facade-blue-first'),
                 ('facade-model-a-first', 'facade-model-b-after-a'), ('facade-model-b-first', 'facade-model-a-after-b'),
                 ('facade-live-again', 'facade-live-after'), ('undescribed_pipe', 'broken_pipe'),
                 ('beam_pipe', 'broken_pipe')])
FIXTURE_JAR = 'gt-consumer-fixture-*-srg.jar'
# The fixture's pipe that describes no look, drawn by its own renderer, and what that renderer draws it with.
FIXTURE_GLOW_PIPE = ('gtaddon:undescribed_pipe', 'PipeType:2,PipeMaterial:"gtaddon:fixture_alloy"')
FIXTURE_GLOW_TEXTURES = 'gtaddon:blocks/glow_pipe,gtaddon:blocks/glow_pipe_emissive'
# The fixture's pipes that need no material: one in a frame, drawn by its own renderer, one whose renderer throws and
# one whose look names no pipe look; and what each of them gives over all layers and sides (quads/distinct quads by
# texture, "other" the frame's)
FIXTURE_OPTICAL_PIPES = [('gtaddon:beam_pipe', 'PipeType:0,FrameMaterial:"gregtech:steel"'),
                         ('gtaddon:broken_pipe', 'PipeType:0'), ('gtaddon:unknown_look_pipe', 'PipeType:0')]
FIXTURE_OPTICAL_DRAWN = {'beam_pipe': '18/18{gtaddon:blocks/glow_pipe=6, gtaddon:blocks/glow_pipe_emissive=6, other=6}',
                         'broken_pipe': '0/0{}', 'unknown_look_pipe': '0/0{}'}
# What draws each fixture pipe block, and the colour its handler gives: an addon's own mapper or blockstate file and
# its own handler stand, and the rest get GregTech's.
FIXTURE_PIPES = {'mapped_pipe': 'own#none', 'baked_pipe': 'own#none', 'json_pipe': 'own#none',
                 'painted_pipe': 'pipe#123456', 'undescribed_pipe': 'pipe#ffffff', 'tag_pipe': 'pipe#ffffff',
                 'beam_pipe': 'pipe#ffffff'}
HIT_LINE = re.compile(r'hit: side=(\w+) action=(\w+) pos=(\S+) (.*)$')
COST_LINE = re.compile(r'picking cost: side=(\w+) kind=(\S+) traces=(\d+) ns/trace=([\d.]+) bytes/trace=([\d.]+)')
LOAD_CAUSE = re.compile(r'Java stack when loading (\S+):$')
LOAD_FRAME = re.compile(r'\bat ([\w$.]+)\.[\w$<>]+\(')


def load_cause_jvm(path):
    """JVM options that log the Java stack under every class the game loads to ``path``, in one file."""
    return ['-XX:+UnlockDiagnosticVMOptions', '-XX:LogClassLoadingCauseFor=*',
            f'-Xlog:class+load+cause=info:file={path}::filecount=0']


# The client's class of textures and cube renderers, which a dedicated server must never load (R-343).
TEXTURES = 'gregtech.client.renderer.texture.Textures'
# The client's item models, which a dedicated server must never load either.
ITEM_MODELS = ['gregtech.client.renderer.look.' + name
               for name in ('FacadeItemModel', 'ItemLooks', 'LookItemModel', 'MachineItemModel', 'PipeItemModel')]


def check_server_loads(checks, causes):
    """Checks that a server's log of load causes covers CodeChickenLib, that no GregTech frame loaded any of it, and
    that the server never loaded GregTech's client class of textures."""
    with open(causes, errors='replace') as lines:
        textures = textures_loaded(lines)
    checks.add('the server does not load the client class Textures', textures is None,
               'not loaded' if textures is None else f'loaded by {textures}')
    for name in ITEM_MODELS:
        with open(causes, errors='replace') as lines:
            frame = textures_loaded(lines, name)
        checks.add(f'the server does not load the client class {name.rsplit(".", 1)[1]}', frame is None,
                   'not loaded' if frame is None else f'loaded by {frame}')
    with open(causes, errors='replace') as lines:
        reached, loaded = loaded_by(lines)
    checks.add('the load causes cover CodeChickenLib, which the server loads for itself', loaded > 0,
               f'{loaded} CodeChickenLib classes in {causes.name}')
    checks.add('no CodeChickenLib class loads on the server under a GregTech frame', not reached,
               f'{loaded} CodeChickenLib classes loaded; under GregTech: '
               + (', '.join(f'{name} by {frame}' for name, frame in sorted(reached.items())) or 'none'))


def look_parity(lines):
    """The look parity probe's last line for each emissive policy: {policy: (renderers, states, differ, line)}."""
    found = {}
    for line in lines:
        match = re.search(r'look parity: policy=(\w+) renderers=(\d+) states=(\d+) same=\d+ differ=(\d+)', line)
        if match:
            found[match[1]] = (int(match[2]), int(match[3]), int(match[4]), line[match.start():])
    return found


def check_look_parity(checks, lines, report, folder):
    """Checks that every cube renderer drew its look in every state under each emissive policy; keeps the report."""
    if report.exists():
        shutil.copy(report, Path(folder) / report.name)
    found = look_parity(lines)
    for policy in LOOK_POLICIES:
        renderers, states, differ, line = found.get(policy, (0, 0, -1, f'no look parity line for {policy}'))
        checks.add(f'every cube renderer draws what its look describes, emissive {policy.lower()}',
                   renderers > 0 and states == renderers * 24 and differ == 0, line)


def machine_parity(line):
    """The machine parity probe's line: (machines, described, covered, same, differ, unmodelled) for the placed
    machines, unmodelled counting those the game draws with another model than the machine model, then
    (described, same, differ) for every registered machine drawn as an item; or None."""
    match = MACHINE_PARITY_LINE.search(line)
    return tuple(int(group) for group in match.groups()) if match else None


def check_machine_parity(checks, server, client, report, folder):
    """Has the client compare each machine's model with its drawing; checks that none differs; keeps the report."""
    server.send('say gtmachineparity')
    line = client.await_line(r'machine parity: ', 60)
    if report.exists():
        shutil.copy(report, Path(folder) / report.name)
    found = machine_parity(line)
    machines, _, covered, _, differ, unmodelled, _, _, registered_differ = found or (0, 0, 0, 0, -1, -1, 0, 0, -1)
    checks.add('every placed machine\'s model draws what its drawing draws, covers included',
               machines > len(PARITY_MACHINES) and covered >= sum('Covers:' in tag for _, tag in PARITY_MACHINES)
               and differ == 0, line)
    checks.add('the game draws every placed machine with the machine model', unmodelled == 0, line)
    checks.add('every registered machine that describes its look draws it as its drawing does',
               registered_differ == 0, line)


# A pipe seen in the pipe row by day: its centre differs from an empty slot's by at least this much mean luma.
PIPE_SEEN_MARGIN = 10
PIPE_BOX = (0.45, 0.45, 0.55, 0.55)  # the part of the screen a pipe's end face seen from facing fills


def magenta(path, box):
    """How many pixels of a box of a screenshot are the missing texture's magenta."""
    width, height, rows = gt_world.read_png(path)
    left, top, right, bottom = (int(box[0] * width), int(box[1] * height), int(box[2] * width),
                                int(box[3] * height))
    count = 0
    for row in rows[top:bottom]:
        for x in range(left, right):
            r, g, b = row[3 * x:3 * x + 3]
            count += r > 200 and g < 60 and b > 200
    return count


def check_pipe_pixels(server, drive, checks, player, pipe, empty):
    """By day, a pipe drawn from the pipe model shows on screen, in no missing texture, where an empty slot shows
    what lies behind."""
    look_at(server, player, *pipe)
    time.sleep(3)
    seen = Path(drive.send('screenshot', name='day-pipe.png')['path'])
    look_at(server, player, *empty)
    time.sleep(3)
    nothing = Path(drive.send('screenshot', name='day-no-pipe.png')['path'])
    at, behind = gt_world.brightness(seen, PIPE_BOX), gt_world.brightness(nothing, PIPE_BOX)
    checks.add('a pipe drawn from the pipe model shows where it stands',
               abs(at['mean'] - behind['mean']) >= PIPE_SEEN_MARGIN,
               f'mean luma {at["mean"]:.1f} at the pipe against {behind["mean"]:.1f} at an empty slot '
               f'(margin {PIPE_SEEN_MARGIN})')
    pink = magenta(seen, PIPE_BOX)
    checks.add('a pipe drawn from the pipe model shows no missing texture', pink == 0, f'{pink} magenta pixels')


def shoot_pipes(server, drive, player, slots):
    """By day, a screenshot of each pipe of the parity row seen from the north, named by its place in the row: the
    pictures a build's pipes are compared by with another build's."""
    for i, slot in enumerate(slots):
        look_at(server, player, *slot)
        time.sleep(2)
        drive.send('screenshot', name=f'pipe-row-{i:02d}.png')


def pipe_parity(line):
    """The pipe parity probe's line: (pipes, looks, framed, covered, active, same, differ, unmodelled, states,
    states same, states differ), or None."""
    match = PIPE_PARITY_LINE.search(line)
    return tuple(int(group) for group in match.groups()) if match else None


def check_pipe_parity(checks, server, client, report, folder, switched):
    """Has the client compare each pipe's model with its drawing, placed and in every state of its sides; checks that
    none differs and, once pipes draw with the model, that the game draws every pipe with it; keeps the report."""
    server.send('say gtpipeparity')
    line = client.await_line(r'pipe parity: ', 600)
    if report.exists():
        shutil.copy(report, Path(folder) / report.name)
    found = pipe_parity(line)
    pipes, _, framed, covered, _, _, differ, unmodelled, states, _, states_differ = found or (
        0, 0, 0, 0, 0, 0, -1, -1, 0, 0, -1)
    checks.add('every placed pipe\'s model draws what its drawing draws, frames and covers included',
               pipes >= len(PARITY_PIPES) and framed >= 3 and covered >= 2 and differ == 0, line)
    checks.add('every pipe look draws as its drawing does in every state of its sides', states > 0 and states_differ == 0,
               line)
    if switched:
        checks.add('the game draws every placed pipe with the pipe model', unmodelled == 0, line)


def scene_preview(line):
    """The scene preview probe's line: (machines, empty, missing, unmodelled), counting the machines drawn, those
    that drew no pixel, those that drew the missing texture's magenta and those the game gave another model; or
    None."""
    match = SCENE_PREVIEW_LINE.search(line)
    return tuple(int(group) for group in match.groups()) if match else None


def check_scene_preview(checks, server, client, game, folder):
    """Has the client draw machines in a detached preview scene, which no renderer meshes; checks that each draws
    with the machine model and no missing texture; keeps the report and the picture."""
    server.send('say gtscenepreview')
    line = client.await_line(r'scene preview: ', 60)
    for name in ('scene-preview.txt', 'scene-preview.png'):
        if (game / name).exists():
            shutil.copy(game / name, Path(folder) / name)
    machines, empty, missing, unmodelled = scene_preview(line) or (0, -1, -1, -1)
    checks.add('a preview scene drawn with no provider shows every machine with the machine model',
               machines == 3 and empty == 0 and missing == 0 and unmodelled == 0, line)


def textures_loaded(lines, name=TEXTURES):
    """From a log of load causes: None when Textures, or the class named, never loaded, else the first GregTech frame that loaded it, or
    'no GregTech frame'."""
    for line in lines:
        match = LOAD_CAUSE.search(line)
        if match and match.group(1) == name:
            for frame_line in lines:
                if LOAD_CAUSE.search(frame_line):
                    break
                frame = LOAD_FRAME.search(frame_line)
                if frame and frame.group(1).startswith('gregtech.'):
                    return frame.group(1)
            return 'no GregTech frame'
    return None


def loaded_by(lines, loaded='codechicken.', by='gregtech.'):
    """The classes named ``loaded...`` that loaded with a frame of a class named ``by...`` on the stack, from a log
    of load causes: {class: the first such frame's class}, and how many ``loaded...`` classes loaded at all."""
    found, count, current, culprit = {}, 0, None, None
    for line in lines:
        match = LOAD_CAUSE.search(line)
        if match:
            if current and culprit:
                found[current] = culprit
            current, culprit = match.group(1), None
            if current.startswith(loaded):
                count += 1
            else:
                current = None
            continue
        if current and culprit is None:
            frame = LOAD_FRAME.search(line)
            if frame and frame.group(1).startswith(by):
                culprit = frame.group(1)
    if current and culprit:
        found[current] = culprit
    return found, count
# The tools and the cover the click test hands out, each in its own hotbar slot.
WRENCH = 'gregtech:wrench'
SCREWDRIVER = 'gregtech:screwdriver'
SHUTTER = 'gregtech:meta_item_1 16 309'
# Measurements of picking run both sides on the shipping stack's collector and heap.
MEASURE_COLLECTOR, MEASURE_HEAP_MIB = 'G1', 10240
LOOK_SECONDS = 90  # at 30 frames a second or more, a window of the probe's 2,000 traces
CLICK_TICKS = 4000  # 1,000 clicks: ten windows of the probe's 100, so that the last ones have settled


def offline_uuid(name):
    """The UUID an offline-mode server gives a player name."""
    digest = bytearray(hashlib.md5(('OfflinePlayer:' + name).encode('utf-8')).digest())
    digest[6] = (digest[6] & 0x0F) | 0x30
    digest[8] = (digest[8] & 0x3F) | 0x80
    return str(uuid.UUID(bytes=bytes(digest)))


def mojangson(text):
    return '"' + text.replace('\\', '\\\\').replace('"', '\\"') + '"'


def setblock(x, y, z, meta_id, name=None, machine=None):
    tag = 'MetaId:' + mojangson(meta_id) + (',CustomName:' + mojangson(name) if name else '')
    if machine:
        tag += ',MetaTileEntity:{' + machine + '}'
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


def start_server(session, instance, log, jvm=(), heap_mib=SERVER_HEAP_MIB, collector=None):
    argv, cwd = session.command('server', instance, jvm=list(jvm) + HITS, heap_mib=heap_mib, collector=collector)
    server = Game('server', argv, cwd, log)
    server.await_line(DONE, START_TIMEOUT)
    return server


def save(server):
    return server.ask('save-all flush', r'Saved the (?:game|world)', 300)


def place(server, checks, x, y, z, meta_id, name=None, machine=None):
    """Places a machine and checks it is one: the game places the block for an unknown id too, empty."""
    line = server.ask(setblock(x, y, z, meta_id, name, machine), r'Block placed|could not|couldn\'t|failed|Cannot|Unknown')
    if 'Block placed' in line:
        line = server.ask(testforblock(x, y, z, meta_id, name), r'Successfully found|The block at|Cannot|failed')
    checks.add(f'place {meta_id} at {x} {y} {z}', 'Successfully found' in line, line)


def place_tagged(server, checks, x, y, z, block, tag):
    """Places a block with its tile's tag and checks the game placed it."""
    line = server.ask(f'setblock {x} {y} {z} {block} 0 replace {{{tag}}}',
                      r'Block placed|could not|couldn\'t|failed|Cannot|Unknown')
    checks.add(f'place {block} at {x} {y} {z}', 'Block placed' in line, line)


def place_pipe(server, checks, x, y, z):
    line = server.ask(f'setblock {x} {y} {z} {PIPE} 0 replace {{PipeType:0}}',
                      r'Block placed|could not|couldn\'t|failed|Cannot|Unknown')
    checks.add(f'place {PIPE} at {x} {y} {z}', 'Block placed' in line, line)


def no_auto_jump(client_folder):
    """Turns off the client's auto-jump, which jumps a player walking into a block a whole block high onto it."""
    options = Path(client_folder) / 'options.txt'
    lines = options.read_text(encoding='utf-8').splitlines() if options.exists() else []
    lines = [line for line in lines if not line.startswith('autoJump:')] + ['autoJump:false']
    options.write_text('\n'.join(lines) + '\n', encoding='utf-8')


def stopped(at, x, y, z):
    """Whether a player's reported position is (x, y, z), to within STOPPED."""
    return all(abs(at.get(axis, math.inf) - want) < STOPPED for axis, want in (('x', x), ('y', y), ('z', z)))


def walk_into(server, drive, checks, player, x, y, z, near, what):
    """Stands ``player`` on the floor north of the block at (x, y, z), facing it, walks forward for two seconds and
    checks the player stopped against the block's box, whose north face is ``near`` into the block."""
    server.send(f'tp {player} {x + 0.5} {y} {z - 2.5} 0 0')
    time.sleep(1.5)
    drive.send('key', name='key.forward', ticks=40)
    time.sleep(3)
    at = drive.send('status').get('player') or {}
    stop = z + near - PLAYER_HALF_WIDTH
    checks.add(f'{player} walks into {what} and stops against it', stopped(at, x + 0.5, y, stop),
               f'expected z {stop}: ' + json.dumps(at))


def stand_on(server, drive, checks, player, x, y, z, top, what):
    """Drops ``player`` onto the block at (x, y, z) and checks the player stands on its box, ``top`` above y."""
    server.send(f'tp {player} {x + 0.5} {y + 3} {z + 0.5}')
    time.sleep(4)
    at = drive.send('status').get('player') or {}
    checks.add(f'{player} stands on {what}', stopped(at, x + 0.5, y + top, z + 0.5),
               f'expected y {y + top}: ' + json.dumps(at))


def found(server, checks, x, y, z, meta_id, name=None, label='still there'):
    line = server.ask(testforblock(x, y, z, meta_id, name), r'Successfully found|The block at|Cannot|is not|failed')
    return checks.add(f'{meta_id} {label} at {x} {y} {z}', 'Successfully found' in line, line)


def start_client(session, instance, folder, name, drive, username=None, heap_mib=CLIENT_HEAP_MIB, collector=None,
                 jvm=()):
    replace = {'--gameDir': folder}
    if username:
        replace.update({'--username': username, '--uuid': offline_uuid(username)})
    argv, cwd = session.command('client', instance, jvm=drive.jvm() + HITS + list(jvm), replace=replace, heap_mib=heap_mib,
                                collector=collector)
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


def hold(server, drive, player, slot, item):
    """Puts ``item`` in hotbar slot ``slot`` (0 to 8) of ``player`` and selects it."""
    server.send(f'replaceitem entity {player} slot.hotbar.{slot} {item}')
    time.sleep(0.5)
    drive.send('key', name=f'key.hotbar.{slot + 1}', ticks=1)
    time.sleep(0.5)


def hits(game, since):
    """The hit lines a game wrote after its first ``since`` lines: (side, action, pos, the rest) each."""
    found = []
    for line in game.seen[since:]:
        match = HIT_LINE.search(line)
        if match:
            found.append(match.groups())
    return found


def costs(game):
    """The probe's lines of cost a game wrote: {side/kind: [(traces, ns a trace, bytes a trace)]}."""
    found = {}
    for line in game.seen:
        match = COST_LINE.search(line)
        if match:
            side, kind, traces, nanos, allocated = match.groups()
            found.setdefault(f'{side}/{kind}', []).append((int(traces), float(nanos), float(allocated)))
    return found


def hit_fields(hit):
    """A hit line's fields: action, pos, part, index, face and the point as three numbers."""
    _, action, pos, rest = hit
    fields = dict(item.split('=', 1) for item in rest.split() if '=' in item)
    fields.update(action=action, pos=pos)
    if 'point' in fields:
        fields['point'] = [float(v) for v in fields['point'].split(',')]
    return fields


def agree(client_hits, server_hits):
    """Whether the client and the server traced each click alike: the same action, block, part, index and face, and
    points no further apart than 1e-9 of a block on each axis. The pairs, each with the largest difference of its
    points, for the record."""
    pairs, same = [], bool(client_hits) and len(client_hits) == len(server_hits)
    for mine, theirs in zip(client_hits, server_hits):
        a, b = hit_fields(mine), hit_fields(theirs)
        keys = ('action', 'pos', 'part', 'index', 'face')
        gap = max((abs(x - y) for x, y in zip(a.get('point', []), b.get('point', []))), default=None)
        alike = all(a.get(k) == b.get(k) for k in keys) and (gap is None or gap <= 1e-9) and (
            ('point' in a) == ('point' in b))
        same = same and alike
        pairs.append({'client': ' '.join(mine[1:]), 'server': ' '.join(theirs[1:]), 'point_gap': gap,
                      'alike': alike})
    return same, pairs


def click(server, client, drive, checks, player, target, key, what, record, ticks=1, wait=1.5):
    """Has ``player`` look at the north face of ``target`` and press ``key``; checks the client and the server traced
    the click to the same hit, and adds the pairs to ``record``."""
    look_at(server, player, *target)
    since_client, since_server = len(client.seen), len(server.seen)
    drive.send('key', name=key, ticks=ticks)
    time.sleep(wait + ticks / 20)
    mine, theirs = hits(client, since_client), hits(server, since_server)
    same, pairs = agree(mine, theirs)
    record.append({'click': what, 'pairs': pairs, 'client_lines': len(mine), 'server_lines': len(theirs)})
    checks.add(f'{what}: the client and the server trace the click to the same hit', same,
               json.dumps(pairs[:2]) if pairs else f'client {len(mine)} lines, server {len(theirs)}')
    return same


def tool_clicks(server, client, drive, checks, player, machine, pipe, shot):
    """``player`` puts a cover on a pipe and on a machine, clicks both with a wrench and a screwdriver, then in
    survival breaks the machine with the wrench, a screenshot taken while the hit particles fly. Each click is traced
    on both sides; the hits are compared. The pairs of hits, for the record."""
    record = []
    hold(server, drive, player, 0, SHUTTER)
    click(server, client, drive, checks, player, pipe, 'key.use', 'a cover put on a pipe', record)
    click(server, client, drive, checks, player, machine, 'key.use', 'a cover put on a machine', record)
    hold(server, drive, player, 1, WRENCH)
    click(server, client, drive, checks, player, pipe, 'key.use', 'a wrench on a pipe with a cover', record)
    click(server, client, drive, checks, player, machine, 'key.use', 'a wrench on a machine with a cover', record)
    hold(server, drive, player, 2, SCREWDRIVER)
    click(server, client, drive, checks, player, pipe, 'key.use', 'a screwdriver on the cover of a pipe', record)
    click(server, client, drive, checks, player, machine, 'key.use', 'a screwdriver on the cover of a machine',
          record)
    hold(server, drive, player, 1, WRENCH)
    server.send(f'gamemode survival {player}')
    time.sleep(1)
    look_at(server, player, *machine)
    since_client, since_server = len(client.seen), len(server.seen)
    drive.send('key', name='key.attack', ticks=200)
    time.sleep(1.0)
    drive.send('screenshot', name=shot)
    time.sleep(10)
    mine, theirs = hits(client, since_client), hits(server, since_server)
    same, pairs = agree(mine[:1], theirs[:1])
    record.append({'click': 'breaking a machine', 'pairs': pairs})
    checks.add('breaking a machine: the client and the server trace the first hit alike', same,
               json.dumps(pairs[:1]) if pairs else f'client {len(mine)} lines, server {len(theirs)}')
    line = server.ask(f'testforblock {machine[0]} {machine[1]} {machine[2]} minecraft:air',
                      r'Successfully found|The block at|Cannot|failed')
    checks.add(f'{player} breaks the machine with a wrench', 'Successfully found' in line, line)
    server.send(f'gamemode creative {player}')
    # leave the hand empty, so that a later right click opens a machine's screen instead of wrenching it
    for slot in range(3):
        server.send(f'replaceitem entity {player} slot.hotbar.{slot} minecraft:air')
    time.sleep(1)
    return record


def scenario_server(session, args, checks):
    """A dedicated server: start, place machines, save, stop; start again, check them, save and stop again."""
    instance = session.instance_copy('server-instance')
    causes = session.folder / 'server-1-load-causes.log'
    server = start_server(session, instance, session.folder / 'server-1.log', jvm=load_cause_jvm(causes))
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
        # After start-up, placing and saving machines: what loaded by then is what a server needs for machines.
        check_server_loads(checks, causes)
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
    """A client joins a dedicated server, opens the main machine screens, sees emissive textures at night, walks into
    and stands on a machine and a pipe, and builds the shader programs."""
    instance = session.instance_copy('client-instance')
    causes = session.folder / 'server-load-causes.log'
    server = start_server(session, instance, session.folder / 'server.log', jvm=load_cause_jvm(causes))
    drive = Drive(session.folder / 'client-inbox', session.folder / 'client-outbox')
    games = [server]
    player = session.player['name']
    try:
        save(server)
        world = World(spawn_of(instance / 'server'))
        pipe_row = len(SCREENS) + 4 + len(PARITY_MACHINES)
        world.prepare(server, pipe_row + len(PARITY_PIPES))
        for i, (meta_id, _) in enumerate(SCREENS):
            place(server, checks, *world.slot(i), meta_id)
        for i, (meta_id, machine) in enumerate(PARITY_MACHINES):
            place(server, checks, *world.slot(len(SCREENS) + 4 + i), meta_id, machine=machine)
        for i, (block, tag, neighbour) in enumerate(PARITY_PIPES):
            x, y, z = world.slot(pipe_row + i)
            place_tagged(server, checks, x, y, z, block, tag)
            if neighbour:
                place_tagged(server, checks, x + 1, y, z, *neighbour)
        floor = {}
        for i, meta_id in enumerate((GLOWING, PLAIN)):
            x, y, z = world.slot(len(SCREENS) + i)
            floor[meta_id] = (x, y - 1, z)  # set into the floor, its top seen from above
            place(server, checks, *floor[meta_id], meta_id)
        machine, pipe = world.slot(len(SCREENS) + 2), world.slot(len(SCREENS) + 3)
        place(server, checks, *machine, PLAIN)
        place_pipe(server, checks, *pipe)
        no_auto_jump(instance / 'client')
        client = start_client(session, instance, instance / 'client', 'client', drive, jvm=LOOK_PARITY)
        games.append(client)
        joined(server, player, client)
        status = drive.await_world()
        checks.add('the client joins the server', True, json.dumps(status.get('player')))
        check_look_parity(checks, client.seen, instance / 'client' / 'look-parity.txt', session.folder)
        time.sleep(10)  # the chunks around the player arrive and are meshed
        check_machine_parity(checks, server, client, instance / 'client' / 'machine-parity.txt', session.folder)
        check_pipe_parity(checks, server, client, instance / 'client' / 'pipe-parity.txt', session.folder,
                          PIPES_SWITCHED)
        check_scene_preview(checks, server, client, instance / 'client', session.folder)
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
        server.ask('time set 6000', r'Set the time to 6000')
        look_at(server, player, *floor[GLOWING], top=True)
        time.sleep(4)
        day = gt_world.brightness(Path(drive.send('screenshot', name='day-emissive.png')['path']), TOP_BOX)
        # An emissive face is lit fully whatever the time: by day its brightest part stays near the night's.
        checks.add('the creative chest\'s emissive top is drawn lit by day as at night',
                   day['p95'] >= lit['p95'] - EMISSIVE_MARGIN,
                   f'p95 luma {day["p95"]} by day against {lit["p95"]} at night (margin {EMISSIVE_MARGIN})')
        quadruple = next(i for i, (block, _, _) in enumerate(PARITY_PIPES) if block.endswith('_quadruple'))
        check_pipe_pixels(server, drive, checks, player, world.slot(pipe_row + quadruple),
                          world.slot(pipe_row + len(PARITY_PIPES)))
        shoot_pipes(server, drive, player, [world.slot(pipe_row + i) for i in range(len(PARITY_PIPES))])
        server.ask('time set 18000', r'Set the time to 18000')
        # The game collides the player with the boxes a machine and a pipe give, on the client as it moves and on
        # the server as it checks the move.
        walk_into(server, drive, checks, player, *machine, 0.0, 'a machine')
        stand_on(server, drive, checks, player, *machine, 1.0, 'a machine')
        walk_into(server, drive, checks, player, *pipe, PIPE_NEAR, 'a pipe')
        stand_on(server, drive, checks, player, *pipe, PIPE_TOP, 'a pipe')
        clicks = tool_clicks(server, client, drive, checks, player, machine, pipe, 'breaking.png')
        server.send(f'op {player}')
        time.sleep(1)
        drive.send('chat', text='/gt reloadshaders')
        built = client.await_line(r'Built \d+ of \d+ GTCEu shader programs', 30)
        checks.add('the client builds every shader program', re.search(r'Built (\d+) of \1 ', built), built)
        # After building them the client draws a known image through each program into a framebuffer of its own
        # and reads it back: one line per program, then the count of programs that drew.
        drew = client.await_line(r'GTCEu shader draw check: \d+ of \d+ programs drew', 30)
        lines = [line for line in client.seen if 'GTCEu shader draw check ' in line]
        checks.add('every shader program draws into its target with no GL error',
                   re.search(r'check: (\d+) of \1 programs drew', drew), '; '.join(lines[-3:]) or drew)
        drive.send('quit')
        client.process.wait(120)
        server.await_line(rf'{player} left the game', 60)
        checks.add('the client leaves the server', True)
        checks.add('the server stops', server.stop() == 0)
    finally:
        for game in games:
            game.kill()
    checks.logs(*games)
    if causes.exists():
        check_server_loads(checks, causes)
    return {'instance': str(instance), 'clicks': clicks}


def scenario_clients(session, args, checks):
    """Two clients on one server; the first lands on and walks into a machine and a pipe in sight of the second, then
    the second leaves and joins again while the first stays."""
    instance = session.instance_copy('clients-instance')
    copy_tree(instance / 'client', instance / 'client2')
    causes = session.folder / 'server-load-causes.log'
    server = start_server(session, instance, session.folder / 'server.log', jvm=load_cause_jvm(causes))
    first = session.player['name']
    drive1 = Drive(session.folder / 'client1-inbox', session.folder / 'client1-outbox')
    drive2 = Drive(session.folder / 'client2-inbox', session.folder / 'client2-outbox')
    games = [server]
    try:
        save(server)
        world = World(spawn_of(instance / 'server'))
        world.prepare(server, 5)
        place(server, checks, *world.slot(0), EMISSIVE)
        place(server, checks, *world.slot(1), 'gregtech:super_chest.lv')
        place_pipe(server, checks, *world.slot(2))
        place(server, checks, *world.slot(3), PLAIN)
        place_pipe(server, checks, *world.slot(4))
        no_auto_jump(instance / 'client')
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
        # The first player falls onto a machine; the server sends its landing particles to both clients as a
        # PacketBlockParticle, which each client reads and plays.
        x, y, z = world.slot(0)
        server.send(f'tp {first} {x + 0.5} {y + 9} {z + 0.5}')
        time.sleep(5)
        landed = drive1.send('status').get('player') or {}
        on_top = abs(landed.get('y', 0) - (y + 1)) < 0.1
        checks.add('the first player lands on a machine in sight of the second', on_top, json.dumps(landed))
        stand_on(server, drive1, checks, first, *world.slot(2), PIPE_TOP, 'a pipe in sight of the second')
        walk_into(server, drive1, checks, first, *world.slot(0), 0.0, 'a machine in sight of the second')
        walk_into(server, drive1, checks, first, *world.slot(2), PIPE_NEAR, 'a pipe in sight of the second')
        clicks = tool_clicks(server, client1, drive1, checks, first, world.slot(3), world.slot(4), 'first-breaking.png')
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
    if causes.exists():
        check_server_loads(checks, causes)
    return {'instance': str(instance), 'clicks': clicks}


def scenario_picking(session, args, checks):
    """What picking costs and whether the client and the server agree on each hit. A client joins a
    dedicated server, both on the G1 collector with 10 GiB; covers go on a pipe and a machine; the
    player looks at each for LOOK_SECONDS, which traces the crosshair every frame, then holds the use key on each for
    CLICK_TICKS, a click every four ticks traced on both sides. Every hit of every click is compared; the costs the
    probe writes, by side and kind, go into the results."""
    instance = session.instance_copy('picking-instance')
    server = start_server(session, instance, session.folder / 'server.log', heap_mib=MEASURE_HEAP_MIB,
                          collector=MEASURE_COLLECTOR)
    drive = Drive(session.folder / 'client-inbox', session.folder / 'client-outbox')
    games = [server]
    player = session.player['name']
    record = {'collector': MEASURE_COLLECTOR, 'heap_mib': MEASURE_HEAP_MIB}
    try:
        save(server)
        world = World(spawn_of(instance / 'server'))
        world.prepare(server, 2)
        pipe, machine = world.slot(0), world.slot(1)
        place_pipe(server, checks, *pipe)
        place(server, checks, *machine, PLAIN)
        client = start_client(session, instance, instance / 'client', 'client', drive, heap_mib=MEASURE_HEAP_MIB,
                              collector=MEASURE_COLLECTOR)
        games.append(client)
        joined(server, player, client)
        drive.await_world()
        time.sleep(10)
        clicks = []
        hold(server, drive, player, 0, SHUTTER)
        click(server, client, drive, checks, player, pipe, 'key.use', 'a cover put on a pipe', clicks)
        click(server, client, drive, checks, player, machine, 'key.use', 'a cover put on a machine', clicks)
        hold(server, drive, player, 0, 'minecraft:air')
        for target in (pipe, machine):
            look_at(server, player, *target)
            time.sleep(LOOK_SECONDS)
        # an empty hand on a pipe: its cover's click, which changes nothing; a wrench on a machine, which opens no
        # screen
        click(server, client, drive, checks, player, pipe, 'key.use', 'clicks on a covered pipe', clicks,
              ticks=CLICK_TICKS)
        hold(server, drive, player, 1, WRENCH)
        click(server, client, drive, checks, player, machine, 'key.use', 'wrench clicks on a covered machine',
              clicks, ticks=CLICK_TICKS)
        record['clicks'] = [{k: v for k, v in c.items() if k != 'pairs'} | {
            'alike': sum(1 for p in c['pairs'] if p['alike']), 'first': c['pairs'][:1],
            'largest_point_gap': max((p['point_gap'] or 0 for p in c['pairs']), default=None)} for c in clicks]
        drive.send('quit')
        client.process.wait(120)
        server.await_line(rf'{player} left the game', 60)
        checks.add('the server stops', server.stop() == 0)
    finally:
        for game in games:
            game.kill()
    record['costs'] = {'server': costs(server)} | ({'client': costs(games[1])} if len(games) > 1 else {})
    for side, found in record['costs'].items():
        for key, windows in found.items():
            print(f'cost {key}: ' + '; '.join(f'{n} traces {ns:.1f} ns {b:.1f} B' for n, ns, b in windows),
                  flush=True)
    checks.add('the probe wrote the client\'s cost of looking at a pipe',
               'client/look-pipe' in record['costs'].get('client', {}))
    checks.add('the probe wrote the server\'s cost of clicks on a pipe',
               'server/click-pipe' in record['costs'].get('server', {}))
    checks.logs(*games)
    record['instance'] = str(instance)
    return record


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
    layout = gt_world.world_layout(world)
    if layout == 'cubature:regions':
        name, *at = gt_world.cube_region_of(x, y, z)
        region = world / 'cubes' / name.replace('.3dr', '.region')
        part, read, write = 'cube', gt_world.read_stored_cube, gt_world.write_stored_cube
    elif layout == 'region3d':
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


def item_parity(line):
    """The item parity probe's line: (items, quads, empty, failed, digest), or None."""
    match = ITEM_PARITY_LINE.search(line)
    return (*(int(group) for group in match.groups()[:4]), match[5]) if match else None


def item_counts_hold(found):
    """Whether the parity probe's two lines, ``item_parity``'s answer and the addon's, hold the expected items, none
    of them empty or failed, and the first some quads."""
    own, addon = found
    return (own is not None and addon is not None and (own[0], own[2], own[3]) == (ITEM_COUNT, ITEM_EMPTY, 0)
            and own[1] > 0 and (addon[0], addon[2], addon[3]) == (ADDON_ITEM_COUNT, ITEM_EMPTY, 0) and addon[1] > 0)


def item_addon(line):
    """The addon's line of the item parity probe: (items, quads, empty, failed), or None."""
    match = ITEM_ADDON_LINE.search(line)
    return tuple(int(group) for group in match.groups()) if match else None


def item_throw(lines):
    """What the throw report says: (calls of the throwing drawing, outcome), or None."""
    found = dict(line.split(': ', 1) for line in lines if ': ' in line)
    if 'throwing drawing calls' not in found or 'outcome' not in found:
        return None
    return int(found['throwing drawing calls']), found['outcome']


def item_throw_holds(lines):
    """Whether the throwing drawing was run every time it was asked for, what it threw was caught, and it left nothing
    behind: no context stack, open tessellator or pushed matrix, and the next item drawn as before."""
    found = item_throw(lines)
    return (found == (ITEM_THROWS, 'caught') and 'context stack left set: false' in lines
            and 'tessellator left drawing: false' in lines
            and 'matrices left pushed: modelview=0 projection=0; item depth left raised by 0.0' in lines
            and 'next item: as before' in lines
            # the game's tessellator holds what the missing model wrote and nothing of the drawing that threw
            and any(left == right for left, right in
                    (match.groups() for match in map(ITEM_THROW_QUADS.fullmatch, lines) if match)))


def item_poses(line):
    """The item pose probe's line: (stacks, shots, empty, failed, matrices that differ, largest difference), or None."""
    match = ITEM_POSES_LINE.search(line)
    return (*(int(group) for group in match.groups()[:5]), float(match[6])) if match else None


def item_screen(line):
    """The item screen measurement's line: (stacks, frames, fewest draws, most draws, frame ms median, mean and p95,
    submit ms median and p95, bytes allocated a frame, a submission and a draw), or None."""
    match = ITEM_SCREEN_LINE.search(line)
    if not match:
        return None
    found = match.groups()
    return (*(int(group) for group in found[:4]), *(float(group) for group in found[4:9]),
            *(int(group) for group in found[9:]))


def item_fixtures(lines):
    """The fixtures of the item fixture probe's report: name to what was drawn (draws, quads and the digests)."""
    found = {}
    for line in lines:
        match = ITEM_FIXTURE_LINE.match(line)
        if match:
            rest = dict(part.split('=', 1) for part in match[5].split())
            found[match[1]] = {'draws': int(match[2]), 'quads': int(match[3]), 'sha': match[4], **rest}
    return found


def fixtures_alike(found, one, two):
    """Whether two fixtures were drawn alike: the same vertices and the same picture."""
    return all(found[one].get(key) == found[two].get(key) for key in ('sha', 'picture'))


def add_artifact(session, pattern, instance):
    """Puts the artifact of the played tree whose file name matches ``pattern`` into both sides' mods."""
    tree = session.record['launch']['tree']
    index = Path(session.roots['cache']).parents[1] / 'store/index/gtceur' / f'{tree}.json'
    artifacts = json.loads(index.read_text())['artifacts']
    names = [name for name in artifacts if fnmatch.fnmatch(name, pattern)]
    if len(names) != 1:
        raise SessionError(f'{index} holds {len(names)} artifacts named {pattern}: build this tree with wb check')
    jar = store_file(session, artifacts[names[0]]['sha256'])
    for side in ('server', 'client'):
        (instance / side / 'mods' / names[0]).write_bytes(jar.read_bytes())


def check_fixture_pipes(checks, server, client, drive, player, floor):
    """An addon's pipe blocks: GregTech's defaults where they bring nothing, their own where they do; placed pipes that
    describe no look drawn by their own renderer, its emissive texture glowing at night, each quad once; and a
    screenshot of the one that needs no material, placed and held."""
    time.sleep(10)  # the chunks around the player arrive and are meshed
    shots = {}
    for label, slot in (('pipe', floor[0]), ('plain', floor[1])):
        look_at(server, player, *slot, top=True)
        time.sleep(4)
        shots[label] = gt_world.brightness(Path(drive.send('screenshot', name=f'fixture-{label}.png')['path']), TOP_BOX)
    checks.add('an addon pipe that describes no look glows at night with its own emissive texture',
               shots['pipe']['p95'] - shots['plain']['p95'] >= EMISSIVE_MARGIN,
               f'p95 luma {shots["pipe"]["p95"]} against the hull\'s {shots["plain"]["p95"]}'
               f' (margin {EMISSIVE_MARGIN})')
    look_at(server, player, *floor[2], top=True)
    time.sleep(4)
    drive.send('screenshot', name='fixture-beam-placed.png')
    server.ask(f'replaceitem entity {player} slot.weapon.mainhand gtaddon:beam_pipe', r'Replaced|Could not|Unknown')
    time.sleep(4)
    drive.send('screenshot', name='fixture-beam-held.png')
    server.ask(f'replaceitem entity {player} slot.weapon.mainhand minecraft:air', r'Replaced|Could not|Unknown')
    server.send('say gtfixturepipes')
    line = client.await_line(r'fixture pipes: ', 120)
    for name, expected in FIXTURE_PIPES.items():
        checks.add(f'the {name} is drawn and tinted as {expected}', f' {name}={expected}' in line, line)
    checks.add('the placed pipe is drawn with the textures of its own renderer',
               f'; placed={FIXTURE_GLOW_TEXTURES};' in line, line)
    for name, expected in FIXTURE_OPTICAL_DRAWN.items():
        checks.add(f'the placed {name} gives {expected}', f'; {name}={expected}' in line, line)


def scenario_items(session, args, checks):
    """How items are drawn: a client on a dedicated server, both on the G1 collector with 10 GiB and with the test
    addon beside the mod, records every machine and pipe item's drawing, draws a list of stacks in every pose and
    compares the pose matrices with OrthLib's, measures six screens of 54 stacks, records the addon's fixtures and
    last what a drawing that throws leaves behind. The reports, vertices and pictures are kept in the session's items
    folder; a matrix that differs is recorded, not a failure."""
    instance = session.instance_copy('items-instance')
    add_artifact(session, FIXTURE_JAR, instance)
    server = start_server(session, instance, session.folder / 'server.log', heap_mib=MEASURE_HEAP_MIB,
                          collector=MEASURE_COLLECTOR)
    drive = Drive(session.folder / 'client-inbox', session.folder / 'client-outbox')
    games = [server]
    player = session.player['name']
    record = {'collector': MEASURE_COLLECTOR, 'heap_mib': MEASURE_HEAP_MIB}
    folder = instance / 'client'
    try:
        save(server)
        world = World(spawn_of(instance / 'server'))
        world.prepare(server, 6)
        floor = []
        for i in range(1, 6):
            x, y, z = world.slot(i)
            floor.append((x, y - 1, z))  # set into the floor, its top seen from above
        place_tagged(server, checks, *floor[0], *FIXTURE_GLOW_PIPE)
        place(server, checks, *floor[1], PLAIN)
        for position, pipe in zip(floor[2:], FIXTURE_OPTICAL_PIPES):
            place_tagged(server, checks, *position, *pipe)
        # the screen's probe puts a counter into the game's tessellator, a final field
        client = start_client(session, instance, folder, 'client', drive, heap_mib=MEASURE_HEAP_MIB,
                              collector=MEASURE_COLLECTOR,
                              jvm=LOOK_PARITY + ['--enable-final-field-mutation=ALL-UNNAMED'])
        games.append(client)
        joined(server, player, client)
        drive.await_world()
        check_fixture_pipes(checks, server, client, drive, player, floor)
        # looking straight up, so that as little of the world as can be is drawn behind the screen
        x, y, z = world.slot(0)
        server.send(f'tp {player} {x + 0.5} {y} {z + 0.5} 0 -90')
        time.sleep(10)

        server.send('say gtitemparity')
        line = client.await_line(r'item parity: ', 600)
        addon = (folder / 'item-parity-addon.txt').read_text().splitlines()[-1]
        found = item_parity(line), item_addon(addon)
        checks.add(f'the {ITEM_COUNT} items of this mod and the {ADDON_ITEM_COUNT} of the test addon draw into their'
                   ' recordings, none empty', item_counts_hold(found), f'{line}; {addon}')

        server.send('say gtitemposes')
        line = client.await_line(r'item poses: ', 300)
        found = item_poses(line)
        checks.add('every stack of the list shows in every pose', found is not None and found[0] == ITEM_STACKS
                   and found[1] == ITEM_STACKS * ITEM_POSES and found[2] == 0 and found[3] == 0, line)

        for screen, name in ITEM_SCREENS:
            measured = {'load_average_before': os.getloadavg()}
            server.send(f'say gtitemmeasure{screen}')
            line = client.await_line(rf'item screen{screen}: ', 300)
            measured['load_average_after'] = os.getloadavg()
            measured['screen'] = found = item_screen(line)
            models = [ITEM_MODELS_LINE.search(seen) for seen in client.seen if f'item screen{screen} models: ' in seen]
            measured['models'] = tuple(int(n) for n in models[-1].groups()) if models and models[-1] else None
            # a cache of this many at most (ItemLooks.BOUND)
            checks.add(f'the{screen} screen keeps its models within the bound', bool(measured['models'])
                       and measured['models'][2] <= 1024, f'built, drawn afresh, kept: {measured["models"]}')
            checks.add(f'the warm{screen} screen builds no item model', bool(measured['models'])
                       and measured['models'][0] == 0, f'built, drawn afresh: {measured["models"]}')
            checks.add(f'the{screen} screen of 54 stacks is measured', found is not None and found[0] == 54
                       and found[1] > 0 and found[2] >= 54, line)
            record[name.removesuffix('.txt')] = measured

        server.send('say gtitemfixtures')
        line = client.await_line(r'item fixtures: ', 300)
        report = folder / 'item-fixtures.txt'
        lines = report.read_text().splitlines() if report.exists() else []
        found = item_fixtures(lines)
        missing = [name for name in ITEM_FIXTURES if found.get(name, {}).get('quads', 0) == 0]
        checks.add('every fixture is present and drawn', not missing and 'failed=0' in line and 'empty=0' in line,
                   f'{line}; missing or empty: {missing}' if missing else line)
        if not missing:
            for one, two in ITEM_PAIRS:
                checks.add(f'{one} and {two} differ', not fixtures_alike(found, one, two))
            for one, two in ITEM_SAME:
                checks.add(f'{one} is drawn as {two}', fixtures_alike(found, one, two))
            broken = [line for line in lines if line.startswith('missing facade-broken ')]
            checks.add('a facade whose model throws draws the missing model', bool(broken) and bool(
                re.fullmatch(r'missing facade-broken quads=(\d+) of=\1', broken[0])), '; '.join(broken))
            for belt in ('toolbelt-enchanted-tool', 'toolbelt-enchanted-belt'):
                checks.add(f'the {belt} draws its glint', found[belt]['draws'] > found['toolbelt-plain']['draws'],
                           f"{found[belt]['draws']} draws, plain {found['toolbelt-plain']['draws']}")
            checks.add('the facade plates stay within their bound and are dropped on a reload',
                       all(line in lines for line in ITEM_CACHE), '; '.join(l for l in lines if 'facade cache' in l))
            checks.add('an enchanted pipe is pictured with its glint', (folder / 'item-fixtures/plain_pipe.png')
                       .read_bytes() != (folder / 'item-fixtures/enchanted_pipe.png').read_bytes())
            missing_model = [line for line in lines if line.startswith('missing broken_pipe ')]
            checks.add('a pipe whose renderer throws draws the missing model as an item', bool(missing_model) and bool(
                re.fullmatch(r'missing broken_pipe quads=(\d+) of=\1', missing_model[0])), '; '.join(missing_model))
            checks.add('the helper override draws its own face, as an item and placed', ITEM_OWN_FACE in lines
                       and found['helper-placed']['quads'] == found['helper-item']['quads'],
                       '; '.join(line for line in lines if line.startswith(('face ', 'fixture helper-'))))
            # what today's drawing does, kept as findings and not judged
            record['findings'] = {
                'animated_partial_ticks_change_its_item': not all(
                    fixtures_alike(found, f'animated-clock{clock}-partial25', f'animated-clock{clock}-partial75')
                    for clock in (0, 10)),
                'blue_facade_drawn_after_red_is_drawn_as_red':
                    fixtures_alike(found, 'facade-blue-after-red', 'facade-red-first'),
                'red_facade_drawn_after_blue_is_drawn_as_blue':
                    fixtures_alike(found, 'facade-red-after-blue', 'facade-blue-first'),
                'enchantment_changes_nothing_drawn': {
                    kind: all(found[f'plain_{kind}'].get(key) == found[f'enchanted_{kind}'].get(key)
                              for key in ('draws', 'sha', 'mask'))
                    for kind in ('machine', 'pipe')},
                'draws': {name: found[name]['draws'] for name in ITEM_FIXTURES}}

        # last: it breaks the client's drawing on purpose and mends it
        server.send('say gtitemthrow')
        line = client.await_line(r'item throw: ', 120)
        report = folder / 'item-throw.txt'
        record['throw'] = report.read_text().splitlines() if report.exists() else []
        record['throw_outcome'] = item_throw(record['throw'])
        checks.add(f'the drawing that throws, run {ITEM_THROWS} times, is caught and leaves nothing behind',
                   'item throw: done' in line and item_throw_holds(record['throw']), '; '.join(record['throw']) or line)
        logged = [line for line in client.seen if ITEM_THROW_LOGGED in line]
        checks.add('the drawing that throws is logged once', len(logged) == 1, f'{len(logged)} entries')

        logged = [line for line in client.seen if ITEM_BROKEN_LOGGED in line]
        checks.add('the facade whose model throws is logged once', len(logged) == 1, f'{len(logged)} entries')

        for name, entry in (('pipe whose item drawing throws', ITEM_BROKEN_PIPE_LOGGED),
                            ('placed pipe whose drawing throws', PIPE_BROKEN_LOGGED),
                            ('placed pipe that names no look', PIPE_UNKNOWN_LOGGED)):
            logged = [line for line in client.seen if entry in line]
            checks.add(f'the {name} is logged once', len(logged) == 1, f'{len(logged)} entries')

        drive.send('quit')
        client.process.wait(120)
        server.await_line(rf'{player} left the game', 60)
        checks.add('the server stops', server.stop() == 0)
    finally:
        for game in games:
            game.kill()
        kept = session.folder / 'items'
        kept.mkdir(exist_ok=True)
        for path in sorted(folder.glob('item-*')):
            if path.is_dir():
                shutil.copytree(path, kept / path.name, dirs_exist_ok=True)
            else:
                shutil.copy(path, kept / path.name)
    checks.logs(*games, ignore=(ITEM_THROW_LOGGED, ITEM_BROKEN_PIPE_LOGGED, PIPE_BROKEN_LOGGED, PIPE_UNKNOWN_LOGGED,
                                ITEM_BROKEN_LOGGED, 'fixture drawing fails', 'fixture pipe drawing fails',
                                'fixture model fails'))
    record['instance'] = str(instance)
    return record


SCENARIOS = {'items': scenario_items, 'server': scenario_server, 'client': scenario_client, 'clients': scenario_clients,
             'upgrade': scenario_upgrade, 'picking': scenario_picking}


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
