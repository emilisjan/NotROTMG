package com.notrotmg.protocol.servertoclient;

import com.notrotmg.domain.CharacterClass;
import com.notrotmg.domain.PlayerLifeStatus;

/** Immutable network representation of one player. */
public record PlayerSnapshot(
        String id,
        int x,
        int y,
        int size,
        int level,
        int currentHealth,
        int maxHealth,
        CharacterClass characterClass,
        PlayerLifeStatus lifeStatus,
        double respawnSecondsRemaining,
        double protectionSecondsRemaining,
        boolean godMode,
        boolean timeReversalEquipped,
        double timeReversalReadyInSeconds,
        long timeReversalSequence
) {
}
