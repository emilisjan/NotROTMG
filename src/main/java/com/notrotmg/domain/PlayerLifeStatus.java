package com.notrotmg.domain;

/** Public description of a player's life state, used by network snapshots. */
public enum PlayerLifeStatus {
    ALIVE,
    WAITING_FOR_RESPAWN,
    RESPAWN_PROTECTION,
    DEAD
}
