import gzip
import struct
import tempfile
import unittest
from pathlib import Path

import item_vertices


def vertex(x=0.0, colour=b'\xff\xff\xff\xff'):
    return struct.pack('<fff', x, 0, 0) + colour + struct.pack('<ffbbbx', 0.5, 0.25, 0, 127, 0)


def block_vertex(x=0.0):
    return struct.pack('<fff', x, 0, 0) + b'\xff\xff\xff\xff' + struct.pack('<ffhh', 0.5, 0.25, 0, 240)


def text(value):
    return struct.pack('>H', len(value)) + value.encode()


def written(path, drawings, layout='item'):
    data = b'GTIV' + struct.pack('>i', 1)
    for name, drawn in drawings:
        data += b'\x01' + text(name) + text(layout) + struct.pack('>ii', 28, len(drawn)) + drawn
    path.write_bytes(gzip.compress(data + b'\x00'))
    return path


def written_named(path, name, elements, size, drawn, any_order=False):
    data = b'GTIV' + struct.pack('>i', 2) + b'\x01' + text(name) + struct.pack('>?B', any_order, len(elements))
    for usage, kind, index, count in elements:
        data += text(usage) + text(kind) + struct.pack('>BB', index, count)
    path.write_bytes(gzip.compress(data + struct.pack('>ii', size, len(drawn)) + drawn + b'\x00'))
    return path


class ItemVerticesTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)

    def drawings(self, name, *drawings):
        return item_vertices.read(written(self.folder / name, drawings))

    def run_folder(self, name, x=0.0):
        folder = self.folder / name
        folder.mkdir()
        for file in item_vertices.EXPECTED:
            written(folder / file, [('one', vertex(x) * 4)])
        return folder

    def refused(self, first, second):
        with self.assertRaises(SystemExit) as raised:
            item_vertices.main([str(first), str(second)])
        self.assertEqual(2, raised.exception.code)

    def test_equal_files_have_no_difference(self):
        a = self.drawings('a', ('one', vertex() * 4))
        self.assertIsNone(item_vertices.first_difference(a, self.drawings('b', ('one', vertex() * 4))))

    def test_the_first_differing_value_is_named(self):
        a = self.drawings('a', ('one', vertex() * 4), ('two', vertex() * 8))
        b = self.drawings('b', ('one', vertex() * 4), ('two', vertex() * 5 + vertex(1.0) + vertex() * 2))
        self.assertEqual('two: quad 1 vertex 1 x: 0.0 against 1.0', item_vertices.first_difference(a, b))
        c = self.drawings('c', ('one', vertex(colour=b'\x10\x20\x30\x40') + vertex() * 3), ('two', vertex() * 8))
        self.assertEqual('one: quad 0 vertex 0 colour: #ffffffff against #10203040',
                         item_vertices.first_difference(a, c))

    def test_missing_quads_and_drawings_are_named(self):
        a = self.drawings('a', ('one', vertex() * 8))
        self.assertEqual('one: 8 vertices against 4',
                         item_vertices.first_difference(a, self.drawings('b', ('one', vertex() * 4))))
        both = self.drawings('c', ('new', vertex() * 4), ('one', vertex() * 8))
        self.assertEqual('the 1 drawings of both are the same; in the second alone: new',
                         item_vertices.first_difference(a, both))

    def test_vertex_counts_are_compared(self):
        # 8 against 6, which no file may hold but which must not pass as the same quads either
        eight = self.drawings('a', ('one', vertex() * 8))
        six = [eight[0]._replace(drawn=vertex() * 6)]
        self.assertEqual('one: 8 vertices against 6', item_vertices.first_difference(eight, six))

    def test_a_drawing_that_is_not_whole_quads_is_refused(self):
        a, b = self.run_folder('a'), self.run_folder('b')
        for drawn in (vertex() * 6, vertex() * 4 + b'\x00'):
            written(b / 'item-vertices.bin', [('one', drawn)])
            self.refused(a, b)
            self.refused(b, a)

    def test_a_drawing_from_a_mesh_is_left_out_of_both_runs(self):
        a = self.drawings('a', ('one', vertex() * 4), ('two', vertex() * 4))
        b = self.drawings('b', ('one (mesh)', vertex(1.0) * 8), ('two', vertex() * 4))
        left, right, meshed = item_vertices.without_meshed(a, b)
        self.assertEqual(['one'], meshed)
        self.assertEqual(['two'], [drawing.name for drawing in left])
        self.assertIsNone(item_vertices.first_difference(left, right))

    def test_two_formats_are_compared_by_meaning(self):
        old = self.drawings('a', ('one', vertex(1.0) * 4))
        # the same values laid out anew: normal first, as floats, the colour as floats, no padding
        elements = (('NORMAL', 'FLOAT', 0, 3), ('UV', 'FLOAT', 0, 2), ('POSITION', 'FLOAT', 0, 3),
                    ('COLOR', 'FLOAT', 0, 4))
        again = struct.pack('<3f2f3f4f', 0, 1, 0, 0.5, 0.25, 1, 0, 0, 1, 1, 1, 1)
        new = item_vertices.read(written_named(self.folder / 'b', 'one', elements, 48, again * 4))
        self.assertIsNone(item_vertices.first_difference(old, new))
        lit = item_vertices.read(written(self.folder / 'c', [('one', block_vertex(1.0) * 4)], 'block'))
        self.assertEqual('one: quad 0 vertex 0 normal is in the first alone', item_vertices.first_difference(old, lit))

    def test_quads_without_a_fixed_order_are_compared_in_any(self):
        old = self.drawings('a', ('one', vertex(1.0) * 4 + vertex(2.0) * 4))
        turned = written_named(self.folder / 'b', 'one', item_vertices.NAMED['item'], 28,
                               vertex(2.0) * 4 + vertex(1.0) * 4, any_order=True)
        self.assertIsNone(item_vertices.first_difference(old, item_vertices.read(turned)))

    def test_the_status_says_whether_two_folders_differ(self):
        a, b, c = self.run_folder('a'), self.run_folder('b'), self.run_folder('c', 2.0)
        self.assertEqual(0, item_vertices.main([str(a), str(b)]))
        self.assertEqual(1, item_vertices.main([str(a), str(c)]))

    def test_a_tolerance_covers_positions_and_texture_coordinates_alone(self):
        one = dict(any_order=False, elements=item_vertices.NAMED['item'])
        layout = struct.Struct('<3f4B2f3bx')

        def drawing(x=0.25, colour=255, u=0.5, normal=127, count=4):
            drawn = layout.pack(x, 0, 0, 255, 255, 255, colour, u, 0, 0, normal, 0) * count
            return item_vertices.Drawing('one', size=28, drawn=drawn, **one)

        near = 0.25 + 2 ** -24
        needed = {}
        self.assertEqual('one: quad 0 vertex 0 x: 0.25 against ' + str(near),
                         item_vertices.first_difference([drawing()], [drawing(x=near)]))
        self.assertIsNone(item_vertices.first_difference([drawing()], [drawing(x=near)], 1e-6, needed))
        self.assertEqual({'one': 2 ** -24}, needed)
        self.assertIsNone(item_vertices.first_difference([drawing()], [drawing(u=0.5 + 2 ** -23)], 1e-6))
        for other in (drawing(x=0.26), drawing(colour=254), drawing(normal=126), drawing(count=8),
                      drawing(x=float('nan'))):
            self.assertIsNotNone(item_vertices.first_difference([drawing()], [other], 1e-6))

    def test_the_same_folder_twice_is_refused(self):
        a = self.run_folder('a')
        self.refused(a, a)
        self.refused(a, self.folder / 'a' / '..' / 'a')

    def test_an_empty_file_is_refused(self):
        a, b = self.run_folder('a'), self.run_folder('b')
        (b / 'item-vertices.bin').write_bytes(b'')
        self.refused(a, b)
        written(b / 'item-vertices.bin', [])
        self.refused(a, b)

    def test_a_missing_expected_file_is_refused(self):
        for index, file in enumerate(item_vertices.EXPECTED):
            a, b = self.run_folder(f'a{index}'), self.run_folder(f'b{index}')
            (a / file).unlink()
            (b / file).unlink()
            self.refused(a, b)


if __name__ == '__main__':
    unittest.main()
