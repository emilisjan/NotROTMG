package com.notrotmg.domain.item;

public final class Spell extends Equipment {
    public enum Effect {
        NONE,
        TIME_REVERSAL
    }

    private final int power;
    private final int manaCost;
    private final Effect effect;

    public Spell(String name, int power, int manaCost) {
        this(name, power, manaCost, Effect.NONE);
    }

    public Spell(String name, int power, int manaCost, Effect effect) {
        super(name, ItemType.SPELL, EquipmentSlot.ABILITY);
        if (power < 0 || manaCost < 0) {
            throw new IllegalArgumentException("Spell power and mana cost cannot be negative");
        }
        this.power = power;
        this.manaCost = manaCost;
        this.effect = java.util.Objects.requireNonNull(effect);
    }

    public int power() {
        return power;
    }

    public int manaCost() {
        return manaCost;
    }

    public Effect effect() {
        return effect;
    }
}
