package com.notrotmg.domain;

import com.notrotmg.domain.item.EquipmentSlot;
import com.notrotmg.domain.item.WizardItemFactory;
import com.notrotmg.domain.projectile.ProjectileDefinitionFactory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class TimeReversalTest {
    @Test
    void oneCastRestoresPositionAndActualHealthFromSixSecondsAgoRatherThanSpawnOrFullHealth() {
        Player player = wizard();
        Position savedPosition = null;
        int savedHealth = 0;
        for (int tick = 1; tick <= 240; tick++) {
            player.setPosition(new Position(100 + tick, 100));
            if (tick == 30) player.takeDamage(17);
            if (tick == 150) player.takeDamage(29);
            player.updateTimeReversal(GameRules.FIXED_DELTA_SECONDS);
            if (tick == 60) {
                savedPosition = player.position();
                savedHealth = player.currentHealth();
            }
        }

        assertTrue(player.currentHealth() < savedHealth);
        assertTrue(player.castTimeReversal());
        assertEquals(savedPosition, player.position());
        assertEquals(savedHealth, player.currentHealth());
        assertTrue(player.currentHealth() < player.stats().maxHealth());
        assertEquals(PlayerLifeStatus.ALIVE, player.lifeStatus());
        assertEquals(1, player.timeReversalSequence());
    }

    @Test
    void needsSixSecondsOfHistoryAndDoesNotRewindItsOwnCooldown() {
        Player player = wizard();
        advance(player, 179);
        assertFalse(player.castTimeReversal());
        advance(player, 1);
        assertTrue(player.castTimeReversal());
        assertEquals(TimeReversal.COOLDOWN_SECONDS, player.timeReversalReadyInSeconds(), 1e-8);
        assertFalse(player.castTimeReversal());

        advance(player, 180);
        assertEquals(9, player.timeReversalReadyInSeconds(), 1e-8);
        assertFalse(player.castTimeReversal());
        advance(player, 270);
        assertEquals(0, player.timeReversalReadyInSeconds());
        assertTrue(player.castTimeReversal());
        assertEquals(2, player.timeReversalSequence());
    }

    @Test
    void unequippingDisablesTheSpellAndRequiresFreshHistoryWithoutResettingCooldown() {
        Player player = wizard();
        advance(player, 180);
        assertTrue(player.castTimeReversal());
        assertTrue(player.unequip(EquipmentSlot.ABILITY));
        advance(player, 30);
        assertFalse(player.castTimeReversal());
        player.equipFromInventorySlot(0);
        player.updateTimeReversal(0);
        assertEquals(14, player.timeReversalReadyInSeconds(), 1e-8);
        advance(player, 420);
        assertTrue(player.castTimeReversal());
    }

    @Test
    void lethalDamageNeverCastsAutomaticallyAndAnOldMementoCannotResurrectOrRestoreAnotherLife() {
        Player player = wizard();
        advance(player, 180);
        Player.Memento previousLife = player.createMemento();
        player.takeDamage(10000);
        assertEquals(0, player.currentHealth());
        assertEquals(0, player.timeReversalSequence());
        assertFalse(player.castTimeReversal());
        assertFalse(previousLife.restore());

        player.updateLife(0, true);
        player.updateTimeReversal(0);
        assertEquals(PlayerLifeStatus.WAITING_FOR_RESPAWN, player.lifeStatus());
        assertFalse(previousLife.restore());
        player.updateLife(30, true);
        player.updateLife(3, true);
        assertEquals(PlayerLifeStatus.ALIVE, player.lifeStatus());
        player.takeDamage(10);
        int health = player.currentHealth();
        assertFalse(previousLife.restore());
        assertEquals(health, player.currentHealth());
        assertFalse(player.castTimeReversal());
    }

    @Test
    void spellCannotBeUsedByAnotherCharacterClassEvenWithTheWizardItem() {
        Player archer = new Player("archer", 0, new Position(100, 100), CharacterClass.ARCHER);
        archer.addItem(new WizardItemFactory(new ProjectileDefinitionFactory()).createAbility());
        archer.equipFromInventorySlot(0);
        advance(archer, 300);
        assertFalse(archer.timeReversalEquipped());
        assertFalse(archer.castTimeReversal());
        assertEquals(0, archer.timeReversalSequence());
    }

    @Test
    void mementoRestoresTheSavedAttackCooldownWithoutReplayingOldAttackInput() {
        Player player = wizard();
        Position target = new Position(300, 100);
        player.attackInput(target, true);
        assertFalse(player.updateAttack(0).isEmpty());
        player.attackInput(target, false);
        player.updateAttack(0.2);
        Player.Memento memento = player.createMemento();
        player.updateAttack(1);
        assertTrue(memento.restore());
        assertTrue(player.updateAttack(0).isEmpty());
        player.attackInput(target, true);
        assertTrue(player.updateAttack(0.34).isEmpty());
        assertFalse(player.updateAttack(0.02).isEmpty());
    }

    @Test
    void caretakerCanOnlyRestoreAnOpaqueImmutableMementoAndCannotReadOrForgeItsState() {
        assertTrue(Modifier.isFinal(Player.Memento.class.getModifiers()));
        assertTrue(Arrays.stream(Player.Memento.class.getDeclaredFields()).allMatch(field ->
                Modifier.isPrivate(field.getModifiers()) && Modifier.isFinal(field.getModifiers())));
        assertTrue(Arrays.stream(Player.Memento.class.getDeclaredConstructors()).allMatch(constructor ->
                Modifier.isPrivate(constructor.getModifiers())));
        assertEquals(java.util.List.of("restore"), Arrays.stream(Player.Memento.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers())).map(method -> method.getName()).toList());
    }

    private static Player wizard() {
        Player player = new Player("wizard", 0, new Position(100, 100), CharacterClass.WIZARD);
        WizardItemFactory items = new WizardItemFactory(new ProjectileDefinitionFactory());
        player.addItem(items.createWeapon());
        player.addItem(items.createAbility());
        player.equipFromInventorySlot(0);
        player.equipFromInventorySlot(1);
        player.updateTimeReversal(0);
        return player;
    }

    private static void advance(Player player, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            player.updateTimeReversal(GameRules.FIXED_DELTA_SECONDS);
        }
    }
}
