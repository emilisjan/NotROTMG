package com.notrotmg.domain;

import com.notrotmg.domain.projectile.Projectile;

import java.util.List;

public final class WaitingForRespawnState extends PlayerState {
    public static final double RESPAWN_DELAY_SECONDS = 30;
    private double remainingSeconds = RESPAWN_DELAY_SECONDS;

    public WaitingForRespawnState(Player player) {
        super(player);
    }

    @Override
    public void move(double deltaSeconds, WorldBounds bounds) {
        // A player waiting to respawn cannot move.
    }

    @Override
    public List<Projectile> attack(double deltaSeconds) {
        return List.of();
    }

    @Override
    public void takeDamage(double damage) {
        // The player is already dead while waiting to respawn.
    }

    @Override
    public void updateLife(double deltaSeconds, boolean hasLivingTeammate) {
        // A team wipe takes priority even when this tick would finish the countdown.
        if (!hasLivingTeammate) {
            player.stopActions();
            player.changeState(new DeadState(player));
            return;
        }
        remainingSeconds = Math.max(0, remainingSeconds - deltaSeconds);
        if (remainingSeconds <= 1e-9) {
            player.restoreForRespawn();
            player.changeState(new RespawnProtectionState(player));
        }
    }

    @Override
    public PlayerLifeStatus status() {
        return PlayerLifeStatus.WAITING_FOR_RESPAWN;
    }

    @Override
    public double respawnSecondsRemaining() {
        return remainingSeconds;
    }
}
