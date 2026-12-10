package com.notrotmg.domain.item;

import com.notrotmg.domain.projectile.MagicProjectileBuilder;
import com.notrotmg.domain.projectile.ProjectileDefinitionFactory;
import com.notrotmg.domain.projectile.ProjectileSpec;
import com.notrotmg.domain.projectile.SpreadShotStrategy;

import java.util.Objects;

public final class WizardItemFactory implements CharacterItemFactory {
    private final ProjectileDefinitionFactory definitions;

    public WizardItemFactory(ProjectileDefinitionFactory definitions) {
        this.definitions = Objects.requireNonNull(definitions);
    }

    @Override
    public Weapon createWeapon() {
        return new Weapon(
                "Apprentice Staff",
                ItemType.STAFF,
                new ProjectileSpec("magic-bolt-projectile", 8, 380, 8, 1.4),
                new SpreadShotStrategy(3, 10),
                () -> new MagicProjectileBuilder("arcane", definitions),
                0.55
        );
    }

    @Override
    public Armor createArmor() {
        return new Armor("Wizard Robe", ItemType.ROBE, EquipmentSlot.ARMOR, 5);
    }

    @Override
    public Spell createAbility() {
        return new Spell("Time Reversal", 0, 0, Spell.Effect.TIME_REVERSAL);
    }

    @Override
    public Armor createRing() {
        return new Armor("Arcane Ring", ItemType.RING, EquipmentSlot.RING, 2);
    }
}
