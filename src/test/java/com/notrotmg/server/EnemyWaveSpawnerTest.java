package com.notrotmg.server;

import com.notrotmg.domain.CharacterClass;
import com.notrotmg.domain.GameRules;
import com.notrotmg.domain.Player;
import com.notrotmg.domain.Position;
import com.notrotmg.domain.WorldBounds;
import com.notrotmg.domain.enemy.BossEnemy;
import com.notrotmg.domain.enemy.Enemy;
import com.notrotmg.domain.enemy.EnemyType;
import com.notrotmg.domain.enemy.RegularEnemy;
import com.notrotmg.domain.projectile.ProjectileDefinitionFactory;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EnemyWaveSpawnerTest {
    private final ProjectileDefinitionFactory definitions = new ProjectileDefinitionFactory();
    private final WorldBounds bounds = new WorldBounds(GameRules.WORLD_WIDTH, GameRules.WORLD_HEIGHT);
    private final Position center = new Position(960, 720);

    @Test
    void regularWaveScalesFromTwoToEightEnemiesAndUsesSeparateEntryPositions() {
        for (int count = 1; count <= 4; count++) {
            List<Enemy> wave = new RegularWaveSpawner().createWave(definitions, center, 0, count,
                    players(count), List.of(), bounds);
            assertEquals(2 * count, wave.size());
            assertTrue(wave.stream().allMatch(enemy -> enemy.type() == EnemyType.REGULAR));
            assertEquals(wave.size(), new HashSet<>(wave.stream().map(Enemy::id).toList()).size());
            assertSeparated(wave);
            if (count == 1) {
                assertTrue(distance(wave.get(0).center(), wave.get(1).center()) > 600);
            }
        }
    }

    @Test
    void bossIsCenteredWithExactlyTwoSeparatedEscortsForAnyPlayerCount() {
        for (int count = 1; count <= 4; count++) {
            List<Enemy> wave = new BossWaveSpawner().createWave(definitions, center, 0, count,
                    players(count), List.of(), bounds);
            assertEquals(3, wave.size());
            assertEquals(EnemyType.BOSS, wave.get(0).type());
            assertEquals(center, wave.get(0).center());
            assertSeparated(wave);
            for (int index = 1; index < wave.size(); index++) {
                Enemy escort = wave.get(index);
                assertEquals(EnemyType.REGULAR, escort.type());
                assertEquals(Math.hypot(index == 1 ? 110 : 90, 12), distance(center, escort.center()), 1e-8);
            }
        }
    }

    @Test
    void deadTeammatesNeitherIncreaseTheWaveNorBlockTheirFormerPosition() {
        List<Player> players = new ArrayList<>(players(1));
        Player dead = new Player("dead", 1, new Position(944, 704), CharacterClass.WARRIOR);
        dead.takeDamage(10000);
        players.add(dead);
        assertEquals(2, new RegularWaveSpawner().createWave(definitions, center, 0, 1,
                players, List.of(), bounds).size());
        assertTrue(new RegularWaveSpawner().createWave(definitions, center, 0, 2,
                List.of(dead), List.of(), bounds).isEmpty());
    }

    @Test
    void fullGroupsMustFitTheBudgetAndABossUsesMoreThanOneSlot() {
        List<Enemy> existing = existingRegulars(5);
        EnemyWaveSpawner spawner = new RegularWaveSpawner();
        assertTrue(spawner.createWave(definitions, center, 0, 1, players(1), existing, bounds).isEmpty());
        assertEquals(4, spawner.createWave(definitions, center, 0, 1, players(2), existing, bounds).size());

        List<Enemy> withBoss = List.of(new BossEnemy("boss", new Position(1400, 100)),
                new RegularEnemy("escort-1", new Position(1500, 100)),
                new RegularEnemy("escort-2", new Position(1540, 100)),
                new RegularEnemy("escort-3", new Position(1580, 100)));
        assertTrue(spawner.createWave(definitions, center, 0, 2, players(1), withBoss, bounds).isEmpty());
        assertEquals(4, spawner.createWave(definitions, center, 0, 2, players(2), withBoss, bounds).size());
    }

    @Test
    void anotherBossIsRejectedEvenWhenThereIsEnoughPopulationBudget() {
        assertTrue(new BossWaveSpawner().createWave(definitions, center, 0, 1, players(4),
                List.of(new BossEnemy("existing", new Position(1400, 100))), bounds).isEmpty());
    }

    @Test
    void rejectsTheWholeFormationWithoutOffscreenSpaceNearAnyPlayerOrOnAnExistingEnemy() {
        for (EnemyWaveSpawner spawner : List.of(new RegularWaveSpawner(), new BossWaveSpawner())) {
            assertTrue(spawner.createWave(definitions, new Position(0, 0), 0, 1,
                    players(1), List.of(), new WorldBounds(100, 100)).isEmpty());
            List<Player> withNearbyTeammate = new ArrayList<>(players(1));
            withNearbyTeammate.add(new Player("nearby", 1, new Position(1124, 704), CharacterClass.WARRIOR));
            assertTrue(spawner.createWave(definitions, center, 0, 1,
                    withNearbyTeammate, List.of(), bounds).isEmpty());
        }
        Enemy blocker = new RegularEnemy("blocker", new Position(530, 634));
        assertTrue(new RegularWaveSpawner().createWave(definitions, center, 0, 1,
                players(1), List.of(blocker), bounds).isEmpty());
    }

    @Test
    void deadEnemiesDoNotConsumeBudgetOrPreventPlacementAndWaveIdsStayDistinct() {
        List<Enemy> corpses = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Enemy dead = new RegularEnemy("dead-" + i, new Position(530, 634));
            dead.takeDamage(10000);
            corpses.add(dead);
        }
        EnemyWaveSpawner spawner = new RegularWaveSpawner();
        List<Enemy> first = spawner.createWave(definitions, center, 0, 1, players(1), corpses, bounds);
        List<Enemy> second = spawner.createWave(definitions, center, 0, 2, players(1), corpses, bounds);
        assertEquals(2, first.size());
        assertEquals(2, second.size());
        HashSet<String> ids = new HashSet<>();
        first.forEach(enemy -> assertTrue(ids.add(enemy.id())));
        second.forEach(enemy -> assertTrue(ids.add(enemy.id())));
    }

    private static List<Player> players(int count) {
        List<Position> positions = List.of(new Position(64, 64), new Position(1824, 64),
                new Position(64, 1344), new Position(1824, 1344));
        List<Player> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            result.add(new Player("p" + i, i, positions.get(i), CharacterClass.WARRIOR));
        }
        return result;
    }

    private static List<Enemy> existingRegulars(int count) {
        List<Enemy> enemies = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            enemies.add(new RegularEnemy("existing-" + i, new Position(1400 + 40 * i, 100)));
        }
        return enemies;
    }

    private static double distance(Position first, Position second) {
        return Math.hypot(first.x() - second.x(), first.y() - second.y());
    }

    private static void assertSeparated(List<Enemy> enemies) {
        for (int i = 0; i < enemies.size(); i++) {
            for (int j = i + 1; j < enemies.size(); j++) {
                Enemy first = enemies.get(i);
                Enemy second = enemies.get(j);
                boolean overlap = first.position().x() < second.position().x() + second.size()
                        && first.position().x() + first.size() > second.position().x()
                        && first.position().y() < second.position().y() + second.size()
                        && first.position().y() + first.size() > second.position().y();
                assertFalse(overlap, "Formation bodies must not overlap");
            }
        }
    }
}
