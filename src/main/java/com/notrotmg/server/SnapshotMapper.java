package com.notrotmg.server;

import com.notrotmg.domain.GameRules;
import com.notrotmg.domain.Player;
import com.notrotmg.domain.enemy.Enemy;
import com.notrotmg.domain.item.Equipment;
import com.notrotmg.domain.item.EquipmentSlot;
import com.notrotmg.domain.item.Inventory;
import com.notrotmg.domain.item.Item;
import com.notrotmg.domain.item.ItemSlot;
import com.notrotmg.domain.projectile.Projectile;
import com.notrotmg.protocol.servertoclient.EnemySnapshot;
import com.notrotmg.protocol.servertoclient.GameSnapshot;
import com.notrotmg.protocol.servertoclient.InventorySlotSnapshot;
import com.notrotmg.protocol.servertoclient.InventorySnapshot;
import com.notrotmg.protocol.servertoclient.ItemSnapshot;
import com.notrotmg.protocol.servertoclient.PlayerSnapshot;
import com.notrotmg.protocol.servertoclient.ProjectileSnapshot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Converts authoritative domain objects into immutable network messages. */
public final class SnapshotMapper {
    public GameSnapshot gameSnapshot(
            Collection<Player> players,
            Collection<Enemy> enemies,
            Collection<Projectile> projectiles
    ) {
        List<PlayerSnapshot> playerSnapshots = players.stream()
                .map(this::playerSnapshot)
                .toList();
        List<EnemySnapshot> enemySnapshots = enemies.stream()
                .map(this::enemySnapshot)
                .toList();
        List<ProjectileSnapshot> projectileSnapshots = projectiles.stream()
                .map(this::projectileSnapshot)
                .toList();
        return new GameSnapshot(
                GameRules.WORLD_WIDTH,
                GameRules.WORLD_HEIGHT,
                playerSnapshots,
                enemySnapshots,
                projectileSnapshots,
                null
        );
    }

    public InventorySnapshot inventorySnapshot(Inventory inventory) {
        List<InventorySlotSnapshot> inventorySlots = new ArrayList<>();
        List<ItemSlot> slots = inventory.itemSlots();
        for (int index = 0; index < slots.size(); index++) {
            ItemSnapshot item = slots.get(index).item()
                    .map(this::itemSnapshot)
                    .orElse(null);
            inventorySlots.add(new InventorySlotSnapshot(index, item));
        }

        Map<EquipmentSlot, ItemSnapshot> equippedItems = new EnumMap<>(EquipmentSlot.class);
        for (Map.Entry<EquipmentSlot, Equipment> entry : inventory.equippedItems().entrySet()) {
            equippedItems.put(entry.getKey(), itemSnapshot(entry.getValue()));
        }
        return new InventorySnapshot(inventorySlots, equippedItems);
    }

    private PlayerSnapshot playerSnapshot(Player player) {
        return new PlayerSnapshot(
                player.id(),
                (int) Math.round(player.position().x()),
                (int) Math.round(player.position().y()),
                (int) Math.round(player.size()),
                player.level(),
                player.currentHealth(),
                player.stats().maxHealth(),
                player.characterClass(),
                player.lifeStatus(),
                player.respawnSecondsRemaining(),
                player.protectionSecondsRemaining(),
                player.godMode(),
                player.timeReversalEquipped(),
                player.timeReversalReadyInSeconds(),
                player.timeReversalSequence()
        );
    }

    private EnemySnapshot enemySnapshot(Enemy enemy) {
        return new EnemySnapshot(
                enemy.id(),
                enemy.type(),
                (int) Math.round(enemy.position().x()),
                (int) Math.round(enemy.position().y()),
                (int) Math.round(enemy.size()),
                enemy.currentHealth(),
                enemy.stats().maxHealth(),
                enemy.accessories()
        );
    }

    private ProjectileSnapshot projectileSnapshot(Projectile projectile) {
        return new ProjectileSnapshot(
                projectile.id(),
                projectile.spriteId(),
                projectile.position().x(),
                projectile.position().y(),
                projectile.trajectory().x(),
                projectile.trajectory().y(),
                projectile.length()
        );
    }

    private ItemSnapshot itemSnapshot(Item item) {
        EquipmentSlot equipmentSlot = item instanceof Equipment equipment
                ? equipment.slot()
                : null;
        return new ItemSnapshot(item.name(), item.type(), equipmentSlot);
    }
}
