package com.mythlane.gravityflip.physics;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Pure-diff + tracker-semantics tests for {@link GravityApplier}. */
class GravityApplierDiffTest {

    @Test
    void diffComputesToFlipAndToRestore() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), d = UUID.randomUUID();
        Set<UUID> previous = new HashSet<>(Set.of(a, b, c));
        Set<UUID> current = new HashSet<>(Set.of(b, c, d));
        GravityApplier.DiffResult res = GravityApplier.diff(previous, current);
        assertEquals(Set.of(d), res.toFlip);
        assertEquals(Set.of(a), res.toRestore);
    }

    @Test
    void diffEmptyPreviousFlipsAll() {
        UUID x = UUID.randomUUID(), y = UUID.randomUUID();
        GravityApplier.DiffResult res = GravityApplier.diff(new HashSet<>(), new HashSet<>(Set.of(x, y)));
        assertEquals(Set.of(x, y), res.toFlip);
        assertTrue(res.toRestore.isEmpty());
    }

    @Test
    void diffEmptyCurrentRestoresAll() {
        UUID x = UUID.randomUUID(), y = UUID.randomUUID();
        GravityApplier.DiffResult res = GravityApplier.diff(new HashSet<>(Set.of(x, y)), new HashSet<>());
        assertTrue(res.toFlip.isEmpty());
        assertEquals(Set.of(x, y), res.toRestore);
    }

    @Test
    void diffNoChange() {
        UUID a = UUID.randomUUID();
        GravityApplier.DiffResult res = GravityApplier.diff(
                new HashSet<>(Set.of(a)), new HashSet<>(Set.of(a)));
        assertTrue(res.toFlip.isEmpty());
        assertTrue(res.toRestore.isEmpty());
    }

    @Test
    void trackerInitiallyEmpty() {
        GravityApplier applier = new GravityApplier(t -> {});
        assertTrue(applier.previouslyInvertedView().isEmpty());
    }

    @Test
    void trackerEvolvesViaPackagePrivateUpdate() {
        GravityApplier applier = new GravityApplier(t -> {});
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();

        applier.__updateTrackerForTest(new HashSet<>(Set.of(a, b)));
        assertEquals(Set.of(a, b), applier.previouslyInvertedView());

        applier.__updateTrackerForTest(new HashSet<>());
        assertTrue(applier.previouslyInvertedView().isEmpty());

        applier.__updateTrackerForTest(new HashSet<>(Set.of(c)));
        assertEquals(Set.of(c), applier.previouslyInvertedView());

        Set<UUID> view = applier.previouslyInvertedView();
        assertThrows(UnsupportedOperationException.class, () -> view.add(UUID.randomUUID()));
    }

    // These tests target the pure seam buildFlaggedDecision because PhysicsValues static init
    // triggers ExceptionInInitializerError outside the Hytale runtime.

    @Test
    void buildFlaggedDecisionPreservesMassAndDrag() {
        GravityApplier.FlaggedDecision out = GravityApplier.buildFlaggedDecision(1.5, 0.7, true);
        assertEquals(1.5, out.mass, 1e-9);
        assertEquals(0.7, out.drag, 1e-9);
        assertTrue(out.invertedGravity);
    }

    @Test
    void buildFlaggedDecisionIsIdempotentWhenAlreadyTarget() {
        GravityApplier.FlaggedDecision out = GravityApplier.buildFlaggedDecision(2.0, 0.3, true);
        assertEquals(2.0, out.mass, 1e-9);
        assertEquals(0.3, out.drag, 1e-9);
        assertTrue(out.invertedGravity);
    }
}
