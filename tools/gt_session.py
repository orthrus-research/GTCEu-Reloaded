"""A Workbench driver session as GTCEuR's game tests use it: the instance, its command lines, the processes they
start and the client's drive agent.

Workbench builds the instance of a launch, takes the GPU lease and runs the launch's declared driver
(``wb play gtceur:check --driver <name>``) with WB_INSTANCE (the receipt, instance.json: every file by SHA-256 and
the server's and client's command lines, with {instance}, {cache} and {jdk:N} in their paths), WB_SESSION (the
session folder, with session.json: the port, the JDK and the session's JVM options) and, on a hidden desktop,
WB_DESKTOP_LAUNCHER (the program that starts the client there). A test works on copies of the instance in the
session folder and keeps what it saw there: the named instance keeps no test's world.
"""
from __future__ import annotations

import hashlib
import json
import os
import queue
import re
import shutil
import subprocess
import sys
import threading
import time
from pathlib import Path

PLACEHOLDER = re.compile(r'\{([a-z]+(?::[0-9]+)?)\}')
LINKED = ('server/libraries', 'server/mods', 'client/mods', 'client/natives')
LEFT_BEHIND = ('logs', 'crash-reports', 'screenshots', 'java-tmp', 'wb-inbox', 'wb-outbox')
COLOUR = re.compile(r'\x1b\[[0-9;]*m')


class SessionError(RuntimeError):
    pass


