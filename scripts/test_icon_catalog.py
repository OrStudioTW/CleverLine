"""Regression checks for the binary XML -> SVG catalog conversion."""
import struct
import unittest
import xml.etree.ElementTree as ET
from build_icon_catalog import parse_string_pool, vector_to_svg


def pool(strings, utf8):
    def length8(value):
        return bytes([value]) if value < 128 else bytes([0x80 | (value >> 8), value & 255])
    values, offsets = bytearray(), []
    for text in strings:
        offsets.append(len(values))
        raw16 = text.encode('utf-16le')
        units = len(raw16) // 2
        if utf8:
            raw = text.encode('utf-8')
            values.extend(length8(units) + length8(len(raw)) + raw + b'\0')
        else:
            size = struct.pack('<H', units) if units < 0x8000 else struct.pack('<HH', 0x8000 | (units >> 16), units & 0xffff)
            values.extend(size + raw16 + b'\0\0')
    start = 28 + len(strings) * 4
    return struct.pack('<HHIIIIII', 1, 28, start + len(values), len(strings), 0, 0x100 if utf8 else 0, start, 0) + struct.pack('<' + 'I' * len(offsets), *offsets) + values


def node(tag, children=(), **attrs):
    return {'tag': tag, 'attrs': {k: {'str': v, 'type': 3, 'data': 0} for k, v in attrs.items()}, 'children': list(children)}


class IconCatalogTest(unittest.TestCase):
    def test_long_utf8_paths_and_multibyte_names_survive_pool_decode(self):
        values = ['pathData', 'M0,0 ' + 'L20.51,23.125 ' * 400, '圖示🔒' * 60, 'next-string']
        self.assertEqual(values, parse_string_pool(pool(values, True), 0)[0])

    def test_utf16_extended_length_and_following_offset(self):
        values = ['M0,0 ' + 'L1,2 ' * 14000, '已回收🔒']
        self.assertEqual(values, parse_string_pool(pool(values, False), 0)[0])

    def test_clip_applies_to_following_siblings_only_within_its_group(self):
        tree = node('vector', [node('group', [node('path', pathData='M0,0h2v2z'),
            node('clip-path', pathData='M0,0h1v1z'), node('path', pathData='M0,0h9v9z')]),
            node('path', pathData='M2,2h3v3z')])
        root = ET.fromstring(vector_to_svg(tree, res_name='example'))
        ns = {'s': 'http://www.w3.org/2000/svg'}
        group = root.find('s:g', ns)
        self.assertEqual('M0,0h2v2z', group[0].attrib['d'])
        self.assertEqual('url(#example_clip_1)', group[1].attrib['clip-path'])
        self.assertEqual('M0,0h9v9z', group[1][0].attrib['d'])
        self.assertEqual('M2,2h3v3z', root[-1].attrib['d'])

    def test_zero_scale_and_zero_alpha_are_preserved(self):
        group = node('group', [node('path', pathData='M0,0h1v1z')], scaleX='0', scaleY='0')
        root = ET.fromstring(vector_to_svg(node('vector', [group], alpha='0')))
        self.assertEqual('0.0', root.attrib['opacity'])
        self.assertIn('scale(0.0 0.0)', root[0].attrib['transform'])


if __name__ == '__main__':
    unittest.main()
