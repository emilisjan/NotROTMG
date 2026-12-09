package com.notrotmg.domain;

import com.notrotmg.domain.projectile.Projectile;

import java.util.List;

/** A living player can act normally, but ignores damage briefly after respawning. */
public final class RespawnProtectionState extends PlayerState {
    public static final double PROTECTION_DURATION_SECONDS = 3;
    private double remainingSeconds = PROTECTION_DURATION_SECONDS;

    public RespawnProtectionState(Player player) {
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
        // Protection belongs to this state, independently of the debug god-mode flag.
    }

    @Override
    public void updateLife(double deltaSeconds, boolean hasLivingTeammate) {
        // Already alive: losing a teammate cannot cancel this player's protection or life.
        remainingSeconds = Math.max(0, remainingSeconds - deltaSeconds);
        if (remainingSeconds <= 1e-9) {
            player.changeState(new AliveState(player));
        }
    }

    @Override
    public PlayerLifeStatus status() {
        return PlayerLifeStatus.RESPAWN_PROTECTION;
    }

    @Override
    public double protectionSecondsRemaining() {
        return remainingSeconds;
    }
}
