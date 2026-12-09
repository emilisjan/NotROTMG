package com.notrotmg.server;

import com.notrotmg.common.json.JacksonJsonCodec;
import com.notrotmg.domain.CharacterClass;
import com.notrotmg.domain.GameRules;
import com.notrotmg.domain.PlayerLifeStatus;
import com.notrotmg.domain.Position;
import com.notrotmg.domain.enemy.RegularEnemy;
import com.notrotmg.domain.projectile.AttackContext;
import com.notrotmg.domain.projectile.AttackStrategy;
import com.notrotmg.domain.projectile.Projectile;
import com.notrotmg.domain.projectile.ProjectileBuilder;
import com.notrotmg.domain.projectile.ProjectileSpec;
import com.notrotmg.protocol.clienttoserver.ClientCommand;
import com.notrotmg.protocol.clienttoserver.PlayerInput;
import com.notrotmg.protocol.clienttoserver.SetGodModeCommand;
import com.notrotmg.protocol.servertoclient.GameSnapshot;
import com.notrotmg.protocol.servertoclient.PlayerSnapshot;
import com.notrotmg.protocol.servertoclient.ServerMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class PlayerRespawnTest {
    @Test
    void godModeProtectsOnlyItsOwnerAndTurningItOffRestoresDamage() {
        AuthoritativeGameWorld world = worldWithPlayers(2);
        JacksonJsonCodec codec = new JacksonJsonCodec();
        SetGodModeCommand command = new SetGodModeCommand(true);
        assertEquals(command, codec.decode(codec.encode(command), ClientCommand.class));
        world.setGodMode("p1", command.enabled());
        killOnNextTick(world, "p1");
        killOnNextTick(world, "p2");
        world.tick();

        PlayerSnapshot protectedPlayer = player(world, "p1");
        assertTrue(protectedPlayer.godMode());
        assertEquals(protectedPlayer.maxHealth(), protectedPlayer.currentHealth());
        assertEquals(PlayerLifeStatus.ALIVE, protectedPlayer.lifeStatus());
        assertFalse(player(world, "p2").godMode());
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player(world, "p2").lifeStatus());
        GameSnapshot snapshot = world.snapshot().forPlayer("p1");
        assertEquals(snapshot, codec.decode(codec.encode(snapshot), ServerMessage.class));

        world.setGodMode("p1", false);
        world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
        killOnNextTick(world, "p1");
        world.tick();
        assertFalse(player(world, "p1").godMode());
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p1").lifeStatus());
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p2").lifeStatus());
    }

    @Test
    void serverRespawnsAtDeathPositionAfterThirtySecondsThenProtectsForThreeSecondsAndPreservesInventory() {
        AuthoritativeGameWorld world = worldWithPlayers(2);
        var inventory = world.inventorySnapshot("p1");
        PlayerSnapshot original = player(world, "p1");
        world.acceptInput("p1", new PlayerInput(1, 1));
        tickWithoutEnemies(world);
        world.acceptInput("p1", new PlayerInput(0, 0));
        PlayerSnapshot beforeDeath = player(world, "p1");
        assertNotEquals(original.x(), beforeDeath.x());
        assertNotEquals(original.y(), beforeDeath.y());
        killOnNextTick(world, "p1");
        world.tick();
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player(world, "p1").lifeStatus());
        assertEquals(30, player(world, "p1").respawnSecondsRemaining());

        for (int tick = 0; tick < GameRules.TICKS_PER_SECOND * 30 - 1; tick++) {
            tickWithoutEnemies(world);
        }
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player(world, "p1").lifeStatus());
        tickWithoutEnemies(world);
        PlayerSnapshot respawned = player(world, "p1");
        assertEquals(PlayerLifeStatus.RESPAWN_PROTECTION, respawned.lifeStatus());
        assertEquals(3, respawned.protectionSecondsRemaining());
        assertEquals(0, respawned.respawnSecondsRemaining());
        assertFalse(respawned.godMode());
        assertEquals(respawned.maxHealth(), respawned.currentHealth());
        assertEquals(beforeDeath.x(), respawned.x());
        assertEquals(beforeDeath.y(), respawned.y());
        assertEquals(inventory, world.inventorySnapshot("p1"));

        JacksonJsonCodec codec = new JacksonJsonCodec();
        GameSnapshot snapshot = world.snapshot().forPlayer("p1");
        assertEquals(snapshot, codec.decode(codec.encode(snapshot), ServerMessage.class));

        killOnNextTick(world, "p1");
        world.tick();
        assertEquals(respawned.maxHealth(), player(world, "p1").currentHealth(),
                "a real enemy projectile must not damage the protected player");
        for (int tick = 0; tick < GameRules.TICKS_PER_SECOND * 3 - 2; tick++) {
            tickWithoutEnemies(world);
        }
        assertEquals(PlayerLifeStatus.RESPAWN_PROTECTION, player(world, "p1").lifeStatus());
        tickWithoutEnemies(world);
        assertEquals(PlayerLifeStatus.ALIVE, player(world, "p1").lifeStatus());
        assertEquals(0, player(world, "p1").protectionSecondsRemaining());
        killOnNextTick(world, "p1");
        world.tick();
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player(world, "p1").lifeStatus(),
                "normal damage and death resume when protection ends");
    }

    @Test
    void protectedPlayerCountsAsALivingTeammateAndStaysAliveWhenTheOtherPlayerDisconnects() {
        AuthoritativeGameWorld world = worldWithPlayers(2);
        killOnNextTick(world, "p1");
        world.tick();
        for (int tick = 0; tick < GameRules.TICKS_PER_SECOND * 30; tick++) {
            tickWithoutEnemies(world);
        }
        assertEquals(PlayerLifeStatus.RESPAWN_PROTECTION, player(world, "p1").lifeStatus());

        killOnNextTick(world, "p2");
        world.tick();
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player(world, "p2").lifeStatus());
        world.removePlayer("p2");
        assertEquals(PlayerLifeStatus.RESPAWN_PROTECTION, player(world, "p1").lifeStatus());
        assertTrue(player(world, "p1").currentHealth() > 0);
    }

    @Test
    void simultaneousDeathsProduceNoRespawnRegardlessOfPlayerOrder() {
        AuthoritativeGameWorld world = worldWithPlayers(2);
        killOnNextTick(world, "p1");
        killOnNextTick(world, "p2");
        world.tick();
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p1").lifeStatus());
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p2").lifeStatus());
        assertEquals(0, player(world, "p1").respawnSecondsRemaining());
        assertEquals(0, player(world, "p2").respawnSecondsRemaining());
    }

    @Test
    void deathOfLastSurvivorCancelsRespawnOnItsFinalTick() {
        AuthoritativeGameWorld world = worldWithPlayers(2);
        killOnNextTick(world, "p1");
        world.tick();
        for (int tick = 0; tick < GameRules.TICKS_PER_SECOND * 30 - 1; tick++) {
            tickWithoutEnemies(world);
        }
        killOnNextTick(world, "p2");
        world.tick();
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p1").lifeStatus());
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p2").lifeStatus());
        assertEquals(0, player(world, "p1").currentHealth());
    }

    @Test
    void disconnectOfLastSurvivorImmediatelyCancelsWaiting() {
        AuthoritativeGameWorld world = worldWithPlayers(2);
        killOnNextTick(world, "p1");
        world.tick();
        world.removePlayer("p2");
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p1").lifeStatus());
        world.addPlayer("new-player", CharacterClass.WARRIOR);
        tickWithoutEnemies(world);
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p1").lifeStatus());
    }

    @Test
    void soloPlayerDiesWithoutCountdownAndLifeStateTravelsThroughJson() {
        AuthoritativeGameWorld world = worldWithPlayers(1);
        killOnNextTick(world, "p1");
        world.tick();
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p1").lifeStatus());
        world.setGodMode("p1", true);
        tickWithoutEnemies(world);
        assertEquals(PlayerLifeStatus.DEAD, player(world, "p1").lifeStatus(),
                "debug protection must not revive a dead player");
        assertEquals(0, player(world, "p1").currentHealth());
        JacksonJsonCodec codec = new JacksonJsonCodec();
        GameSnapshot snapshot = world.snapshot().forPlayer("p1");
        assertEquals(snapshot, codec.decode(codec.encode(snapshot), ServerMessage.class));
    }

    private static AuthoritativeGameWorld worldWithPlayers(int count) {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld();
        world.despawn("slime-1");
        world.despawn("boss-1");
        for (int i = 1; i <= count; i++) {
            world.addPlayer("p" + i, CharacterClass.WARRIOR);
        }
        return world;
    }

    private static PlayerSnapshot player(AuthoritativeGameWorld world, String id) {
        return world.snapshot().players().stream().filter(player -> player.id().equals(id)).findFirst().orElseThrow();
    }

    private static void tickWithoutEnemies(AuthoritativeGameWorld world) {
        world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
        world.tick();
        world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
    }

    private static void killOnNextTick(AuthoritativeGameWorld world, String playerId) {
        PlayerSnapshot player = player(world, playerId);
        // A real projectile sweeps the player's hitbox, exercising the normal combat pipeline.
        AttackStrategy lethalShot = new AttackStrategy() {
            @Override
            public AttackStrategy copy() {
                return this;
            }

            @Override
            public List<Projectile> attack(AttackContext context, ProjectileSpec spec,
                                           Supplier<ProjectileBuilder> builderFactory) {
                return List.of(AttackStrategy.launch(context,
                        new ProjectileSpec("test-projectile", 10000, 10000, 10, 1),
                        builderFactory.get(), context.aimDirection()));
            }
        };
        world.spawn(new RegularEnemy("lethal-" + playerId, new Position(player.x() + 46, player.y()))
                .withAttackStrategy(lethalShot));
    }
}
