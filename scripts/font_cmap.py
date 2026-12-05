"""Read the Unicode coverage of our pinned original sfnt fonts with stdlib only.

No approximate Unicode-block coverage: glyph zero is always excluded. Format 14
sequences are admitted only if the original explicitly supplies that sequence.
The independent verification script compares this reader to FontTools.
"""
import struct


def read_cmap(raw: bytes):
    def u16(at): return struct.unpack_from('>H', raw, at)[0]
    def u32(at): return struct.unpack_from('>I', raw, at)[0]
    def u24(at): return int.from_bytes(raw[at:at + 3], 'big')
    tables = {}
    for i in range(u16(4)):
        at = 12 + i * 16
        tables[raw[at:at + 4]] = (u32(at + 8), u32(at + 12))
    start, length = tables[b'cmap']
    assert start + length <= len(raw)
    records = {(u16(start + 4 + i * 8), u16(start + 6 + i * 8)): start + u32(start + 8 + i * 8)
               for i in range(u16(start + 2))}
    # Same Unicode preference as FontTools.getBestCmap().
    selected = next(records[key] for key in ((3, 10), (0, 6), (0, 4), (3, 1), (0, 3), (0, 2), (0, 1), (0, 0)) if key in records)
    cmap = {}
    kind = u16(selected)
    if kind == 12:
        for i in range(u32(selected + 12)):
            at = selected + 16 + i * 12
            first, last, glyph = u32(at), u32(at + 4), u32(at + 8)
            assert first <= last <= 0x10ffff
            cmap.update((cp, glyph + cp - first) for cp in range(first, last + 1) if glyph + cp - first)
    elif kind == 4:
        count = u16(selected + 6) // 2
        ends = selected + 14
        starts = ends + count * 2 + 2
        deltas = starts + count * 2
        offsets = deltas + count * 2
        for i in range(count):
            first, last = u16(starts + i * 2), u16(ends + i * 2)
            delta, offset = u16(deltas + i * 2), u16(offsets + i * 2)
            for cp in range(first, min(last, 0xfffe) + 1):
                glyph = u16(offsets + i * 2 + offset + (cp - first) * 2) if offset else cp
                if not offset or glyph: glyph = (glyph + delta) & 0xffff
                if glyph: cmap[cp] = glyph
    else:
        raise ValueError(f'Unsupported Unicode cmap {kind}; review changed font source')
    variations = {}
    if (0, 5) in records:
        at = records[0, 5]
        assert u16(at) == 14
        for i in range(u32(at + 6)):
            entry = at + 10 + i * 11
            selector, defaults, nondefaults = u24(entry), u32(entry + 3), u32(entry + 7)
            if defaults:
                table = at + defaults
                for j in range(u32(table)):
                    row = table + 4 + j * 4
                    first = u24(row)
                    for cp in range(first, first + raw[row + 3] + 1):
                        if cp in cmap: variations[cp, selector] = cmap[cp]
            if nondefaults:
                table = at + nondefaults
                for j in range(u32(table)):
                    row = table + 4 + j * 5
                    glyph = u16(row + 3)
                    if glyph: variations[u24(row), selector] = glyph
    return cmap, variations


def ranges(points):
    result = []
    for point in sorted(points):
        if result and result[-1][1] + 1 == point: result[-1][1] = point
        else: result.append([point, point])
    return result
