package com.notrotmg.domain;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/** Memento caretaker: retains opaque backups and decides when to restore one. */
public final class TimeReversal {
    public static final double REWIND_SECONDS = 6;
    public static final double COOLDOWN_SECONDS = 15;
    private static final double EPSILON = 1e-8;

    private final Player player;
    private final Deque<Frame> history = new ArrayDeque<>();
    private Frame restorePoint;
    private double elapsedSeconds;
    private double cooldownRemaining;
    private long castSequence;

    TimeReversal(Player player) {
        this.player = Objects.requireNonNull(player);
    }

    public void update(double deltaSeconds) {
        elapsedSeconds += deltaSeconds;
        cooldownRemaining = Math.max(0, cooldownRemaining - deltaSeconds);
        if (!canRecord()) {
            history.clear();
            restorePoint = null;
            return;
        }

        history.addLast(new Frame(elapsedSeconds, player.createMemento()));
        double cutoff = elapsedSeconds - REWIND_SECONDS;
        while (!history.isEmpty() && history.peekFirst().time() <= cutoff + EPSILON) {
            restorePoint = history.removeFirst();
        }
    }

    public boolean cast() {
        if (!canRecord() || restorePoint == null || cooldownRemaining > EPSILON) {
            return false;
        }
        if (!restorePoint.memento().restore()) {
            return false;
        }

        // Spell cooldown and history are outside the saved combat state.
        cooldownRemaining = COOLDOWN_SECONDS;
        castSequence++;
        history.clear();
        restorePoint = null;
        history.addLast(new Frame(elapsedSeconds, player.createMemento()));
        return true;
    }

    public double readyInSeconds() {
        if (!canRecord()) {
            return REWIND_SECONDS;
        }
        double historyRemaining = restorePoint != null ? 0
                : history.isEmpty() ? REWIND_SECONDS
                : Math.max(0, REWIND_SECONDS - (elapsedSeconds - history.peekFirst().time()));
        double remaining = Math.max(historyRemaining, cooldownRemaining);
        return remaining <= EPSILON ? 0 : remaining;
    }

    public long castSequence() {
        return castSequence;
    }

    private boolean canRecord() {
        return player.isAlive() && player.lifeStatus() == PlayerLifeStatus.ALIVE
                && player.timeReversalEquipped();
    }

    private record Frame(double time, Player.Memento memento) {
    }
}
