"""Keeps the mod's copies of the law repository's test data, and checks them against a lock.

    python3 -B tools/laws.py sync CHECKOUT       copy the data of CHECKOUT's HEAD commit and write the lock
    python3 -B tools/laws.py check [CHECKOUT]    check the copies against the lock and, if given, CHECKOUT

The lock, src/kernelTest/resources/gregtech/laws/laws.lock, holds the commit of the law repository the data come from,
and for each file its SHA-256, its path here and its path there. sync reads the committed files, never the working
tree, and refuses a checkout with uncommitted changes. check lists every problem and ends with status 1 where there is
one; a lock it cannot read ends it at once. With CHECKOUT it also says whether that checkout's HEAD has other data.
Without CHECKOUT it only compares the files here with each other: it cannot see a change made to a copy and to the lock
alike (for a law's data, to the index too), nor a wrong commit in the lock.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

KERNEL = 'src/kernelTest/resources/gregtech/laws'
LOCK = f'{KERNEL}/laws.lock'
INDEX = f'{KERNEL}/index.csv'
CORE = 'vectors/core'
ENERGY = 'src/test/resources/gregtech/laws/energy_accept.csv'
ENERGY_SOURCE = 'vectors/energy_accept.csv'

LOCK_HEADER = re.compile(r'lock/1 ([0-9a-f]{40})')
LOCK_LINE = re.compile(r'([0-9a-f]{64})  (\S+)  (\S+)')
INDEX_COLUMNS = ['law', 'format', 'file', 'rows', 'sha256', 'statement']
# a plain file name, so that a row of the index cannot point outside its folder
DATA_NAME = re.compile(r'[a-z0-9][a-z0-9_-]*\.csv')
SHA256 = re.compile(r'[0-9a-f]{64}')

# with these git would use another repository or its objects, for example those of the hook that runs this tool, or
# read a path as a pattern
MISLEADING = ('GIT_DIR', 'GIT_WORK_TREE', 'GIT_INDEX_FILE', 'GIT_COMMON_DIR', 'GIT_OBJECT_DIRECTORY',
              'GIT_ALTERNATE_OBJECT_DIRECTORIES', 'GIT_GLOB_PATHSPECS', 'GIT_ICASE_PATHSPECS')


class Refused(Exception):
    """Why nothing more can be done, one problem per line."""


def digest(data):
    return hashlib.sha256(data).hexdigest()


def git(checkout, *arguments):
    environment = {key: value for key, value in os.environ.items() if key not in MISLEADING}
    # a replacement (git replace) would show other bytes under the commit's name in this checkout only
    return subprocess.run(['git', '--no-optional-locks', '--no-replace-objects', '-C', str(checkout), *arguments],
                          capture_output=True, env=environment)


def output(checkout, *arguments):
    result = git(checkout, *arguments)
    if result.returncode:
        raise Refused(f'{checkout}: git {" ".join(arguments)} failed: {result.stderr.decode(errors="replace").strip()}')
    return result.stdout


def top(checkout):
    """The root of the checkout and its HEAD commit."""
    if not Path(checkout).is_dir():
        raise Refused(f'{checkout}: no such folder')
    root = Path(os.fsdecode(output(checkout, 'rev-parse', '--show-toplevel').rstrip(b'\r\n')))
    return root, output(root, 'rev-parse', '--verify', 'HEAD^{commit}').decode().strip()


def blob(checkout, commit, path):
    """The bytes of a plain file at a commit, or None where the commit has none at this path."""
    # git show would print a folder's listing or a symbolic link's target as if it were the data
    if not git(checkout, 'ls-tree', commit, '--', path).stdout.startswith(b'100'):
        return None
    result = git(checkout, 'show', f'{commit}:{path}')
    return None if result.returncode else result.stdout


def read_index(data, name):
    """The (file, sha256) of each row of an index, and what is wrong with it."""
    if not data.isascii() or b'\r' in data or not data.endswith(b'\n'):
        return [], [f'{name}: not ASCII text with LF line ends and a line end after the last row']
    lines = data.decode('ascii').split('\n')[:-1]
    if lines[0].split(',') != INDEX_COLUMNS:
        return [], [f'{name}: line 1: the header is not {",".join(INDEX_COLUMNS)}']
    rows, problems, seen = [], [], set()
    for number, line in enumerate(lines[1:], 2):
        cells = line.split(',')
        if len(cells) != len(INDEX_COLUMNS):
            problems.append(f'{name}: line {number}: {len(cells)} columns, not {len(INDEX_COLUMNS)}')
            continue
        row = dict(zip(INDEX_COLUMNS, cells))
        file, sha256 = row['file'], row['sha256']
        if not DATA_NAME.fullmatch(file) or file == 'index.csv':
            problems.append(f'{name}: line {number}, column file: {file!r} is not the name of a data file')
        elif file in seen:
            problems.append(f'{name}: line {number}, column file: {file} is named twice')
        elif not SHA256.fullmatch(sha256):
            problems.append(f'{name}: line {number}, column sha256: {sha256!r} is not a SHA-256')
        else:
            seen.add(file)
            rows.append((file, sha256))
    if len(lines) == 1:
        problems.append(f'{name}: names no data file')
    return rows, problems


def take(checkout, commit):
    """The data of a commit as {path here: (path there, bytes)}, checked against the index's hashes."""
    taken, problems = {}, []

    def add(path, source):
        data = blob(checkout, commit, source)
        if data is None:
            problems.append(f'{source}: not in commit {commit} as a plain file')
        else:
            taken[path] = (source, data)
            if b'\r' in data:
                problems.append(f'{source}: has CR line ends, which a commit of the copy would not keep')
        return data

    index = add(INDEX, f'{CORE}/index.csv')
    add(ENERGY, ENERGY_SOURCE)
    if index is not None:
        rows, wrong = read_index(index, f'{CORE}/index.csv')
        problems += wrong
        for file, sha256 in rows:
            data = add(f'{KERNEL}/{file}', f'{CORE}/{file}')
            if data is not None and digest(data) != sha256:
                problems.append(f'{CORE}/{file}: its SHA-256 is {digest(data)}, column sha256 of {CORE}/index.csv '
                                f'says {sha256}')
    if problems:
        raise Refused('\n'.join(problems))
    return taken


