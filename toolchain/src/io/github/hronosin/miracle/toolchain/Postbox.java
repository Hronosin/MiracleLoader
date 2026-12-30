package io.github.hronosin.miracle.toolchain;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Telepathy's outboxes on the server: what each player is to be sent at the end of the tick. No
 * game classes ({@code P} is the game's ServerPlayer; {@link SelfTest} uses strings), so the rules
 * are checked without Minecraft:
 *
 * <ul>
 * <li>nobody ({@code null}) gets nothing, and the caller is told so;</li>
 * <li>a player who isn't there any more (left, or never got in) is skipped at the end of the
 * tick, and their outbox thrown away, not sent into a closed connection;</li>
 * <li>one player's send that throws costs that player their batch, never the others theirs, and
 * never the server its tick;</li>
 * <li>a player's outbox goes when they leave ({@link #forget}), not when the collector gets to it.</li>
 * </ul>
 *
 * Thread-safe: messages may be posted from any thread; {@link #drain} runs on the server's.
 */
final class Postbox<P> {

    /** One player's pending messages, and their batch counter. */
    private static final class Outbox {
        final List<byte[]> messages = new ArrayList<>();
        long seq;
    }

    /** Weak keys still: a player object the game dropped without telling us (a respawn's old one) mustn't stay. */
    private final Map<P, Outbox> boxes = new WeakHashMap<>();
    private final int max;

    /** {@code max}: the most bytes in one batch. */
    Postbox(int max) {
        this.max = max;
    }

    /** Puts one framed message (fitting a batch) in a player's outbox. False, and nothing kept, for nobody. */
    boolean post(P player, byte[] framed) {
        if (player == null) {
            return false;
        }
        synchronized (boxes) {
            Outbox o = boxes.get(player);
            if (o == null) {
                o = new Outbox();
                boxes.put(player, o);
            }
            o.messages.add(framed);
        }
        return true;
    }

    /** Puts framed messages (each fitting a batch) in a player's outbox. False, and nothing kept, for nobody. */
    boolean post(P player, List<byte[]> framed) {
        if (player == null) {
            return false;
        }
        synchronized (boxes) {
            Outbox o = boxes.computeIfAbsent(player, p -> new Outbox());
            o.messages.addAll(framed);
        }
        return true;
    }

    /**
     * The end of a tick: each player there ({@code present}) gets their messages as batches, through
     * {@code send}; each player who isn't is forgotten with whatever was waiting. A send that throws
     * goes to {@code failed}, and the rest of that player's batches with it. Returns the batches sent.
     */
    int drain(Predicate<P> present, BiConsumer<P, byte[]> send, BiConsumer<P, RuntimeException> failed) {
        List<Object[]> sends = null;
        synchronized (boxes) {
            for (Iterator<Map.Entry<P, Outbox>> it = boxes.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<P, Outbox> e = it.next();
                Outbox o = e.getValue();
                if (o.messages.isEmpty()) {
                    continue;
                }
                P p = e.getKey();
                boolean there;
                try {
                    there = p != null && present.test(p);
                } catch (RuntimeException ex) {
                    there = false;
                }
                if (!there) {
                    it.remove();
                    continue;
                }
                long[] seq = {o.seq};
                List<byte[]> batches = Litany.batches(o.messages, seq, max);
                o.seq = seq[0];
                o.messages.clear();
                if (sends == null) {
                    sends = new ArrayList<>();
                }
                sends.add(new Object[] {p, batches});
            }
        }
        if (sends == null) {
            return 0;
        }
        int sent = 0;
        for (Object[] s : sends) {
            @SuppressWarnings("unchecked")
            P p = (P) s[0];
            @SuppressWarnings("unchecked")
            List<byte[]> batches = (List<byte[]>) s[1];
            try {
                for (byte[] b : batches) {
                    send.accept(p, b);
                    sent++;
                }
            } catch (RuntimeException ex) {
                forget(p);
                failed.accept(p, ex);
            }
        }
        return sent;
    }

    /** A player left: whatever was waiting for them goes. */
    void forget(P player) {
        synchronized (boxes) {
            boxes.remove(player);
        }
    }

    /** The server stopped: everyone's outbox goes. */
    void clear() {
        synchronized (boxes) {
            boxes.clear();
        }
    }

    /** Players with an outbox (for the self-test). */
    int size() {
        synchronized (boxes) {
            return boxes.size();
        }
    }
}
