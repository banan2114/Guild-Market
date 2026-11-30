import struct, zlib, gzip, zipfile, io, os, sys

JIMAGE = '/tmp/jdk21/jdk4py/java-runtime/lib/modules'
CLASSLIB = '/tmp/wasmjavac/package/compile-classlib-teavm.bin'
OUT_SDK = '/tmp/libs/jdk21-sdk-origmi.bin'
OUT_EXTRA = '/tmp/libs/jdk21-extra.jar'
os.makedirs('/tmp/libs', exist_ok=True)

# --- parse teavm SDK archive (gzip of records) to learn name format + original module-info ---
raw = zlib.decompress(open(CLASSLIB,'rb').read(), 16+zlib.MAX_WBITS)
pos = 0; names = []; orig_mi = None; sample = []
while pos < len(raw):
    nlen = struct.unpack('>H', raw[pos:pos+2])[0]; pos += 2
    name = raw[pos:pos+nlen].decode('utf-8'); pos += nlen
    dlen = struct.unpack('>I', raw[pos:pos+4])[0]; pos += 4
    data = raw[pos:pos+dlen]; pos += dlen
    names.append(name)
    if len(sample) < 5: sample.append(name)
    if name == 'module-info.class':
        orig_mi = data
print('classlib records:', len(names), 'sample:', sample)
print('orig java.base module-info bytes:', len(orig_mi) if orig_mi else None)
# name format: strip leading '/' if present

# --- parse jimage ---
buf = open(JIMAGE,'rb').read()
magic, version, flags, resource_count, table_length, locations_size, strings_size = struct.unpack_from('<7I', buf, 0)
assert magic == 0xCAFEDADA, hex(magic)
header_size = 28
redirect_off = header_size
offsets_off = redirect_off + table_length*4
locations_off = offsets_off + table_length*4
strings_off = locations_off + locations_size
content_off = strings_off + strings_size
offsets = struct.unpack_from('<%dI' % table_length, buf, offsets_off)

def mutf8(off):
    end = buf.index(b'\x00', strings_off+off)
    b = buf[strings_off+off:end]
    # decode modified UTF8
    out = []; i = 0
    while i < len(b):
        c = b[i]
        if c < 0x80: out.append(chr(c)); i += 1
        elif (c & 0xE0) == 0xC0: out.append(chr(((c&0x1F)<<6)|(b[i+1]&0x3F))); i += 2
        else: out.append(chr(((c&0x0F)<<12)|((b[i+1]&0x3F)<<6)|(b[i+2]&0x3F))); i += 3
    return ''.join(out)

def attrs(loc_off):
    a = [0]*8; o = locations_off + loc_off
    while True:
        d = buf[o]; o += 1
        if d <= 7: break
        kind = d >> 3; length = (d & 7) + 1
        v = 0
        for _ in range(length): v = (v<<8) | buf[o]; o += 1
        a[kind] = v
    return a

base_classes = {}   # path-in-module -> data  (java.base)
extra = {}          # stripped path -> data (other modules)
count = 0
for idx in range(resource_count):
    a = attrs(offsets[idx])
    module = mutf8(a[1]) if a[1] else ''
    parent = mutf8(a[2]) if a[2] else ''
    base = mutf8(a[3]) if a[3] else ''
    ext = mutf8(a[4]) if a[4] else ''
    if ext != 'class': continue
    off = content_off + a[5]
    if a[6]:
        data = zlib.decompress(buf[off:off+a[6]])
    else:
        data = buf[off:off+a[7]]
    path = (parent + '/' if parent else '') + base + '.class'
    count += 1
    if module == 'java.base':
        base_classes[path] = data
    else:
        if base == 'module-info': continue
        extra[path] = data
print('class resources:', count, 'java.base:', len(base_classes), 'extra:', len(extra))

# --- build SDK: java.base classes with ORIGINAL module-info ---
recs = []
for path, data in base_classes.items():
    if path == 'module-info.class':
        data = orig_mi
    nb = path.encode('utf-8')
    recs.append(struct.pack('>H', len(nb)) + nb + struct.pack('>I', len(data)) + data)
sdk = gzip.compress(b''.join(recs), 9)
open(OUT_SDK,'wb').write(sdk)
print('SDK written:', OUT_SDK, len(sdk), 'bytes,', len(recs), 'records')

# --- extra jar (classpath, stripped paths) ---
with zipfile.ZipFile(OUT_EXTRA,'w',zipfile.ZIP_DEFLATED) as z:
    for path, data in extra.items():
        z.writestr(path, data)
print('extra jar written:', OUT_EXTRA, os.path.getsize(OUT_EXTRA))