def sha256(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def read_json(path):
    return json.loads(Path(path).read_text(encoding='utf-8'))


def write_json(path, value):
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    Path(path).write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')


def expand(argv, roots):
    """A receipt's command line with {instance}, {cache}, {jdk:N} and {port} filled in."""
    def one(match):
        if match.group(1) not in roots:
            raise SessionError('the receipt names {' + match.group(1) + '}, which this session does not fill')
        return str(roots[match.group(1)]).rstrip('/')
    return [PLACEHOLDER.sub(one, str(token)) for token in argv]


def runtime_cache(receipt, receipt_path, environ=os.environ):
    """The runtime cache the receipt's {cache} paths are under: the first candidate holding the receipt's asset index
    by its SHA-256. Candidates: WB_RUNTIME_CACHE, then out/cache/runtime beside the lab folder the instance is in."""
    index = receipt['runtime']['asset_index']['path']
    digest = receipt['files'][index]['sha256']
    relative = index[len('{cache}/'):]
    candidates = []
    if environ.get('WB_RUNTIME_CACHE'):
        candidates.append(Path(environ['WB_RUNTIME_CACHE']))
    instance = Path(receipt_path).resolve().parent
    for parent in instance.parents:
        if parent.name == 'lab':
            candidates.append(parent.parent / 'out/cache/runtime')
            break
    for root in candidates:
        if (root / relative).is_file() and sha256(root / relative) == digest:
            return root
    raise SessionError('no runtime cache holds the receipt\'s asset index ' + relative + '; name it in WB_RUNTIME_CACHE')


def set_property(path, key, value):
    """Sets ``key=value`` in a .properties file (server.properties), adding it when missing."""
    path = Path(path)
    lines = path.read_text(encoding='utf-8').splitlines() if path.exists() else []
    found = False
    for i, line in enumerate(lines):
        if line.split('=', 1)[0] == key:
            lines[i], found = f'{key}={value}', True
    if not found:
        lines.append(f'{key}={value}')
    path.write_text('\n'.join(lines) + '\n', encoding='utf-8')


def copy_tree(source, target, skip=()):
    """A copy of ``source`` in ``target``: JARs and the read-only folders hard-linked, the rest copied, without the
    relative paths in ``skip`` and what an earlier game left behind."""
    source, target = Path(source), Path(target)
    if target.exists():
        raise SessionError('the copy\'s folder exists already: ' + str(target))
    skipped = {tuple(Path(s).parts) for s in skip}
    for directory, folders, files in os.walk(source):
        here = Path(directory)
        relative = here.relative_to(source)
        folders[:] = [f for f in folders if (relative / f).parts not in skipped and f not in LEFT_BEHIND]
        (target / relative).mkdir(parents=True, exist_ok=True)
        for name in files:
            key = (relative / name).as_posix()
            if name.endswith('.jar') or any(key.startswith(prefix + '/') for prefix in LINKED):
                try:
                    os.link(here / name, target / relative / name)
                    continue
                except OSError:
                    pass
            shutil.copy2(here / name, target / relative / name)
    return target


class Session:
    """The driver session Workbench runs this process in."""

    def __init__(self, receipt_path, folder, environ=os.environ):
        self.receipt_path = Path(receipt_path)
        self.folder = Path(folder)
        self.receipt = read_json(self.receipt_path)
        if self.receipt.get('schema') != 'wb.lab.instance/1':
            raise SessionError(f'{self.receipt_path} is not an instance receipt')
        self.record = read_json(self.folder / 'session.json')
        self.instance = self.receipt_path.parent
        (major, _), = self.receipt['jdk'].items()
        self.jdk_root = f'jdk:{major}'
        self.roots = {'instance': self.instance, 'cache': runtime_cache(self.receipt, self.receipt_path, environ),
                      self.jdk_root: Path(self.record['jdk']['home']), 'port': self.record['inputs']['port']}
        self.jvm = self.record['inputs'].get('jvm') or {}
        self.launcher = environ.get('WB_DESKTOP_LAUNCHER') or None
        self.desktop = environ.get('WB_DESKTOP') or None
        self.player = self.receipt['player']

    @classmethod
    def from_environment(cls, environ=os.environ):
        missing = [name for name in ('WB_INSTANCE', 'WB_SESSION') if not environ.get(name)]
        if missing:
            raise SessionError('not in a driver session (no ' + ', '.join(missing) + '): run it as the launch\'s '
                               'driver, wb play gtceur:check --driver <name> --desktop hidden')
        return cls(environ['WB_INSTANCE'], environ['WB_SESSION'], environ)

    @property
    def port(self):
        return int(self.roots['port'])

    def instance_copy(self, name):
        """A copy of the instance in the session folder, without its world, its server on the session's port, open to
        more than one player and without spawn protection, which keeps players who are not operators from using
        blocks near the spawn."""
        target = copy_tree(self.instance, self.folder / name, skip=('server/world',))
        set_property(target / 'server/server.properties', 'server-port', self.port)
        set_property(target / 'server/server.properties', 'max-players', 8)
        set_property(target / 'server/server.properties', 'spawn-protection', 0)
        return target

    def command(self, side, instance, jvm=(), replace=None, heap_mib=None, collector=None):
        """(argv, cwd) of ``side`` for an instance copy: the receipt's command line, the session's and the test's JVM
        options where the receipt takes them, the game arguments in ``replace`` given new values, with ``heap_mib``
        the receipt's heap size in its place (a functional test runs three JVMs at once) and with ``collector`` (the
        name in -XX:+Use<name>GC, such as G1) that collector in place of the receipt's."""
        entry = self.receipt[side]
        roots = dict(self.roots, instance=Path(instance))
        argv = expand(entry['command'], roots)
        if heap_mib:
            argv = [f'-Xms{heap_mib}M' if t.startswith('-Xms') else f'-Xmx{heap_mib}M' if t.startswith('-Xmx') else t
                    for t in argv]
        cwd = Path(expand([entry['cwd']], roots)[0])
        if collector:
            # the server also reads JVM options from argument files (@user_jvm_args.txt): the collector and the heap
            # are swapped there as well, in the copy's own file
            files = [cwd / t[1:] for t in argv if t.startswith('@') and (cwd / t[1:]).is_file()
                     and Path(t[1:]).name == 'user_jvm_args.txt']
            for path in files:
                options = [self._swapped(line, heap_mib, collector) for line in path.read_text().splitlines()]
                path.unlink()  # the copy's files are hard links into the template, which stays as it is
                path.write_text('\n'.join(options) + '\n')
            named = [t for t in argv if re.fullmatch(r'-XX:\+Use\w*GC', t)]
            argv = [f'-XX:+Use{collector}GC' if t in named else t for t in argv]
            if not named and not files:
                raise SessionError(f'the {side} command line names no collector')
        extra = [o for o in self.jvm.get(side, [])] + list(jvm)
        at = int(entry['jvm_at'])
        argv[at:at] = extra
        for flag, value in (replace or {}).items():
            if flag not in argv:
                raise SessionError(f'the {side} command line has no {flag}')
            argv[argv.index(flag) + 1] = str(value)
        return argv, cwd

    @staticmethod
    def _swapped(option, heap_mib, collector):
        """One JVM option with the heap and the collector swapped."""
        text = option.strip()
        if heap_mib and text.startswith('-Xms'):
            return f'-Xms{heap_mib}M'
        if heap_mib and text.startswith('-Xmx'):
            return f'-Xmx{heap_mib}M'
        if re.fullmatch(r'-XX:\+Use\w*GC', text):
            return f'-XX:+Use{collector}GC'
        return option


class Game:
    """A server or client process this test owns: its console lines in a log in the session folder and a queue."""

    def __init__(self, name, argv, cwd, log, launcher=None, desktop=None):
        self.name = name
        self.lines = queue.Queue()
        self.seen = []
        command = list(argv)
        if launcher:
            command = [sys.executable, '-I', launcher, '--desktop', desktop, '--'] + command
        Path(cwd, 'java-tmp').mkdir(parents=True, exist_ok=True)
        self.log = Path(log)
        self.log.parent.mkdir(parents=True, exist_ok=True)
        self.process = subprocess.Popen(command, cwd=cwd, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                        stderr=subprocess.STDOUT, text=True, encoding='utf-8', errors='replace')
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self):
        with self.log.open('w', encoding='utf-8') as stream:
            for line in self.process.stdout or ():
                stream.write(line)
                stream.flush()
                plain = COLOUR.sub('', line.rstrip('\n'))
                self.seen.append(plain)
                self.lines.put(plain)
        self.lines.put(None)

    def alive(self):
        return self.process.poll() is None

    def await_line(self, pattern, timeout, others=()):
        """The first console line from now on that matches ``pattern`` (a regular expression)."""
        wanted = re.compile(pattern)
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            try:
                line = self.lines.get(timeout=0.5)
            except queue.Empty:
                for game in (self, *others):
                    if not game.alive():
                        raise SessionError(f'{game.name} exited (code {game.process.returncode}) before: {pattern}')
                continue
            if line is None:
                raise SessionError(f'{self.name} exited (code {self.process.wait()}) before: {pattern}')
            if wanted.search(line):
                return line
        raise SessionError(f'{self.name}: no line matching {pattern} within {timeout:g} s')

    def drain(self):
        while True:
            try:
                if self.lines.get_nowait() is None:
                    return
            except queue.Empty:
                return

    def send(self, command):
        """One console line to a server."""
        self.drain()
        stdin = self.process.stdin
        assert stdin is not None
        stdin.write(command + '\n')
        stdin.flush()

    def ask(self, command, pattern, timeout=60):
        """A console command and the first line of its answer that matches ``pattern``."""
        self.send(command)
        return self.await_line(pattern, timeout)

    def stop(self, timeout=180):
        """A server stopped by its own ``stop`` command; a client asked to quit beforehand. The exit code."""
        if self.alive():
            try:
                self.send('stop')
            except (BrokenPipeError, OSError):
                pass
        try:
            return self.process.wait(timeout)
        except subprocess.TimeoutExpired:
            self.kill()
            raise SessionError(f'{self.name} did not exit within {timeout} s of stop')

    def kill(self):
        if self.alive():
            self.process.kill()
            self.process.wait(30)


