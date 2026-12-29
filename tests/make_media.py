"""Video and sound for the device tests (tests/device/places.test.js), written byte by byte: no encoder is needed on the machine,
nothing is taken from anywhere, and the same files come out every time. make_samples.py calls write_all().

The picture is H.264 in its plainest form, which every phone can decode: four stripes of colour, others every two seconds. A whole
picture ("IDR") has a few blocks as raw samples (I_PCM), and every other block repeats the one beside or above it. The pictures
between two whole ones say only "nothing has changed" (P_Skip). So two minutes are 170 KB. There is no sound in the videos: the
emulator on CI has none, and what the player's clock follows is then the picture alone. One of them has a track of silence all the
same, for a player asks for the phone's sound only when it has something to say: calls, other apps and headphones mean nothing to the rest.
"""
import math
import struct

W, H, FPS = 512, 288, 10
MW, MH, WHOLE = W // 16, H // 16, 2 * FPS          # in blocks of 16; a whole picture every so many
COLOURS = [(180, 60, 160), (90, 200, 90), (140, 110, 40), (60, 130, 200), (210, 40, 120)]          # Y, Cb, Cr; never 0, so no byte needs escaping


class Bits:
    def __init__(self):
        self.b, self.n, self.bytes = 0, 0, bytearray()

    def u(self, n, v):
        for i in reversed(range(n)):
            self.b = self.b << 1 | (v >> i & 1)
            self.n += 1
            if self.n == 8:
                self.bytes.append(self.b)
                self.b = self.n = 0

    def ue(self, v):          # Exp-Golomb
        n = (v + 1).bit_length()
        self.u(2 * n - 1, v + 1)

    def align(self):
        while self.n:
            self.u(1, 0)

    def raw(self, data):
        self.bytes += data

    def end(self):
        self.u(1, 1)
        self.align()
        return bytes(self.bytes)


def nal(head, rbsp):
    out, zeros = bytearray([head]), 0
    for x in rbsp:
        if zeros >= 2 and x <= 3:
            out.append(3)
            zeros = 0
        out.append(x)
        zeros = zeros + 1 if x == 0 else 0
    return bytes(out)


def sps():
    b = Bits()
    b.u(8, 66); b.u(8, 0xC0); b.u(8, 30)          # constrained baseline, level 3
    b.ue(0); b.ue(0); b.ue(2); b.ue(1); b.u(1, 0)          # 4 bits of frame_num; shown in the order in which they come; one reference
    b.ue(MW - 1); b.ue(MH - 1); b.u(1, 1); b.u(1, 1); b.u(1, 0); b.u(1, 0)
    return nal(0x67, b.end())


def pps():
    b = Bits()
    b.ue(0); b.ue(0); b.u(1, 0); b.u(1, 0); b.ue(0); b.ue(0); b.ue(0); b.u(1, 0); b.u(2, 0)
    b.ue(0); b.ue(0); b.ue(0); b.u(1, 1); b.u(1, 0); b.u(1, 0)          # the slices say that no edge is smoothed
    return nal(0x68, b.end())


