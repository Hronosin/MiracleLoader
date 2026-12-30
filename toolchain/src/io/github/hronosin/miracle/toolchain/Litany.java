package io.github.hronosin.miracle.toolchain;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Telepathy's wire format. Pure bytes, no game classes, so {@link SelfTest} can check it
 * without Minecraft.
 *
 * <pre>
 * batch    = 'M' 'T' version:u8(1) seq:varint count:varint message*count
 * message  = channel:i32 (FNV-1a of its name) length:varint scroll:bytes
 * </pre>
 *
 * One batch is everything one side said during one tick (several, if it didn't fit one packet).
 * The sequence number counts batches per connection and direction, from 1.
 *
 * <p>A message too big for one packet (since 1.50.0) travels as pieces: messages on the reserved
 * channel {@link #PIECE}, one after another, each carrying a slice of the whole framed message:
 *
 * <pre>
 * piece    = flags:u8 (1 first, 2 last) [total:varint, if first] slice:bytes
 * </pre>
 *
 * The receiving side glues them back with a {@link Mosaic}, which holds at most one message at a
 * time and never more than its limit, whatever the pieces claim.
 */
final class Litany {

    static final int VERSION = 1;

    /** The reserved channel pieces of big messages travel on ({@code miracle:piece}; no mod can take the name). */
    static final String PIECE_NAME = "miracle:piece";
    static final int PIECE = Telepathy.hash(PIECE_NAME);
    private static final int FIRST = 1;
    private static final int LAST = 2;

    record Message(int hash, byte[] body) {
    }

    record Batch(long seq, List<Message> messages) {
    }

    private Litany() {
    }

    /** One message, framed: its channel's hash, its length, its bytes. One exact allocation. */
    static byte[] frame(int hash, byte[] body) {
        byte[] out = new byte[4 + varSize(body.length) + body.length];
        out[0] = (byte) (hash >>> 24);
        out[1] = (byte) (hash >>> 16);
        out[2] = (byte) (hash >>> 8);
        out[3] = (byte) hash;
        int at = putVar(out, 4, body.length);
        System.arraycopy(body, 0, out, at, body.length);
        return out;
    }

    /**
     * Framed messages into as few batches as fit in {@code max} bytes each; a single message
     * bigger than that still gets a batch of its own. {@code seq[0]} is the last number used,
     * and is advanced. Each batch is one exact allocation.
     */
    static List<byte[]> batches(List<byte[]> messages, long[] seq, int max) {
        List<byte[]> out = new ArrayList<>(1);
        int i = 0;
        while (i < messages.size()) {
            int from = i;
            int size = 0;
            while (i < messages.size() && (i == from || size + messages.get(i).length <= max - 16)) {
                size += messages.get(i++).length;
            }
            int count = i - from;
            long n = ++seq[0];
            byte[] batch = new byte[3 + varSize(n) + varSize(count) + size];
            batch[0] = 'M';
            batch[1] = 'T';
            batch[2] = VERSION;
            int at = putVar(batch, 3, n);
            at = putVar(batch, at, count);
            for (int k = from; k < i; k++) {
                byte[] m = messages.get(k);
                System.arraycopy(m, 0, batch, at, m.length);
                at += m.length;
            }
            out.add(batch);
        }
        return out;
    }

    private static int varSize(long v) {
        int n = 1;
        while ((v & ~0x7FL) != 0) {
            v >>>= 7;
            n++;
        }
        return n;
    }

    private static int putVar(byte[] d, int at, long v) {
        while ((v & ~0x7FL) != 0) {
            d[at++] = (byte) ((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        d[at++] = (byte) v;
        return at;
    }

    /**
     * A framed message as it goes into an outbox: itself, if it fits a batch of {@code max} bytes,
     * or else its pieces, each of which does.
     */
    static List<byte[]> pieces(byte[] framed, int max) {
        int room = max - 16;
        if (framed.length <= room) {
            return List.of(framed);
        }
        int slice = room - 4 - 6 - 1 - 5;   // the piece's own frame: hash, length, flags, total
        List<byte[]> out = new ArrayList<>(framed.length / slice + 1);
        for (int at = 0; at < framed.length; at += slice) {
            int n = Math.min(slice, framed.length - at);
            ByteArrayOutputStream body = new ByteArrayOutputStream(n + 6);
            int flags = (at == 0 ? FIRST : 0) | (at + n == framed.length ? LAST : 0);
            body.write(flags);
            if (at == 0) {
                writeVar(body, framed.length);
            }
            body.write(framed, at, n);
            out.add(frame(PIECE, body.toByteArray()));
        }
        return out;
    }

    /** One framed message ({@link #frame}), read back. */
    static Message parseOne(byte[] d) {
        int[] pos = {0};
        if (d.length < 4) {
            throw new IllegalStateException("cut short");
        }
        int hash = ((d[0] & 0xFF) << 24) | ((d[1] & 0xFF) << 16) | ((d[2] & 0xFF) << 8) | (d[3] & 0xFF);
        pos[0] = 4;
        long len = readVar(d, pos);
        if (len != d.length - pos[0]) {
            throw new IllegalStateException("a message claims " + len + " bytes, " + (d.length - pos[0]) + " came");
        }
        return new Message(hash, Arrays.copyOfRange(d, pos[0], d.length));
    }

    /**
     * Glues one side's pieces back into messages. At most one message is put together at a time
     * (a sender sends each message's pieces one after another), and never more than {@code limit}
     * bytes are held: what a message claims to weigh is checked before anything is kept, and what
     * comes is counted against what was claimed. Anything out of that order throws, with a reason,
     * and forgets what was held.
     */
    static final class Mosaic {
        private final int limit;
        private ByteArrayOutputStream held;
        private int total;

        Mosaic(int limit) {
            this.limit = limit;
        }

        /** Takes a piece's body. The whole framed message once its last piece is in, else null. */
        byte[] add(byte[] piece) {
            try {
                return take(piece);
            } catch (RuntimeException e) {
                held = null;
                throw e;
            }
        }

        private byte[] take(byte[] piece) {
            if (piece.length < 1) {
                throw new IllegalStateException("an empty piece");
            }
            int flags = piece[0] & 0xFF;
            int[] pos = {1};
            if ((flags & ~(FIRST | LAST)) != 0) {
                throw new IllegalStateException("a piece with flags " + flags);
            }
            if ((flags & FIRST) != 0) {
                if (held != null) {
                    throw new IllegalStateException("a new message began before the last one ended");
                }
                long claimed = readVar(piece, pos);
                if (claimed < 1 || claimed > limit) {
                    throw new IllegalStateException("a message of " + claimed + " bytes, above the limit of " + limit);
                }
                total = (int) claimed;
                held = new ByteArrayOutputStream(Math.min(total, 1 << 16));
            } else if (held == null) {
                throw new IllegalStateException("a piece of a message that never began");
            }
            int n = piece.length - pos[0];
            if (held.size() + n > total) {
                throw new IllegalStateException("pieces of more than the " + total + " bytes claimed");
            }
            held.write(piece, pos[0], n);
            if ((flags & LAST) == 0) {
                return null;
            }
            if (held.size() != total) {
                throw new IllegalStateException("a message of " + total + " bytes ended at " + held.size());
            }
            byte[] whole = held.toByteArray();
            held = null;
            return whole;
        }

        /** Bytes held for a message not yet whole. */
        int holding() {
            return held == null ? 0 : held.size();
        }
    }

    /**
     * A client's pace: at most {@code perTick} batches a tick (by the clock, 50 ms), none saved up
     * beyond that. A client catching up after a hitch runs many ticks in a few milliseconds; their
     * messages then wait and go together, instead of as a flood the server's Inquisition would see.
     */
    static final class Pace {
        private final int perTick;
        private double allowance;
        private long last = Long.MIN_VALUE;

        Pace(int perTick) {
            this.perTick = perTick;
            this.allowance = perTick;
        }

        /** The clock moved to {@code nanos}: how many batches may go now. Take them with {@link #spend}. */
        int allowed(long nanos) {
            if (last != Long.MIN_VALUE && nanos > last) {
                allowance = Math.min(perTick, allowance + (nanos - last) / 50_000_000.0 * perTick);
            }
            last = Math.max(last, nanos);
            return (int) allowance;
        }

        void spend(int batches) {
            allowance -= batches;
        }

        /** A new connection: a full allowance. */
        void reset() {
            allowance = perTick;
        }
    }

    /** Reads a batch. Throws, with a reason, on anything that isn't exactly one. */
    static Batch parse(byte[] d) {
        int[] pos = {0};
        if (d.length < 3 || d[0] != 'M' || d[1] != 'T') {
            throw new IllegalStateException("not a Telepathy batch");
        }
        if (d[2] != VERSION) {
            throw new IllegalStateException("format " + d[2] + ", this side speaks " + VERSION);
        }
        pos[0] = 3;
        long seq = readVar(d, pos);
        long count = readVar(d, pos);
        if (count < 0 || count > d.length) {
            throw new IllegalStateException("claims " + count + " messages");
        }
        List<Message> ms = new ArrayList<>();
        for (long i = 0; i < count; i++) {
            if (d.length - pos[0] < 4) {
                throw new IllegalStateException("cut short");
            }
            int hash = ((d[pos[0]] & 0xFF) << 24) | ((d[pos[0] + 1] & 0xFF) << 16)
                    | ((d[pos[0] + 2] & 0xFF) << 8) | (d[pos[0] + 3] & 0xFF);
            pos[0] += 4;
            long len = readVar(d, pos);
            if (len < 0 || len > d.length - pos[0]) {
                throw new IllegalStateException("a message claims " + len + " bytes");
            }
            byte[] body = new byte[(int) len];
            System.arraycopy(d, pos[0], body, 0, body.length);
            pos[0] += body.length;
            ms.add(new Message(hash, body));
        }
        if (pos[0] != d.length) {
            throw new IllegalStateException((d.length - pos[0]) + " stray bytes at the end");
        }
        return new Batch(seq, ms);
    }

    private static void writeVar(ByteArrayOutputStream out, long v) {
        while ((v & ~0x7FL) != 0) {
            out.write((int) ((v & 0x7F) | 0x80));
            v >>>= 7;
        }
        out.write((int) v);
    }

    private static long readVar(byte[] d, int[] pos) {
        long v = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (pos[0] >= d.length) {
                throw new IllegalStateException("cut short");
            }
            byte b = d[pos[0]++];
            v |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return v;
            }
        }
        throw new IllegalStateException("a number that never ends");
    }
}