class Drive:
    """The client's drive agent (wbdrive, run with -Dwb.driver=true): requests written to its inbox folder, answered
    on the game's thread in its outbox."""

    def __init__(self, inbox, outbox):
        self.inbox, self.outbox = Path(inbox), Path(outbox)
        self.inbox.mkdir(parents=True, exist_ok=True)
        self.outbox.mkdir(parents=True, exist_ok=True)
        self.count = 0

    def jvm(self):
        return ['-Dwb.driver=true', f'-Dwb.driver.inbox={self.inbox}', f'-Dwb.driver.outbox={self.outbox}']

    def send(self, action, timeout=60, **values):
        """The agent's result for one request; a SessionError when it refuses or does not answer."""
        self.count += 1
        rid = f'gt-{os.getpid()}-{self.count}'
        part, request, answer = self.inbox / f'{rid}.part', self.inbox / f'{rid}.json', self.outbox / f'{rid}.json'
        part.write_text(json.dumps({'action': action, **values}), encoding='utf-8')
        os.replace(part, request)
        deadline = time.monotonic() + timeout
        while not answer.is_file():
            if time.monotonic() >= deadline:
                request.unlink(missing_ok=True)
                raise SessionError(f'the drive agent did not answer {action} within {timeout:g} s')
            time.sleep(0.2)
        reply = json.loads(answer.read_text(encoding='utf-8'))
        answer.unlink(missing_ok=True)
        if not reply.get('ok'):
            raise SessionError(f'the drive agent refused {action}: {reply.get("error")}')
        return reply.get('result') or {}

    def await_world(self, timeout=600):
        """The status once the client is in a world."""
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            try:
                status = self.send('status', timeout=30)
                if status.get('world') and status.get('player'):
                    return status
            except SessionError:
                pass
            time.sleep(2)
        raise SessionError(f'the client was in no world within {timeout} s')


# What a log must not hold: an exception thrown in GTCEuR's code, a crash, or a refused tile entity or packet.
PROBLEMS = [
    re.compile(r'^(?:Exception|Caused by|\S+(?:Exception|Error))\b.*'),
    re.compile(r'\bat gregtech\.'),
    re.compile(r'Ticking (?:block )?entity|This crash report has been saved'),
    re.compile(r'Skipping BlockEntity with id|Block entity .* has invalid'),
    re.compile(r'No MTE registry exists'),
    re.compile(r'Error executing task|Exception caught during firing event'),
]


def problems(lines, ignore=()):
    """The lines of a log that report a problem, without those matching a pattern in ``ignore`` and the stack trace
    that follows such a line."""
    ignored = [re.compile(p) for p in ignore]
    found, skipping = [], False
    for line in lines:
        if any(p.search(line) for p in ignored):
            skipping = True
            continue
        if skipping and STACK.match(line):
            continue
        skipping = False
        if any(p.search(line) for p in PROBLEMS):
            found.append(line)
    return found


STACK = re.compile(r'^\s+(?:at |\.\.\. \d+ more)|^Caused by: ')
