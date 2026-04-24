package com.mythlane.gravityflip.wand;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe per-player wand selection store (pos1/pos2 keyed by player UUID). */
public final class WandSelectionStore {

    /** Immutable holder for a (possibly partial) selection. */
    public static final class Selection {
        public final int[] pos1;
        public final int[] pos2;

        Selection(int[] pos1, int[] pos2) {
            this.pos1 = pos1;
            this.pos2 = pos2;
        }

        /** True iff both corners have been picked. */
        public boolean isComplete() {
            return pos1 != null && pos2 != null;
        }
    }

    private static final Selection EMPTY = new Selection(null, null);

    private final ConcurrentHashMap<UUID, Selection> byUuid = new ConcurrentHashMap<>();

    /** Records the Primary-click corner for the given player. */
    public void setPos1(UUID uuid, int x, int y, int z) {
        if (uuid == null) return;
        byUuid.compute(uuid, (k, prev) -> new Selection(
                new int[]{x, y, z},
                prev != null ? prev.pos2 : null));
    }

    /** Records the Secondary-click corner for the given player. */
    public void setPos2(UUID uuid, int x, int y, int z) {
        if (uuid == null) return;
        byUuid.compute(uuid, (k, prev) -> new Selection(
                prev != null ? prev.pos1 : null,
                new int[]{x, y, z}));
    }

    /** Returns the current selection for the given player (never null). */
    public Selection get(UUID uuid) {
        if (uuid == null) return EMPTY;
        Selection s = byUuid.get(uuid);
        return s != null ? s : EMPTY;
    }

    /** Forgets the selection for the given player. */
    public void clear(UUID uuid) {
        if (uuid == null) return;
        byUuid.remove(uuid);
    }

    /** Number of players with an in-flight selection. */
    public int size() {
        return byUuid.size();
    }
}
