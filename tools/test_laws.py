import contextlib
import io
import os
import subprocess
import tempfile
import tomllib
import unittest
from pathlib import Path
from unittest import mock

import laws

HEADER = 'law,format,file,rows,sha256,statement'


def row(file, data, law=None):
    return f'{law or file[:-4]},vec/1,{file},1,{laws.digest(data)},{"0" * 64}'


class LawsTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.source = Path(folder.name) / 'source'
        self.mod = Path(folder.name) / 'mod'
        self.source.mkdir()
        self.mod.mkdir()
        # the throwaway repository must not depend on the caller's git settings, nor on a repository around the folder
        environment = mock.patch.dict(os.environ)
        environment.start()
        self.addCleanup(environment.stop)
        for name in [name for name in os.environ if name.startswith('GIT_') and name != 'GIT_EXEC_PATH']:
            del os.environ[name]
        os.environ.update({
            'GIT_CONFIG_GLOBAL': os.devnull, 'GIT_CONFIG_NOSYSTEM': '1', 'GIT_CEILING_DIRECTORIES': folder.name,
            'GIT_AUTHOR_NAME': 'test', 'GIT_AUTHOR_EMAIL': 'test@example.invalid',
            'GIT_COMMITTER_NAME': 'test', 'GIT_COMMITTER_EMAIL': 'test@example.invalid'})
        self.git('init', '-q')
        self.data = {'one.csv': b'in_a:i,out_b:i\n1,2\n', 'two.csv': b'in_a:i,out_b:i\n3,4\n'}
        self.write('vectors/energy_accept.csv', b'name,offer\nfirst,1\n')
        self.vectors(self.data)

    def git(self, *arguments):
        return subprocess.run(['git', '-C', str(self.source), *arguments], check=True, capture_output=True,
                              text=True).stdout.strip()

    def write(self, path, data, root=None):
        file = (root or self.source) / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(data)

    def commit(self):
        self.git('add', '-A')
        self.git('commit', '-q', '--allow-empty', '-m', 'data')

    def vectors(self, data, index=None):
        """Commits these data files with an index of them, or with the index lines given."""
        for name, content in data.items():
            self.write(f'vectors/core/{name}', content)
        lines = index if index is not None else [HEADER] + [row(name, data[name]) for name in sorted(data)]
        self.write('vectors/core/index.csv', ''.join(f'{line}\n' for line in lines).encode())
        self.commit()

    def run_tool(self, *arguments):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            status = laws.main(list(arguments), root=self.mod)
        return status, out.getvalue(), err.getvalue()

    def synced(self):
        status, _, err = self.run_tool('sync', str(self.source))
        self.assertEqual((0, ''), (status, err))

    def fails(self, arguments, *messages):
        status, _, err = self.run_tool(*arguments)
        self.assertEqual(1, status, err)
        for message in messages:
            self.assertIn(message, err)

    def refused(self, *messages):
        self.fails(['sync', str(self.source)], *messages)
        self.assertFalse((self.mod / 'src').exists(), 'a refused sync wrote something')

    def lock_lines(self):
        return (self.mod / laws.LOCK).read_text().splitlines()

    def write_lock(self, lines):
        (self.mod / laws.LOCK).write_bytes(''.join(f'{line}\n' for line in lines).encode())

    def test_sync_copies_the_committed_files_and_writes_the_lock(self):
        self.synced()
        kernel = self.mod / laws.KERNEL
        self.assertEqual(['index.csv', 'laws.lock', 'one.csv', 'two.csv'], sorted(p.name for p in kernel.iterdir()))
        self.assertEqual(self.data['one.csv'], (kernel / 'one.csv').read_bytes())
        lines = self.lock_lines()
        self.assertEqual(f'lock/1 {self.git("rev-parse", "HEAD")}', lines[0])
        self.assertIn(f'{laws.digest(self.data["one.csv"])}  {laws.KERNEL}/one.csv  vectors/core/one.csv', lines)
        paths = [line.split('  ')[1] for line in lines[1:]]
        self.assertEqual(sorted(paths), paths)
        self.assertIn(laws.ENERGY, paths)
        self.assertEqual(0, self.run_tool('check')[0])
        self.assertEqual(0, self.run_tool('check', str(self.source))[0])

    def test_sync_removes_data_the_index_no_longer_names(self):
        self.synced()
        (self.source / 'vectors/core/two.csv').unlink()
        self.vectors({'one.csv': self.data['one.csv']})
        self.synced()
        self.assertFalse((self.mod / laws.KERNEL / 'two.csv').exists())
        self.assertEqual(0, self.run_tool('check')[0])

    def test_sync_refuses_uncommitted_changes(self):
        self.write('vectors/core/one.csv', b'changed\n')
        self.refused('not committed: vectors/core/one.csv')

    def test_sync_refuses_untracked_files(self):
        for path in ('new.toml', 'register/new.csv', 'vectors/new.csv'):
            with self.subTest(path):
                self.write(path, b'new\n')
                self.refused(f'not committed: {path}')
                (self.source / path).unlink()

    def test_sync_refuses_a_file_that_does_not_match_the_index(self):
        self.vectors({}, [HEADER, row('one.csv', b'other\n')])
        self.refused('vectors/core/one.csv: its SHA-256', 'column sha256')

    def test_sync_refuses_a_file_the_commit_lacks(self):
        self.vectors({}, [HEADER, row('none.csv', b'')])
        self.refused('vectors/core/none.csv: not in commit')

    def test_sync_refuses_a_commit_without_an_index(self):
        (self.source / 'vectors/core/index.csv').unlink()
        self.commit()
        self.refused('vectors/core/index.csv: not in commit')

    def test_sync_refuses_a_commit_without_the_energy_data(self):
        (self.source / 'vectors/energy_accept.csv').unlink()
        self.commit()
        self.refused('vectors/energy_accept.csv: not in commit')

    def test_sync_refuses_a_link_or_a_folder_in_place_of_the_energy_data(self):
        energy = self.source / laws.ENERGY_SOURCE
        energy.unlink()
        energy.symlink_to('core/one.csv')
        self.commit()
        self.refused('vectors/energy_accept.csv: not in commit', 'as a plain file')
        energy.unlink()
        self.write(f'{laws.ENERGY_SOURCE}/one.csv', b'1\n')
        self.commit()
        self.refused('vectors/energy_accept.csv: not in commit', 'as a plain file')

    def test_sync_refuses_line_ends_that_git_would_change(self):
        self.write(laws.ENERGY_SOURCE, b'name,offer\r\nfirst,1\r\n')
        self.vectors({'one.csv': b'in_a:i,out_b:i\r\n1,2\r\n'})
        self.refused('vectors/energy_accept.csv: has CR line ends', 'vectors/core/one.csv: has CR line ends')

    def test_sync_refuses_to_write_through_a_symbolic_link(self):
        self.synced()
        target = self.mod / 'target.csv'
        target.write_bytes(b'kept\n')
        for path in (f'{laws.KERNEL}/one.csv', laws.LOCK):
            with self.subTest(path):
                (self.mod / path).unlink()
                (self.mod / path).symlink_to(target)
                self.fails(['sync', str(self.source)], f'{path}: is or lies behind a symbolic link')
                self.assertEqual(b'kept\n', target.read_bytes())
                (self.mod / path).unlink()

    def test_sync_names_the_folder_that_stands_in_its_way(self):
        self.write(f'{laws.KERNEL}/one.csv/file', b'1\n', self.mod)
        self.fails(['sync', str(self.source)], 'one.csv')
        self.fails(['check'], f'{laws.LOCK}: cannot be read')

    def test_an_interrupted_sync_leaves_nothing_that_looks_valid(self):
        write = Path.write_bytes
        for kind in ('first', 'later'):
            for fail_at in range(5):
                with self.subTest(kind, fail_at=fail_at):
                    calls = []

                    def interrupted(path, data):
                        calls.append(path)
                        if len(calls) > fail_at:
                            write(path, data[:len(data) // 2])
                            raise KeyboardInterrupt
                        return write(path, data)

                    with mock.patch.object(Path, 'write_bytes', interrupted), self.assertRaises(KeyboardInterrupt):
                        self.run_tool('sync', str(self.source))
                    self.assertEqual(1, self.run_tool('check')[0])
            self.synced()
            self.write(laws.ENERGY_SOURCE, b'name,offer\nfirst,2\n')
            self.vectors({'one.csv': b'in_a:i,out_b:i\n5,6\n', 'two.csv': b'in_a:i,out_b:i\n7,8\n'})

    def test_sync_refuses_a_broken_index(self):
        good = row('one.csv', self.data['one.csv'])
        for index, message in (
                (['law,file'], 'line 1: the header'),
                ([HEADER], 'names no data file'),
                ([HEADER, 'one,vec/1'], 'line 2: 2 columns'),
                ([HEADER, row('../one.csv', b'', 'one')], 'line 2, column file'),
                ([HEADER, row('index.csv', b'')], 'line 2, column file'),
                ([HEADER, good, good], 'line 3, column file: one.csv is named twice'),
                ([HEADER, f'one,vec/1,one.csv,1,abc,{"0" * 64}'], 'line 2, column sha256')):
            with self.subTest(message):
                self.vectors({}, index)
                self.refused(message)

    def test_sync_refuses_a_folder_that_is_no_checkout(self):
        self.fails(['sync', str(self.mod)], 'git rev-parse')
        self.fails(['sync', str(self.mod / 'none')], 'no such folder')

    def test_check_needs_the_lock(self):
        self.fails(['check'], f'{laws.LOCK}: cannot be read')

    def test_check_refuses_a_broken_lock(self):
        self.synced()
        lines = self.lock_lines()
        sha256, path, source = lines[1].split('  ')
        for broken, message in (
                (['lock/1 abc'] + lines[1:], 'line 1'),
                (lines + ['x'], f'line {len(lines) + 1}: not'),
                (lines + [lines[-1]], 'out of order or listed twice'),
                ([lines[0], lines[2], lines[1]] + lines[3:], 'out of order'),
                ([lines[0], f'{sha256}  {path}  vectors/other.csv'] + lines[2:], 'comes from'),
                (lines + [f'{sha256}  build.gradle  build.gradle'], 'is not a data file'),
                ([line for line in lines if laws.ENERGY not in line], f'does not list {laws.ENERGY}')):
            with self.subTest(message):
                self.write_lock(broken)
                self.fails(['check'], message)
        (self.mod / laws.LOCK).write_bytes('\r\n'.join(lines).encode() + b'\r\n')
        self.fails(['check'], 'LF line ends')

    def test_check_lists_every_problem(self):
        self.synced()
        self.write(f'{laws.KERNEL}/one.csv', b'changed\n', self.mod)
        (self.mod / laws.KERNEL / 'two.csv').unlink()
        self.write(f'{laws.KERNEL}/extra.csv', b'extra\n', self.mod)
        self.write(laws.ENERGY, b'changed\n', self.mod)
        self.fails(['check'], f'{laws.KERNEL}/one.csv: its SHA-256', 'does not agree with column sha256',
                   f'{laws.KERNEL}/two.csv: cannot be read',
                   f'{laws.KERNEL}/extra.csv: neither', f'{laws.ENERGY}: its SHA-256')

    def test_check_lists_the_other_problems_beside_a_file_it_may_not_read(self):
        self.synced()
        self.write(f'{laws.KERNEL}/extra.csv', b'extra\n', self.mod)
        read = Path.read_bytes

        def denied(path):
            if path.name == 'one.csv':
                raise PermissionError(13, 'Permission denied')
            return read(path)

        with mock.patch.object(Path, 'read_bytes', denied):
            self.fails(['check'], f'{laws.KERNEL}/one.csv: cannot be read (Permission denied)',
                       f'{laws.KERNEL}/extra.csv: neither')

    def test_check_refuses_symbolic_links(self):
        self.synced()
        outside = self.mod.parent / 'outside'
        for path in (f'{laws.KERNEL}/one.csv', laws.LOCK, laws.ENERGY, laws.KERNEL):
            with self.subTest(path):
                (self.mod / path).rename(outside)
                (self.mod / path).symlink_to(outside)
                self.fails(['check'], f'{path}: is or lies behind' if path != laws.KERNEL else f'{laws.INDEX}: is or')
                (self.mod / path).unlink()
                outside.rename(self.mod / path)
        self.assertEqual(0, self.run_tool('check')[0])

    def test_check_compares_the_index_with_the_files_whatever_the_lock_says(self):
        self.synced()
        self.write(f'{laws.KERNEL}/one.csv', b'changed\n', self.mod)
        old = laws.digest(self.data['one.csv'])
        self.write_lock([line.replace(old, laws.digest(b'changed\n')) for line in self.lock_lines()])
        self.fails(['check'], f'{laws.KERNEL}/one.csv: its SHA-256 does not agree with column sha256')

    def test_check_refuses_a_lock_and_an_index_that_differ(self):
        self.synced()
        lines = self.lock_lines()
        self.write_lock([line for line in lines if 'one.csv' not in line])
        self.fails(['check'], 'one.csv: named in the index but not listed in the lock')
        self.write_lock(lines[:-1] + [f'{"0" * 64}  {laws.KERNEL}/zero.csv  vectors/core/zero.csv', lines[-1]])
        self.fails(['check'], 'zero.csv: listed in the lock but not named in the index')

    def test_check_with_a_checkout_refuses_an_unknown_commit(self):
        self.synced()
        self.write_lock([f'lock/1 {"1" * 40}'] + self.lock_lines()[1:])
        self.assertEqual(0, self.run_tool('check')[0])
        self.fails(['check', str(self.source)], f'commit {"1" * 40} is not in')

    def test_check_with_a_checkout_refuses_other_bytes_than_the_commit_has(self):
        self.synced()
        # copy, index and lock changed together agree with each other, but not with the law repository
        changed = b'changed\n'
        index = self.mod / laws.INDEX
        old_index = laws.digest(index.read_bytes())
        old = laws.digest(self.data['one.csv'])
        self.write(f'{laws.KERNEL}/one.csv', changed, self.mod)
        index.write_bytes(index.read_bytes().replace(old.encode(), laws.digest(changed).encode()))
        self.write_lock([line.replace(old, laws.digest(changed)).replace(old_index, laws.digest(index.read_bytes()))
                         for line in self.lock_lines()])
        self.assertEqual(0, self.run_tool('check')[0])
        self.fails(['check', str(self.source)], 'is not that of vectors/core/one.csv')

    def test_check_with_a_checkout_is_not_fooled_by_replaced_objects(self):
        self.synced()
        one = self.git('rev-parse', 'HEAD:vectors/core/one.csv')
        self.git('replace', one, self.git('rev-parse', 'HEAD:vectors/core/two.csv'))
        self.assertEqual((0, ''), self.run_tool('check', str(self.source))[::2])

    def test_check_with_a_checkout_uses_that_checkout_whatever_the_environment_names(self):
        self.synced()
        elsewhere = str(self.source / '.git/objects')
        unknown = self.git('commit-tree', 'HEAD^{tree}', '-m', 'only in the first repository')
        for name, value in (('GIT_OBJECT_DIRECTORY', str(self.mod)), ('GIT_GLOB_PATHSPECS', '1'),
                            ('GIT_ICASE_PATHSPECS', '1')):
            with self.subTest(name):
                os.environ[name] = value
                self.assertEqual((0, ''), self.run_tool('check', str(self.source))[::2])
                del os.environ[name]
        copy = self.mod.parent / 'copy'
        self.git('clone', '-q', '--no-hardlinks', f'file://{self.source}', str(copy))
        self.write_lock([f'lock/1 {unknown}'] + self.lock_lines()[1:])
        os.environ['GIT_ALTERNATE_OBJECT_DIRECTORIES'] = elsewhere
        self.fails(['check', str(copy)], f'commit {unknown} is not in')

    def test_check_with_a_checkout_says_whether_head_has_newer_data(self):
        self.synced()
        self.assertIn('no newer data', self.run_tool('check', str(self.source))[1])
        self.vectors({'one.csv': b'in_a:i,out_b:i\n5,6\n', 'two.csv': self.data['two.csv']})
        status, out, err = self.run_tool('check', str(self.source))
        self.assertEqual((0, ''), (status, err))
        self.assertIn('has newer data', out)

    def test_check_with_a_checkout_does_not_call_a_changed_lock_newer_data(self):
        self.synced()
        self.write_lock([line.replace(line[:64], '0' * 64) if line.endswith('/one.csv') else line
                         for line in self.lock_lines()])
        status, out, err = self.run_tool('check', str(self.source))
        self.assertEqual(1, status)
        self.assertIn('is not that of vectors/core/one.csv in commit', err)
        self.assertIn('is the locked commit', out)

    def test_check_with_a_checkout_without_the_locked_commit_does_not_say_which_data_are_newer(self):
        self.synced()
        self.vectors({'one.csv': b'in_a:i,out_b:i\n5,6\n', 'two.csv': self.data['two.csv']})
        shallow = self.mod.parent / 'shallow'
        self.git('clone', '-q', '--depth', '1', self.source.as_uri(), str(shallow))
        status, out, err = self.run_tool('check', str(shallow))
        self.assertEqual(1, status)
        self.assertIn('is not in', err)
        self.assertIn('whether it follows the locked commit is not known', out)

    def test_sync_warns_of_a_commit_that_no_remote_branch_contains(self):
        self.assertIn('push it before you commit the lock', self.run_tool('sync', str(self.source))[1])
        clone = self.mod.parent / 'clone'
        self.git('clone', '-q', str(self.source), str(clone))
        self.assertNotIn('push it', self.run_tool('sync', str(clone))[1])


class RepositoryTest(unittest.TestCase):
    def test_the_data_in_this_repository_agree_with_the_lock(self):
        err = io.StringIO()
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(err):
            status = laws.main(['check'])
        self.assertEqual(0, status, err.getvalue())

    def test_a_change_in_the_data_folders_runs_the_tools_check_again(self):
        project = tomllib.loads((laws.ROOT / 'project.toml').read_text(encoding='utf-8'))
        with tempfile.TemporaryDirectory() as folder:
            for path in (laws.LOCK, laws.INDEX, laws.ENERGY, f'{laws.KERNEL}/new/folder/one.csv'):
                file = Path(folder) / path
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_bytes(b'')
                self.assertIn(file, [found for pattern in project['checks']['tools']['inputs']
                                     for found in Path(folder).glob(pattern)])


if __name__ == '__main__':
    unittest.main()
