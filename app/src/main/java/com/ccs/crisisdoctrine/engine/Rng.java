package com.ccs.crisisdoctrine.engine;

import java.util.Random;

/**
 * The simulation's only source of randomness, wrapped so a campaign can be restored exactly.
 *
 * <p>A bare {@link Random} cannot be persisted: its internal state is not readable, so saving
 * the seed alone would restore the stream to its beginning and every future roll of a reloaded
 * campaign would repeat rolls the player already lived through. This class counts the draws it
 * has served, which is enough to reconstruct the stream: seed the generator and replay that many
 * draws ({@link #restore}). Replay is O(draws), and a long campaign issues a few thousand — far
 * too cheap to matter next to reading the save file.</p>
 *
 * <p>The seed is also the handle procedural generation needs. Anything derived from it — a
 * generated world, a generated event — can be rebuilt identically from the save instead of
 * being serialized field by field, provided the generator itself does not change.</p>
 *
 * <p>Sim-thread only, like the rest of the engine's mutable state; no synchronization.</p>
 */
public final class Rng {

    private final long seed;
    private final Random random;
    private long draws;

    public Rng(long seed) {
        this.seed = seed;
        this.random = new Random(seed);
    }

    /**
     * Rebuilds a generator mid-stream: same seed, fast-forwarded past {@code draws} draws.
     * A negative or absurd count is clamped rather than trusted — it arrives from a save file.
     */
    public static Rng restore(long seed, long draws) {
        Rng rng = new Rng(seed);
        long target = Math.max(0L, Math.min(draws, MAX_REPLAY_DRAWS));
        for (long i = 0; i < target; i++) {
            rng.random.nextInt();
        }
        rng.draws = target;
        return rng;
    }

    /**
     * Ceiling on replayed draws. A corrupt or hostile save must not be able to spin the CPU;
     * a campaign would have to run for centuries of in-game days to legitimately exceed this.
     */
    private static final long MAX_REPLAY_DRAWS = 20_000_000L;

    /**
     * Every draw advances the underlying generator by exactly one {@code next(int)} call, which
     * is what makes {@link #restore} exact. {@link Random#nextInt(int)} is not usable for that:
     * it retries on rejection for non-power-of-two bounds, so the number of underlying steps
     * depends on the values drawn. This buckets a single 32-bit draw by multiply-and-shift
     * instead: always in range, and biased by at most one part in 2^32 — invisible against the
     * bounds of 2..12 this engine actually asks for.
     */
    public int nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be positive: " + bound);
        }
        draws++;
        long raw = random.nextInt() & 0xFFFFFFFFL;
        return (int) ((raw * bound) >>> 32);
    }

    /** Uniform in [0, 1). One underlying draw, for the same replay reason as {@link #nextInt}. */
    public double nextDouble() {
        draws++;
        // nextInt() spans the full 32-bit range; shift to unsigned and scale.
        return (random.nextInt() & 0xFFFFFFFFL) / 4294967296.0;
    }

    public long getSeed() {
        return seed;
    }

    public long getDraws() {
        return draws;
    }
}
