package com.notrotmg.domain;

import com.notrotmg.domain.item.WarriorItemFactory;
import com.notrotmg.domain.projectile.ProjectileDefinitionFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlayerStateTest {
    private static final WorldBounds BOUNDS = new WorldBounds(1000, 1000);

    @Test
    void waitingBlocksGameplayAndRespawnsTheSamePlayerWithEquipmentAndFreshInput() {
        Position spawn = new Position(100, 100);
        Player player = new Player("player", 0, spawn, CharacterClass.WARRIOR);
        var weapon = new WarriorItemFactory(new ProjectileDefinitionFactory()).createWeapon();
        player.addItem(weapon);
        player.equipFromInventorySlot(0);
        player.movementDirection(new Vector2(1, 0));
        player.attackInput(new Position(700, 100), true);
        player.move(0.1, BOUNDS);
        var shots = player.updateAttack(0.1);
        assertEquals(4, shots.size(), "existing cross-shot Strategy is retained");
        assertSame(shots.get(0).definition(), shots.get(1).definition(), "Flyweight is retained");

        player.takeDamage(10000);
        player.updateLife(0, true);
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player.lifeStatus());
        assertEquals(30, player.respawnSecondsRemaining());
        Position deathPosition = player.position();
        assertNotEquals(spawn, deathPosition);
        player.movementDirection(new Vector2(1, 1));
        player.attackInput(new Position(900, 900), true);
        player.move(1, BOUNDS);
        assertEquals(deathPosition, player.position());
        assertTrue(player.updateAttack(1).isEmpty());
        player.takeDamage(10000);
        assertEquals(0, player.currentHealth());

        player.updateLife(29.9, true);
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player.lifeStatus());
        assertEquals(0.1, player.respawnSecondsRemaining(), 1e-8);
        player.updateLife(0.1, true);
        assertEquals(PlayerLifeStatus.RESPAWN_PROTECTION, player.lifeStatus());
        assertEquals(3, player.protectionSecondsRemaining());
        assertEquals(player.stats().maxHealth(), player.currentHealth());
        assertEquals(deathPosition, player.position(), "respawn keeps the death position");
        assertSame(weapon, player.inventory().equippedWeapon().orElseThrow());
        player.move(1, BOUNDS);
        assertEquals(deathPosition, player.position(), "stale movement is cleared on respawn");
        assertTrue(player.updateAttack(1).isEmpty(), "stale firing is cleared on respawn");
    }

    @Test
    void protectionAllowsGameplayAndExpiresAfterThreeSecondsWithoutNeedingATeammate() {
        Player player = new Player("player", 0, new Position(100, 100), CharacterClass.WARRIOR);
        player.addItem(new WarriorItemFactory(new ProjectileDefinitionFactory()).createWeapon());
        player.equipFromInventorySlot(0);
        player.takeDamage(10000);
        player.updateLife(0, true);
        player.updateLife(30, true);

        assertEquals(PlayerLifeStatus.RESPAWN_PROTECTION, player.lifeStatus());
        assertEquals(0, player.respawnSecondsRemaining());
        assertEquals(3, player.protectionSecondsRemaining());
        assertFalse(player.godMode());
        player.godMode(true);
        player.godMode(false);
        player.takeDamage(10000);
        assertEquals(player.stats().maxHealth(), player.currentHealth(),
                "turning off debug god mode must not disable respawn protection");

        Position beforeMoving = player.position();
        player.movementDirection(new Vector2(1, 0));
        player.attackInput(new Position(700, 100), true);
        player.move(0.1, BOUNDS);
        assertTrue(player.position().x() > beforeMoving.x());
        assertEquals(4, player.updateAttack(0.1).size());

        player.updateLife(2.9, false);
        assertEquals(PlayerLifeStatus.RESPAWN_PROTECTION, player.lifeStatus());
        assertEquals(0.1, player.protectionSecondsRemaining(), 1e-8);
        player.takeDamage(10000);
        assertTrue(player.isAlive());
        player.updateLife(0.1, false);
        assertEquals(PlayerLifeStatus.ALIVE, player.lifeStatus());
        assertEquals(0, player.protectionSecondsRemaining());
        player.takeDamage(10000);
        player.updateLife(0, false);
        assertEquals(PlayerLifeStatus.DEAD, player.lifeStatus());
    }

    @Test
    void soloDeathIsFinalEvenIfAnotherPlayerLaterJoins() {
        Player player = new Player("solo", 0, new Position(100, 100), CharacterClass.WARRIOR);
        player.takeDamage(10000);
        player.updateLife(0, false);
        assertEquals(PlayerLifeStatus.DEAD, player.lifeStatus());
        assertEquals(0, player.respawnSecondsRemaining());
        player.updateLife(100, true);
        assertEquals(PlayerLifeStatus.DEAD, player.lifeStatus());
        assertFalse(player.isAlive());
    }

    @Test
    void teamWipeTakesPriorityOverAnExpiringRespawnTimer() {
        Player player = new Player("player", 0, new Position(100, 100), CharacterClass.WARRIOR);
        player.takeDamage(10000);
        player.updateLife(0, true);
        player.updateLife(29.99, true);
        player.updateLife(0.01, false);
        assertEquals(PlayerLifeStatus.DEAD, player.lifeStatus());
        assertEquals(0, player.currentHealth());
        assertEquals(0, player.respawnSecondsRemaining());
    }
}