def whole(no):
    b = Bits()
    b.ue(0); b.ue(7); b.ue(0); b.u(4, 0); b.ue(no % 2); b.u(1, 0); b.u(1, 0); b.ue(0); b.ue(1)
    had, wide = {}, MW // 4
    for y in range(MH):
        for x in range(MW):
            if y == 0 and x % wide == 0:
                b.ue(25)          # I_PCM
                b.align()
                c = COLOURS[(x // wide + no) % len(COLOURS)]
                b.raw(bytes([c[0]]) * 256 + bytes([c[1]]) * 64 + bytes([c[2]]) * 64)
                had[x, y] = 16
                continue
            b.ue(2 if y == 0 else 1)          # Intra_16x16 without a rest: as the block to the left, or above
            b.ue(1 if y == 0 else 2)          # the colour likewise
            b.ue(0)
            near = [had[p] for p in ((x - 1, y), (x, y - 1)) if p in had]
            some = (sum(near) + 1) // 2 if len(near) == 2 else near[0]
            b.u(*((6, 3) if some >= 8 else (1, 1)))          # "no coefficients", in the table that the neighbours choose
            had[x, y] = 0
    return nal(0x65, b.end())


def same(no):
    b = Bits()
    b.ue(0); b.ue(5); b.ue(0); b.u(4, no % 16); b.u(1, 0); b.u(1, 0); b.u(1, 0); b.ue(0); b.ue(1)
    b.ue(MW * MH)
    return nal(0x41, b.end())


def frames(seconds):
    return [whole(i // WHOLE) if i % WHOLE == 0 else same(i % WHOLE) for i in range(seconds * FPS)]


def box(kind, *parts):
    body = b''.join(parts)
    return struct.pack('>I4s', 8 + len(body), kind) + body


def full(kind, *parts, flags=0):
    return box(kind, struct.pack('>I', flags), *parts)


SILENCE, RATE = bytes([0x00, 0xC8, 0x00, 0x80, 0x23, 0x80]), 44100          # one frame of AAC, 1024 samples of one channel: always the same six bytes


def mp4(seconds, index_last=False, sound=False):
    """index_last: as a phone's camera writes it. What is cut off such a file at the end is just what a player needs first."""
    pics, ms = frames(seconds), 1000 // FPS
    seen = b''.join(struct.pack('>I', len(p)) + p for p in pics)
    heard = seconds * RATE // 1024 if sound else 0
    data = seen + SILENCE * heard
    ftyp = box(b'ftyp', b'isom', struct.pack('>I', 512), b'isomiso2avc1mp41')
    i32 = lambda *v: struct.pack('>%dI' % len(v), *v)
    unity = i32(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000)
    s, p = sps(), pps()
    avcc = box(b'avcC', bytes([1]) + s[1:4] + b'\xff\xe1' + struct.pack('>H', len(s)) + s + b'\x01' + struct.pack('>H', len(p)) + p)
    avc1 = box(b'avc1', bytes(6), struct.pack('>H', 1), bytes(16), struct.pack('>HH', W, H), i32(0x480000, 0x480000, 0), struct.pack('>H', 1), bytes(32), struct.pack('>Hh', 24, -1), avcc)

    def moov(at):
        stbl = box(b'stbl', full(b'stsd', i32(1), avc1), full(b'stts', i32(1, len(pics), ms)),
                   full(b'stss', i32(len(pics) // WHOLE, *range(1, len(pics) + 1, WHOLE))),
                   full(b'stsc', i32(1, 1, len(pics), 1)), full(b'stsz', i32(0, len(pics), *(4 + len(x) for x in pics))), full(b'stco', i32(1, at)))
        minf = box(b'minf', full(b'vmhd', bytes(8), flags=1), box(b'dinf', full(b'dref', i32(1), full(b'url ', flags=1))), stbl)
        mdia = box(b'mdia', full(b'mdhd', i32(0, 0, 1000, seconds * 1000), struct.pack('>HH', 0x55C4, 0)), full(b'hdlr', i32(0), b'vide', bytes(12), b'video\0'), minf)
        tkhd = full(b'tkhd', i32(0, 0, 1, 0, seconds * 1000), bytes(16), unity, i32(W << 16, H << 16), flags=3)
        mvhd = full(b'mvhd', i32(0, 0, 1000, seconds * 1000, 0x10000), struct.pack('>H', 0x100), bytes(10), unity, bytes(24), i32(3 if sound else 2))
        return box(b'moov', mvhd, box(b'trak', tkhd, mdia), *([silent(at + len(seen))] if sound else []))

    def silent(at):
        tell = lambda tag, body: bytes([tag, len(body)]) + body
        what = tell(4, bytes([0x40, 0x15, 0, 0, 0]) + i32(3000, 3000) + tell(5, b'\x12\x08'))          # AAC-LC, 44100, one channel
        mp4a = box(b'mp4a', bytes(6), struct.pack('>H', 1), bytes(8), struct.pack('>HHHH', 1, 16, 0, 0), i32(RATE << 16), full(b'esds', tell(3, b'\0\2\0' + what + tell(6, b'\2'))))
        stbl = box(b'stbl', full(b'stsd', i32(1), mp4a), full(b'stts', i32(1, heard, 1024)), full(b'stsc', i32(1, 1, heard, 1)), full(b'stsz', i32(len(SILENCE), heard)), full(b'stco', i32(1, at)))
        minf = box(b'minf', full(b'smhd', bytes(4)), box(b'dinf', full(b'dref', i32(1), full(b'url ', flags=1))), stbl)
        mdia = box(b'mdia', full(b'mdhd', i32(0, 0, RATE, heard * 1024), struct.pack('>HH', 0x55C4, 0)), full(b'hdlr', i32(0), b'soun', bytes(12), b'sound\0'), minf)
        tkhd = full(b'tkhd', i32(0, 0, 2, 0, seconds * 1000), bytes(12), struct.pack('>HH', 0x100, 0), unity, i32(0, 0), flags=3)
        return box(b'trak', tkhd, mdia)
    if index_last:
        return ftyp + box(b'mdat', data) + moov(len(ftyp) + 8)
    return ftyp + moov(len(ftyp) + len(moov(0)) + 8) + box(b'mdat', data)


def crc_mpeg(data):
    c = 0xFFFFFFFF
    for x in data:
        c ^= x << 24
        for _ in range(8):
            c = (c << 1 ^ 0x04C11DB7 if c & 0x80000000 else c << 1) & 0xFFFFFFFF
    return struct.pack('>I', c)


def ts(seconds):
    """The same pictures in an MPEG transport stream, what television and some cameras write."""
    out, count = bytearray(), {}

    def packet(pid, payload, first, extra=b''):
        """extra: the adaptation field without its length, which also fills a packet up. Answers what did not fit."""
        room = 183 - len(extra) if extra else 184
        part, rest = payload[:room], payload[room:]
        spare = room - len(part)
        if extra:
            extra += b'\xff' * spare
            field = bytes([len(extra)]) + extra
        else:
            field = b'' if not spare else b'\0' if spare == 1 else bytes([spare - 1, 0]) + b'\xff' * (spare - 2)
        n = count.get(pid, 0)
        count[pid] = (n + 1) % 16
        out.extend(struct.pack('>BHB', 0x47, (0x4000 if first else 0) | pid, (0x30 if field else 0x10) | n) + field + part)
        return rest

    def table(pid, kind, no, body):
        t = struct.pack('>BHHBBB', kind, 0xB000 | len(body) + 9, no, 0xC1, 0, 0) + body
        t = b'\0' + t + crc_mpeg(t)
        packet(pid, t + b'\xff' * (184 - len(t)), True)
    for i, pic in enumerate(frames(seconds)):
        first, t = i % WHOLE == 0, 90000 + i * 90000 // FPS
        if first:
            table(0, 0, 1, struct.pack('>HH', 1, 0xE000 | 0x1000))
            table(0x1000, 2, 1, struct.pack('>HHBHH', 0xE000 | 0x100, 0xF000, 0x1B, 0xE000 | 0x100, 0xF000))
        unit = b''.join(b'\0\0\0\1' + n for n in ([b'\x09\xf0'] + ([sps(), pps()] if first else []) + [pic]))
        stamp = bytes([0x21 | t >> 29 & 14]) + struct.pack('>HH', (t >> 15 & 0x7FFF) << 1 | 1, (t & 0x7FFF) << 1 | 1)
        pes = b'\0\0\1\xe0' + struct.pack('>H', len(unit) + 8) + b'\x80\x80\x05' + stamp + unit
        clock = t - 45000
        rest = packet(0x100, pes, True, bytes([0x50 if first else 0x10]) + struct.pack('>IH', clock >> 1, (clock & 1) << 15 | 0x7E00))
        while rest:
            rest = packet(0x100, rest, False)
    return bytes(out)


def wav(seconds, rate=8000):
    """A tone that swells and fades, 16 bits, one channel."""
    n = seconds * rate
    data = b''.join(struct.pack('<h', int(9000 * math.sin(math.pi * i / n) * math.sin(2 * math.pi * 440 * i / rate))) for i in range(n))
    return b'RIFF' + struct.pack('<I', 36 + len(data)) + b'WAVEfmt ' + struct.pack('<IHHIIHH', 16, 1, 1, rate, 2 * rate, 2, 16) + b'data' + struct.pack('<I', len(data)) + data


def write_all(out):
    camera = mp4(20, index_last=True)
    for name, data in [('video.mp4', mp4(120)), ('video-ovoz.mp4', mp4(120, sound=True)), ('video.ts', ts(60)), ('video-kesik.mp4', camera[:len(camera) // 2]), ('ovoz.wav', wav(5))]:
        with open(out(name), 'wb') as f:
            f.write(data)
