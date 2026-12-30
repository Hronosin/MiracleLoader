package io.github.hronosin.miracle.toolchain;

import java.util.ArrayList;
import java.util.List;

/**
 * What the server remembers about one client's Telepathy batches, and what it makes of the next
 * one. An honest client numbers its batches 1, 2, 3... over one connection (TCP keeps them in
 * order) and sends a few per tick at most. Anything else didn't come from our client code:
 * replayed, reordered, forged, or flooded.
 *
 * <p>Pure bookkeeping, no game classes: {@link SelfTest} checks it without Minecraft.
 */
final class Inquisition {

    /** How many ticks' allowance an honest client may spend at once: a second's. */
    static final int BURST_TICKS = 20;

    private long lastSeq;
    private long tick = Long.MIN_VALUE;
    private double allowance;
    private int overBy;

    /** Bytes of a big message this client has sent the pieces of so far ({@link Litany.Mosaic}). */
    final Litany.Mosaic mosaic;

    Inquisition() {
        this(Telepathy.MAX_UP_MESSAGE);
    }

    Inquisition(int biggest) {
        mosaic = new Litany.Mosaic(biggest);
    }

    /**
     * The sins in this batch, if any. Updates the record either way. {@code now} is the time in
     * ticks (of the wall clock: 50 ms each, so a lagging server doesn't make an honest client look
     * fast). A client may send {@code maxPerTick} batches a tick on average, and a second's worth at
     * once: a client catching up after a hitch, or a network that held packets back and lets them
     * all through together, is honest. Only more than that is a flood.
     */
    List<String> examine(long seq, long now, int maxPerTick) {
        List<String> sins = new ArrayList<>(2);
        if (seq != lastSeq + 1) {
            sins.add("sent batch #" + seq + " where #" + (lastSeq + 1) + " was due: replayed, reordered or forged");
        }
        if (seq == lastSeq + 1) {
            lastSeq = seq; // only an honest batch moves the count: a forged #99 mustn't make the real #4 look late
        }
        double most = (double) maxPerTick * BURST_TICKS;
        if (tick == Long.MIN_VALUE) {
            allowance = most;
        } else if (now > tick) {
            allowance = Math.min(most, allowance + (double) (now - tick) * maxPerTick);
        }
        tick = Math.max(tick, now);
        allowance -= 1;
        if (allowance < 0) {
            allowance = 0;
            overBy++;
            sins.add("sent more than " + maxPerTick + " batches a tick for a second (" + overBy
                    + " over); an honest client sends " + maxPerTick + " at most");
        } else {
            overBy = 0;
        }
        return sins;
    }
}
