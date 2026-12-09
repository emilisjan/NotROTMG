package com.notrotmg.domain;

import com.notrotmg.domain.projectile.Projectile;

import java.util.List;

public final class AliveState extends PlayerState {
    public AliveState(Player player) {
        super(player);
    }

    @Override
    public void move(double deltaSeconds, WorldBounds bounds) {
        if (player.isAlive()) {
            player.moveAlive(deltaSeconds, bounds);
        }
    }

    @Override
    public List<Projectile> attack(double deltaSeconds) {
        return player.isAlive() ? player.attackAlive(deltaSeconds) : List.of();
    }

    @Override
    public void takeDamage(double damage) {
        if (!player.godMode()) {
            player.applyDamage(damage);
        }
    }

    @Override
    public void updateLife(double deltaSeconds, boolean hasLivingTeammate) {
        // Resolve lethal damage after all combat this tick, using the final survivor count.
        if (!player.isAlive()) {
            player.stopActions();
            player.changeState(hasLivingTeammate
                    ? new WaitingForRespawnState(player)
                    : new DeadState(player));
        }
    }

    @Override
    public PlayerLifeStatus status() {
        return PlayerLifeStatus.ALIVE;
    }
}
