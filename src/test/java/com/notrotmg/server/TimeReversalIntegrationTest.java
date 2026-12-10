package com.notrotmg.server;

import com.notrotmg.common.json.JacksonJsonCodec;
import com.notrotmg.domain.CharacterClass;
import com.notrotmg.domain.GameRules;
import com.notrotmg.domain.PlayerLifeStatus;
import com.notrotmg.domain.Position;
import com.notrotmg.domain.enemy.RegularEnemy;
import com.notrotmg.domain.item.EquipmentSlot;
import com.notrotmg.domain.projectile.*;
import com.notrotmg.protocol.clienttoserver.CastTimeReversalCommand;
import com.notrotmg.protocol.clienttoserver.ClientCommand;
import com.notrotmg.protocol.clienttoserver.PlayerInput;
import com.notrotmg.protocol.servertoclient.PlayerSnapshot;
import com.notrotmg.protocol.servertoclient.ServerMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class TimeReversalIntegrationTest {
    @Test
    void wizardStartsWithEquippedSpellAndRewindsOnlyHimselfThroughTheRealWorldAndProtocol() {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld();
        world.addPlayer("wizard", CharacterClass.WIZARD);
        world.addPlayer("friend", CharacterClass.WARRIOR);
        assertTrue(player(world, "wizard").timeReversalEquipped());
        assertFalse(world.castTimeReversal("wizard"));
        var friend = player(world, "friend");
        var inventory = world.inventorySnapshot("wizard");
        world.acceptInput("wizard", new PlayerInput(1, 0));
        advance(world, 30);
        var saved = player(world, "wizard");
        advance(world, 180);
        world.acceptInput("wizard", new PlayerInput(0, 0));

        JacksonJsonCodec codec = new JacksonJsonCodec();
        CastTimeReversalCommand command = new CastTimeReversalCommand();
        assertEquals(command, codec.decode(codec.encode(command), ClientCommand.class));
        assertTrue(world.castTimeReversal("wizard"));
        var restored = player(world, "wizard");
        assertEquals(saved.x(), restored.x());
        assertEquals(saved.y(), restored.y());
        assertEquals(saved.currentHealth(), restored.currentHealth());
        assertEquals(1, restored.timeReversalSequence());
        assertEquals(friend, player(world, "friend"));
        assertEquals(inventory, world.inventorySnapshot("wizard"));
        assertFalse(world.castTimeReversal("friend"));
        assertFalse(world.castTimeReversal("wizard"));
        var snapshot = world.snapshot().forPlayer("wizard");
        assertEquals(snapshot, codec.decode(codec.encode(snapshot), ServerMessage.class));
    }

    @Test
    void actualEnemyDamageIsRewoundButDeathStillUsesTheExistingStateFlowWithoutAutoCasting() {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld();
        world.addPlayer("wizard", CharacterClass.WIZARD);
        world.addPlayer("friend", CharacterClass.WARRIOR);
        advance(world, 180);
        int savedHealth = player(world, "wizard").currentHealth();
        attackNextTick(world, 20);
        world.tick();
        world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
        assertTrue(player(world, "wizard").currentHealth() < savedHealth);
        assertTrue(world.castTimeReversal("wizard"));
        assertEquals(savedHealth, player(world, "wizard").currentHealth());

        advance(world, 450);
        assertEquals(0, player(world, "wizard").timeReversalReadyInSeconds());
        attackNextTick(world, 10000);
        world.tick();
        assertEquals(0, player(world, "wizard").currentHealth());
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player(world, "wizard").lifeStatus());
        assertEquals(1, player(world, "wizard").timeReversalSequence());
        assertFalse(world.castTimeReversal("wizard"));
    }

    @Test
    void unequippedSpellCannotBeActivatedEvenIfTheClientRequestsIt() {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld();
        world.addPlayer("wizard", CharacterClass.WIZARD);
        advance(world, 180);
        assertTrue(world.unequipItem("wizard", EquipmentSlot.ABILITY));
        assertFalse(world.castTimeReversal("wizard"));
        assertFalse(player(world, "wizard").timeReversalEquipped());
        assertEquals(0, player(world, "wizard").timeReversalSequence());
    }

    private static void attackNextTick(AuthoritativeGameWorld world, int damage) {
        var wizard = player(world, "wizard");
        AttackStrategy shot = new AttackStrategy() {
            @Override
            public AttackStrategy copy() {
                return this;
            }

            @Override
            public List<Projectile> attack(AttackContext context, ProjectileSpec spec,
                                           Supplier<ProjectileBuilder> builders) {
                return List.of(AttackStrategy.launch(context,
                        new ProjectileSpec("test-projectile", damage, 10000, 10, 1),
                        builders.get(), context.aimDirection()));
            }
        };
        world.spawn(new RegularEnemy("attacker", new Position(wizard.x() + 46, wizard.y()))
                .withAttackStrategy(shot));
    }

    private static PlayerSnapshot player(AuthoritativeGameWorld world, String id) {
        return world.snapshot().players().stream().filter(player -> player.id().equals(id)).findFirst().orElseThrow();
    }

    private static void advance(AuthoritativeGameWorld world, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
            world.tick();
            world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
        }
    }
}