def linked(root, paths):
    """A problem for each path that is or lies behind a symbolic link: a commit would hold the link, not the data."""
    top_folder = Path(os.path.realpath(root))
    return [f'{path}: is or lies behind a symbolic link' for path in paths
            if Path(os.path.realpath(root / path)) != top_folder / path]


def sync(root, checkout):
    checkout, commit = top(checkout)
    changed = output(checkout, 'status', '--porcelain', '--untracked-files=all').decode(errors='replace').splitlines()
    if changed:
        raise Refused('\n'.join(f'{checkout}: not committed: {line[3:]}' for line in changed))
    taken = take(checkout, commit)
    links = linked(root, [*sorted(taken), LOCK])
    if links:
        raise Refused('\n'.join(links))

    for path, (_, data) in taken.items():
        (root / path).parent.mkdir(parents=True, exist_ok=True)
        (root / path).write_bytes(data)
    for old in sorted((root / KERNEL).glob('*.csv')):
        if f'{KERNEL}/{old.name}' not in taken:
            old.unlink()
            print(f'removed {KERNEL}/{old.name}, which the index no longer names')
    lines = [f'lock/1 {commit}']
    lines += [f'{digest(data)}  {path}  {source}' for path, (source, data) in sorted(taken.items())]
    (root / LOCK).write_bytes(('\n'.join(lines) + '\n').encode('ascii'))
    print(f'{len(taken)} files of commit {commit} copied, and {LOCK} written')
    if not output(checkout, 'branch', '--remotes', '--contains', commit).strip():
        print(f'no remote branch that {checkout} knows contains this commit: push it before you commit the lock')


def read_lock(root):
    """The lock's commit and {path here: (sha256, path there)}, and what is wrong with it."""
    try:
        data = (root / LOCK).read_bytes()
    except OSError as error:
        raise Refused(f'{LOCK}: cannot be read ({error.strerror}); run: tools/laws.py sync CHECKOUT') from error
    if not data.isascii() or b'\r' in data or not data.endswith(b'\n'):
        raise Refused(f'{LOCK}: not ASCII text with LF line ends and a line end at the end')
    lines = data.decode('ascii').split('\n')[:-1]
    header = LOCK_HEADER.fullmatch(lines[0])
    if not header:
        raise Refused(f'{LOCK}: line 1: not "lock/1 <40-digit commit>"')
    entries, problems, previous = {}, [], ''
    for number, line in enumerate(lines[1:], 2):
        match = LOCK_LINE.fullmatch(line)
        if not match:
            problems.append(f'{LOCK}: line {number}: not "<sha256>  <path>  <path in the law repository>"')
            continue
        sha256, path, source = match.groups()
        folder, _, file = path.rpartition('/')
        if path == ENERGY:
            expected = ENERGY_SOURCE
        elif folder == KERNEL and DATA_NAME.fullmatch(file):
            expected = f'{CORE}/{file}'
        else:
            problems.append(f'{LOCK}: line {number}: {path} is not a data file of the laws')
            continue
        if source != expected:
            problems.append(f'{LOCK}: line {number}: {path} comes from {expected}, not {source}')
        if path <= previous:
            problems.append(f'{LOCK}: line {number}: {path} is out of order or listed twice')
        previous = path
        entries[path] = (sha256, source)
    for path in (INDEX, ENERGY):
        if path not in entries:
            problems.append(f'{LOCK}: does not list {path}')
    return header[1], entries, problems


