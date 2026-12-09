package com.notrotmg.domain;

import com.notrotmg.domain.projectile.Projectile;

import java.util.List;

/** Final state for this life cycle; a new game/restart is outside the current feature. */
public final class DeadState extends PlayerState {
    public DeadState(Player player) {
        super(player);
    }

    @Override
    public void move(double deltaSeconds, WorldBounds bounds) {
        // Game over: movement is disabled.
    }

    @Override
    public List<Projectile> attack(double deltaSeconds) {
        return List.of();
    }

    @Override
    public void takeDamage(double damage) {
        // Game over: further damage has no effect.
    }

    @Override
    public void updateLife(double deltaSeconds, boolean hasLivingTeammate) {
        // Joining players or elapsed time do not restart a defeated player's life cycle.
    }

    @Override
    public PlayerLifeStatus status() {
        return PlayerLifeStatus.DEAD;
    }
}
