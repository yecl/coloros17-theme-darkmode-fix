#!/usr/bin/env python3
"""Build the ThemeFix LSPosed module APK by emitting binary AXML directly.

This is the path for environments without aapt2. The manifest carries no
resources.arsc, so it holds the xposedmodule / xposeddescription /
xposedminversion meta-data only.

Note: the manifest's `package` attribute must carry NO namespace -- PackageParser
reads it via getAttributeValue(null, "package").
"""
import struct
import zipfile
import os

W = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(W, 'out', 'ThemeFix.apk')

PKG = 'com.x8u.themefix'

ANDROID_URI = 'http://schemas.android.com/apk/res/android'

# Attribute resource IDs. They must occupy the first N string-pool slots, in
# ascending ID order, because the resource-map chunk maps slot -> resource id.
ATTR = [
    ('label',            0x01010001),
    ('name',             0x01010003),
    ('hasCode',          0x0101000c),
    ('value',            0x01010024),
    ('minSdkVersion',    0x0101020c),
    ('versionCode',      0x0101021b),
    ('versionName',      0x0101021c),
    ('targetSdkVersion', 0x01010270),
    ('allowBackup',      0x01010280),
]

TYPE_STRING = 0x03
TYPE_INT_DEC = 0x10
TYPE_INT_BOOLEAN = 0x12

NO_REF = 0xFFFFFFFF


def u16(v):
    return struct.pack('<H', v & 0xFFFF)


def u32(v):
    return struct.pack('<I', v & 0xFFFFFFFF)


class Builder:
    def __init__(self):
        self.pool = []
        self.index = {}
        self.resmap = []
        # attribute-name strings first, ascending resource id
        for name, rid in sorted(ATTR, key=lambda kv: kv[1]):
            self.index[name] = len(self.pool)
            self.pool.append(name)
            self.resmap.append(rid)
        self.chunks = []
        self.line = 1

    def s(self, text):
        if text not in self.index:
            self.index[text] = len(self.pool)
            self.pool.append(text)
        return self.index[text]

    def build_pool(self):
        data = b''
        offsets = []
        for text in self.pool:
            offsets.append(len(data))
            raw = text.encode('utf-8')

            def enc(n):
                if n > 0x7F:
                    return bytes([(n >> 8) | 0x80, n & 0xFF])
                return bytes([n])

            data += enc(len(text)) + enc(len(raw)) + raw + b'\x00'
        while len(data) % 4:
            data += b'\x00'

        header_size = 0x1C
        n = len(self.pool)
        strings_start = header_size + 4 * n
        size = strings_start + len(data)

        out = u16(0x0001) + u16(header_size) + u32(size)
        out += u32(n)          # stringCount
        out += u32(0)          # styleCount
        out += u32(0x100)      # flags: UTF8_FLAG
        out += u32(strings_start)
        out += u32(0)          # stylesStart
        for off in offsets:
            out += u32(off)
        out += data
        return out

    def build_resmap(self):
        size = 8 + 4 * len(self.resmap)
        out = u16(0x0180) + u16(0x0008) + u32(size)
        for rid in self.resmap:
            out += u32(rid)
        return out

    def _node(self, chunk_type, ext):
        return u16(chunk_type) + u16(0x0010) + u32(16 + len(ext)) \
            + u32(self.line) + u32(NO_REF) + ext

    def start_ns(self, prefix, uri):
        self.chunks.append(self._node(
            0x0100, u32(self.s(prefix)) + u32(self.s(uri))))

    def end_ns(self, prefix, uri):
        self.chunks.append(self._node(
            0x0101, u32(self.s(prefix)) + u32(self.s(uri))))

    def _attr(self, ns, name, raw, dtype, data):
        return (u32(ns) + u32(self.s(name)) + u32(raw)
                + u16(8) + b'\x00' + bytes([dtype]) + u32(data))

    def start_element(self, name, attrs):
        """attrs: list of (attr_name, kind, value, is_android_ns).
        kind in ('str','int','bool')."""
        body = u32(NO_REF)          # element ns: none
        body += u32(self.s(name))
        body += u16(0x0014)         # attributeStart
        body += u16(0x0014)         # attributeSize
        body += u16(len(attrs))
        body += u16(0) + u16(0) + u16(0)   # idIndex/classIndex/styleIndex

        for attr_name, kind, value, is_android in attrs:
            ns = self.s(ANDROID_URI) if is_android else NO_REF
            if kind == 'str':
                body += self._attr(ns, attr_name, self.s(value),
                                   TYPE_STRING, self.s(value))
            elif kind == 'int':
                body += self._attr(ns, attr_name, NO_REF,
                                   TYPE_INT_DEC, int(value))
            elif kind == 'bool':
                body += self._attr(ns, attr_name, NO_REF,
                                   TYPE_INT_BOOLEAN, 1 if value else 0)
            else:
                raise ValueError(kind)

        self.chunks.append(self._node(0x0102, body))

    def end_element(self, name):
        self.chunks.append(self._node(
            0x0103, u32(NO_REF) + u32(self.s(name))))

    def build(self):
        body = self.build_pool() + self.build_resmap() + b''.join(self.chunks)
        total = 8 + len(body)
        return u16(0x0003) + u16(0x0008) + u32(total) + body


def make_manifest():
    b = Builder()
    b.start_ns('android', ANDROID_URI)

    b.start_element('manifest', [
        ('package',          'str',  PKG, False),   # NO namespace
        ('versionCode',      'int',  1,   True),
        ('versionName',      'str',  '1.0', True),
        ('minSdkVersion',    'int',  21,  True),
        ('targetSdkVersion', 'int',  34,  True),
    ])

    b.start_element('application', [
        ('label',       'str',  'ThemeFix', True),
        ('allowBackup', 'bool', False,      True),
        ('hasCode',     'bool', True,       True),
    ])

    for key, val in [
        ('xposedmodule',      'true'),
        ('xposeddescription', 'Allow theme skin to apply to SystemUI in night mode'),
        ('xposedminversion',  '93'),
    ]:
        b.start_element('meta-data', [
            ('name',  'str', key, True),
            ('value', 'str', val, True),
        ])
        b.end_element('meta-data')

    b.end_element('application')
    b.end_element('manifest')
    b.end_ns('android', ANDROID_URI)
    return b.build()


def main():
    manifest = make_manifest()
    os.makedirs(os.path.dirname(OUT), exist_ok=True)

    dex = os.path.join(W, 'build', 'dexout', 'classes.dex')
    init = os.path.join(W, 'assets', 'xposed_init')
    assert os.path.exists(dex), dex
    assert os.path.exists(init), init

    with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_STORED) as z:
        z.writestr('AndroidManifest.xml', manifest)
        z.write(dex, 'classes.dex')
        z.write(init, 'assets/xposed_init')

    print('manifest bytes:', len(manifest))
    print('apk:', OUT, os.path.getsize(OUT), 'bytes')
    with zipfile.ZipFile(OUT) as z:
        for i in z.infolist():
            print('  ', i.filename, i.file_size)


if __name__ == '__main__':
    main()