def check_copies(root, entries):
    """What is wrong with the files here."""
    problems, contents = linked(root, [*sorted(entries), LOCK]), {}

    def read(path):
        try:
            contents[path] = (root / path).read_bytes()
        except OSError as error:
            problems.append(f'{path}: cannot be read ({error.strerror})')

    for path, (sha256, _) in sorted(entries.items()):
        read(path)
        if path in contents and digest(contents[path]) != sha256:
            problems.append(f'{path}: its SHA-256 is {digest(contents[path])}, the lock says {sha256}')
    if INDEX not in contents:
        return problems
    rows, wrong = read_index(contents[INDEX], INDEX)
    problems += wrong
    named = {f'{KERNEL}/{file}': sha256 for file, sha256 in rows}
    for path, sha256 in sorted(named.items()):
        if path not in entries:
            problems.append(f'{path}: named in the index but not listed in the lock')
            read(path)
        if path in contents and digest(contents[path]) != sha256:
            problems.append(f'{path}: its SHA-256 does not agree with column sha256 of {INDEX}')
    # with a broken index, which files belong here is not known
    if not wrong:
        for path in sorted(entries):
            if path.startswith(f'{KERNEL}/') and path != INDEX and path not in named:
                problems.append(f'{path}: listed in the lock but not named in the index')
        for found in sorted((root / KERNEL).iterdir()):
            path = f'{KERNEL}/{found.name}'
            if path not in (LOCK, INDEX) and path not in named:
                problems.append(f'{path}: neither the lock, the index nor a file the index names')
    return problems


def check_source(checkout, commit, entries):
    """What is wrong with the lock against the law repository; prints whether its HEAD has other data."""
    checkout, head = top(checkout)
    problems = []
    known = not git(checkout, 'cat-file', '-e', f'{commit}^{{commit}}').returncode
    if not known:
        problems.append(f'{LOCK}: commit {commit} is not in {checkout}')
    else:
        for path, (sha256, source) in sorted(entries.items()):
            data = blob(checkout, commit, source)
            if data is None:
                problems.append(f'{path}: {source} is not in commit {commit}')
            elif digest(data) != sha256:
                problems.append(f'{path}: the lock\'s SHA-256 is not that of {source} in commit {commit}')
    try:
        latest = {path: digest(data) for path, (_, data) in take(checkout, head).items()}
    except Refused as refused:
        print(f'HEAD {head} of the checkout has no sound data:\n{refused}')
        return problems
    if latest == {path: sha256 for path, (sha256, _) in entries.items()}:
        print(f'HEAD {head} of the checkout has no newer data')
    elif head == commit:
        print(f'HEAD {head} of the checkout is the locked commit')
    elif not known:
        print(f'HEAD {head} of the checkout has other data; whether it follows the locked commit is not known')
    elif git(checkout, 'merge-base', '--is-ancestor', commit, head).returncode:
        print(f'HEAD {head} of the checkout has other data, and does not follow the locked commit')
    else:
        print(f'HEAD {head} of the checkout has newer data')
    return problems


def check(root, checkout=None):
    commit, entries, problems = read_lock(root)
    problems += check_copies(root, entries)
    if checkout is not None:
        try:
            problems += check_source(checkout, commit, entries)
        except Refused as refused:
            problems.append(str(refused))
    if problems:
        raise Refused('\n'.join(problems))
    print(f'{len(entries)} files agree with {LOCK}')


def main(argv=None, root=ROOT):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    commands = parser.add_subparsers(dest='command', required=True)
    commands.add_parser('sync', help='copy the data and write the lock').add_argument('checkout')
    commands.add_parser('check', help='check the copies').add_argument('checkout', nargs='?')
    arguments = parser.parse_args(argv)
    try:
        {'sync': sync, 'check': check}[arguments.command](Path(root), arguments.checkout)
    except (Refused, OSError) as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
