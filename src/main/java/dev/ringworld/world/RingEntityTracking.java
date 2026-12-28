package dev.ringworld.world;

/** Entity visibility is independent of whether exterior void terrain is sent. */
public final class RingEntityTracking {
    private RingEntityTracking() { }

    /**
     * Keeps an existing pairing while its canonical destination chunk remains
     * in the player's periodic watch window. Vanilla still owns initial
     * pairing inside the terrain band. Exterior entities may also start a
     * pairing within the same distance window without waiting for a void chunk
     * which is deliberately never sent. Vanilla still owns tracking range.
     */
    public static boolean shouldRemainPaired(boolean vanillaChunkTracked,
                                             boolean alreadyPaired,
                                             boolean canonicalChunkWatched,
                                             boolean exteriorChunkWatched) {
        return vanillaChunkTracked || exteriorChunkWatched
                || alreadyPaired && canonicalChunkWatched;
    }

    /**
     * The rider's immediate mount packet can precede another seat change in
     * the same tick. Include the final snapshot for that rider as well.
     */
    public static boolean needsFinalSeats(java.util.List<?> previous, java.util.List<?> current, Object rider) {
        int oldSeat = previous.indexOf(rider);
        int newSeat = current.indexOf(rider);
        if ((oldSeat < 0) == (newSeat < 0)) return false;
        boolean boarded = newSeat >= 0;
        var longer = boarded ? current : previous;
        var shorter = boarded ? previous : current;
        if (longer.size() != shorter.size() + 1) return true;
        // A net change of one can hide swaps or a change of seat order.
        int changed = boarded ? newSeat : oldSeat;
        for (int i = 0; i < shorter.size(); i++) {
            if (!java.util.Objects.equals(shorter.get(i), longer.get(i < changed ? i : i + 1))) return true;
        }
        return false;
    }
}
