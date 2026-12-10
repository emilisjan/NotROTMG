package com.notrotmg.domain;

import com.notrotmg.domain.item.Equipment;
import com.notrotmg.domain.item.EquipmentSlot;
import com.notrotmg.domain.item.Inventory;
import com.notrotmg.domain.item.Item;
import com.notrotmg.domain.item.Spell;
import com.notrotmg.domain.item.Weapon;
import com.notrotmg.domain.projectile.AttackContext;
import com.notrotmg.domain.projectile.Projectile;
import com.notrotmg.domain.projectile.ProjectileSide;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class Player extends Entity implements Movable {
    private final int spawnSlot;
    private final CharacterClass characterClass;
    private final Inventory inventory = new Inventory();
    private PlayerState state;
    private final TimeReversal timeReversal;
    private Vector2 movementDirection = Vector2.ZERO;
    private Position attackTarget;
    private boolean firing;
    private boolean godMode;
    private double remainingAttackCooldown;
    private int level = 1;
    private long experience;
    private long lifeGeneration;

    public Player(String id, int spawnSlot, Position position, CharacterClass characterClass) {
        super(id, position, GameRules.PLAYER_SIZE, characterClass.baseStats());
        this.spawnSlot = spawnSlot;
        this.characterClass = Objects.requireNonNull(characterClass);
        this.state = new AliveState(this);
        this.timeReversal = characterClass == CharacterClass.WIZARD ? new TimeReversal(this) : null;
    }

    public void movementDirection(Vector2 direction) {
        movementDirection = Objects.requireNonNull(direction).normalized();
    }

    public void attackInput(Position target, boolean firing) {
        attackTarget = Objects.requireNonNull(target);
        this.firing = firing;
    }

    public List<Projectile> updateAttack(double deltaSeconds) {
        validateDelta(deltaSeconds);
        return state.attack(deltaSeconds);
    }

    List<Projectile> attackAlive(double deltaSeconds) {
        remainingAttackCooldown = Math.max(0, remainingAttackCooldown - deltaSeconds);
        if (!firing || attackTarget == null || remainingAttackCooldown > 0) {
            return List.of();
        }

        Optional<Weapon> equippedWeapon = inventory.equippedWeapon();
        if (equippedWeapon.isEmpty()) {
            return List.of();
        }

        Position origin = center();
        Vector2 aimDirection = new Vector2(
                attackTarget.x() - origin.x(),
                attackTarget.y() - origin.y()
        );
        if (aimDirection.equals(Vector2.ZERO)) {
            return List.of();
        }

        Weapon weapon = equippedWeapon.orElseThrow();
        remainingAttackCooldown = weapon.attackCooldownSeconds();
        return weapon.attack(new AttackContext(id(), ProjectileSide.PLAYER, origin, aimDirection));
    }

    @Override
    public void move(double deltaSeconds, WorldBounds bounds) {
        validateDelta(deltaSeconds);
        state.move(deltaSeconds, Objects.requireNonNull(bounds));
    }

    void moveAlive(double deltaSeconds, WorldBounds bounds) {
        double distance = stats().speed() * deltaSeconds;
        position(bounds.clamp(position().translated(movementDirection, distance), size()));
    }

    @Override
    public void takeDamage(double damage) {
        if (!Double.isFinite(damage) || damage < 0) {
            throw new IllegalArgumentException("Damage must be finite and non-negative");
        }
        state.takeDamage(damage);
    }

    void applyDamage(double damage) {
        super.takeDamage(damage);
    }

    public boolean godMode() {
        return godMode;
    }

    /** Debug protection only: toggling it does not restore health or change life state. */
    public void godMode(boolean enabled) {
        godMode = enabled;
    }

    public void updateLife(double deltaSeconds, boolean hasLivingTeammate) {
        validateDelta(deltaSeconds);
        state.updateLife(deltaSeconds, hasLivingTeammate);
    }

    public void changeState(PlayerState next) {
        Objects.requireNonNull(next);
        if (next.player != this) {
            throw new IllegalArgumentException("State belongs to a different player");
        }
        this.state = next;
    }

    public PlayerLifeStatus lifeStatus() {
        return state.status();
    }

    public double respawnSecondsRemaining() {
        return state.respawnSecondsRemaining();
    }

    public double protectionSecondsRemaining() {
        return state.protectionSecondsRemaining();
    }

    void stopActions() {
        movementDirection = Vector2.ZERO;
        attackTarget = null;
        firing = false;
    }

    void restoreForRespawn() {
        lifeGeneration++;
        restoreFullHealth();
        remainingAttackCooldown = 0;
        stopActions();
    }

    public void updateTimeReversal(double deltaSeconds) {
        validateDelta(deltaSeconds);
        if (timeReversal != null) {
            timeReversal.update(deltaSeconds);
        }
    }

    public boolean castTimeReversal() {
        return timeReversal != null && timeReversal.cast();
    }

    public boolean timeReversalEquipped() {
        return characterClass == CharacterClass.WIZARD && inventory.equippedAbility()
                .map(spell -> spell.effect() == Spell.Effect.TIME_REVERSAL).orElse(false);
    }

    public double timeReversalReadyInSeconds() {
        return timeReversal == null ? 0 : timeReversal.readyInSeconds();
    }

    public long timeReversalSequence() {
        return timeReversal == null ? 0 : timeReversal.castSequence();
    }

    /** The originator alone captures its private combat state. */
    public Memento createMemento() {
        if (!isAlive() || lifeStatus() != PlayerLifeStatus.ALIVE) {
            throw new IllegalStateException("Only a normally living player can be saved");
        }
        return new Memento(this, position(), currentHealth(), remainingAttackCooldown, lifeGeneration);
    }

    /** Immutable, opaque backup following Refactoring.Guru's linked-memento pseudocode. */
    public static final class Memento {
        private final Player player;
        private final Position position;
        private final int health;
        private final double attackCooldown;
        private final long lifeGeneration;

        private Memento(Player player, Position position, int health, double attackCooldown,
                        long lifeGeneration) {
            this.player = player;
            this.position = position;
            this.health = health;
            this.attackCooldown = attackCooldown;
            this.lifeGeneration = lifeGeneration;
        }

        public boolean restore() {
            // Rewind is an active spell, never a resurrection or a way to restore an old life.
            if (!player.isAlive() || player.lifeStatus() != PlayerLifeStatus.ALIVE
                    || player.lifeGeneration != lifeGeneration) {
                return false;
            }
            player.position(position);
            player.restoreHealth(health);
            player.remainingAttackCooldown = attackCooldown;
            return true;
        }
    }

    private static void validateDelta(double deltaSeconds) {
        if (!Double.isFinite(deltaSeconds) || deltaSeconds < 0) {
            throw new IllegalArgumentException("Delta time must be finite and non-negative");
        }
    }

    public int spawnSlot() {
        return spawnSlot;
    }

    public CharacterClass characterClass() {
        return characterClass;
    }

    public boolean canEquip(Equipment equipment) {
        Objects.requireNonNull(equipment);
        return characterClass.canEquip(equipment.type());
    }

    public Inventory inventory() {
        return inventory;
    }

    public void addItem(Item item) {
        if (!inventory.store(item)) {
            throw new IllegalStateException("Player inventory is full");
        }
    }

    public Optional<Equipment> equipFromInventorySlot(int inventorySlot) {
        Item item = inventory.itemInSlot(inventorySlot)
                .orElseThrow(() -> new IllegalStateException("Cannot equip an empty inventory slot"));
        if (!(item instanceof Equipment equipment)) {
            throw new IllegalArgumentException("The selected item is not equipment");
        }
        if (!canEquip(equipment)) {
            throw new IllegalArgumentException(
                    characterClass + " cannot equip " + equipment.type()
            );
        }
        return inventory.equipFromSlot(inventorySlot);
    }

    public boolean unequip(EquipmentSlot equipmentSlot) {
        return inventory.unequip(Objects.requireNonNull(equipmentSlot));
    }

    public boolean dropFromInventorySlot(int inventorySlot) {
        return inventory.takeFromSlot(inventorySlot).isPresent();
    }

    public int level() {
        return level;
    }

    public long experience() {
        return experience;
    }
}
