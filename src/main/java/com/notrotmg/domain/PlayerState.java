package com.notrotmg.domain;

import com.notrotmg.domain.projectile.Projectile;

import java.util.List;
import java.util.Objects;

public abstract class PlayerState {
    protected final Player player;

    protected PlayerState(Player player) {
        this.player = Objects.requireNonNull(player);
    }

    public abstract void move(double deltaSeconds, WorldBounds bounds);

    public abstract List<Projectile> attack(double deltaSeconds);

    public abstract void takeDamage(double damage);

    public abstract void updateLife(double deltaSeconds, boolean hasLivingTeammate);

    public abstract PlayerLifeStatus status();

    public double respawnSecondsRemaining() {
        return 0;
    }

    public double protectionSecondsRemaining() {
        return 0;
    }
}
