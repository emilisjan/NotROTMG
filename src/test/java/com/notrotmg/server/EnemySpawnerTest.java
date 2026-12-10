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
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class EnemySpawnerTest {
    private final EnemySpawner spawner = new EnemySpawner(new Random(42));
    private final ProjectileDefinitionFactory definitions = new ProjectileDefinitionFactory();
    private final WorldBounds bounds = new WorldBounds(GameRules.WORLD_WIDTH, GameRules.WORLD_HEIGHT);
    private final Player solo = new Player("p1", 0, new Position(944, 704), CharacterClass.WARRIOR);

    @Test
    void introducesRegularsAfterFourSecondsThenABossAndTwoEscortsTwelveSecondsLater() {
        assertTrue(tick(3.99, List.of()).isEmpty());
        List<Enemy> first = tick(0.01, List.of());
        assertEquals(2, first.size());
        assertTrue(first.stream().allMatch(enemy -> enemy.type() == EnemyType.REGULAR));
        assertTrue(tick(0, List.of()).isEmpty());
        assertTrue(tick(11.99, first).isEmpty());
        List<Enemy> bossWave = tick(0.01, first);
        assertEquals(3, bossWave.size(), "The first regular wave must not block the introduction of the boss");
        assertEquals(EnemyType.BOSS, bossWave.get(0).type());
        assertEquals(2, bossWave.stream().filter(enemy -> enemy.type() == EnemyType.REGULAR).count());
        assertTrue(bossWave.stream().allMatch(enemy -> enemy.id().startsWith("wave-2-")));
    }

    @Test
    void bossLifetimeDoesNotAdvanceTheNextBossCycleAndDefeatStartsFiveFreshStages() {
        for (int stage = 1; stage <= 2; stage++) {
            assertFalse(tick(12, List.of()).isEmpty());
        }
        Enemy boss = new BossEnemy("boss", new Position(100, 100));
        for (int stage = 0; stage < 10; stage++) {
            List<Enemy> wave = tick(12, List.of(boss));
            assertFalse(wave.isEmpty());
            assertTrue(wave.stream().allMatch(enemy -> enemy.type() == EnemyType.REGULAR));
        }

        spawner.bossDefeated();
        for (int stage = 1; stage <= 5; stage++) {
            List<Enemy> wave = tick(12, List.of());
            assertFalse(wave.isEmpty());
            assertEquals(stage == 5 ? EnemyType.BOSS : EnemyType.REGULAR, wave.get(0).type());
        }
    }

    @Test
    void defeatPreservesRegularSpawnCadenceAndResetsOnlyTheBossCycle() {
        spawner.bossDefeated();
        for (int stage = 1; stage <= 4; stage++) {
            assertEquals(EnemyType.REGULAR, tick(12, List.of()).get(0).type());
        }
        Enemy boss = new BossEnemy("boss", new Position(100, 100));
        assertTrue(tick(11.99, List.of(boss)).isEmpty());
        spawner.bossDefeated();
        List<Enemy> firstAfterDefeat = tick(0.01, List.of());
        assertEquals(2, firstAfterDefeat.size());
        assertTrue(firstAfterDefeat.stream().allMatch(enemy -> enemy.type() == EnemyType.REGULAR));
        for (int stage = 2; stage <= 5; stage++) {
            assertEquals(stage == 5 ? EnemyType.BOSS : EnemyType.REGULAR,
                    tick(12, List.of()).get(0).type());
        }
    }

    @Test
    void blockedGroupsNeverAccumulateOrAdvanceTheStageNumber() {
        List<Enemy> fullMap = existingRegulars(6);
        assertTrue(tick(120, fullMap).isEmpty());
        assertTrue(tick(0, List.of()).isEmpty());
        assertTrue(tick(3.99, List.of()).isEmpty());
        List<Enemy> wave = tick(0.01, List.of());
        assertEquals(2, wave.size());
        assertEquals("wave-1-0", wave.get(0).id());
    }

    @Test
    void bossStageWaitsForEnoughBudgetWithoutTurningIntoTheNextRegularStage() {
        spawner.bossDefeated();
        for (int stage = 1; stage <= 4; stage++) {
            assertEquals(EnemyType.REGULAR, tick(12, List.of()).get(0).type());
        }
        assertTrue(tick(12, existingRegulars(4)).isEmpty());
        assertTrue(tick(0, List.of()).isEmpty());
        List<Enemy> wave = tick(12, List.of());
        assertEquals(EnemyType.BOSS, wave.get(0).type());
        assertEquals("wave-5-0", wave.get(0).id());
    }

    @Test
    void losingATeammateImmediatelyReducesTheBudgetWithoutDeletingExistingEnemies() {
        spawner.bossDefeated();
        Player teammate = new Player("p2", 1, new Position(1004, 704), CharacterClass.WARRIOR);
        List<Player> players = List.of(solo, teammate);
        List<Enemy> existing = new ArrayList<>(existingRegulars(6));
        List<Enemy> wave = spawner.tick(12, players, existing, bounds, definitions);
        assertEquals(4, wave.size());
        existing.addAll(wave);
        teammate.takeDamage(10000);
        assertTrue(spawner.tick(12, players, existing, bounds, definitions).isEmpty());
        assertEquals(10, existing.size());
        assertTrue(spawner.tick(12, List.of(solo), existing, bounds, definitions).isEmpty());
        existing.clear();
        assertEquals(2, spawner.tick(12, List.of(solo), existing, bounds, definitions).size());
    }

    @Test
    void noLivingPlayersResetsTheTimerAndImpossiblePlacementDoesNotConsumeAStage() {
        assertTrue(tick(3, List.of()).isEmpty());
        assertTrue(spawner.tick(100, List.of(), List.of(), bounds, definitions).isEmpty());
        assertTrue(tick(1, List.of()).isEmpty());
        assertEquals(2, tick(3, List.of()).size());

        assertTrue(spawner.tick(12, List.of(solo), List.of(), new WorldBounds(100, 100), definitions).isEmpty());
        List<Enemy> wave = tick(12, List.of());
        assertEquals("wave-2-0", wave.get(0).id());
    }

    @Test
    void worldAddsWholeGroupsAndAutomaticWavesDoNotReplaceManualUndoHistory() {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld(new SnapshotMapper(), spawner);
        world.despawn("slime-1");
        world.despawn("boss-1");
        world.addPlayer("p1", CharacterClass.WARRIOR);
        world.setGodMode("p1", true);
        world.spawnEnemy(EnemyType.REGULAR, new Position(1000, 1100));
        advance(world, 12);
        assertEquals(2, world.snapshot().enemies().stream().filter(enemy -> enemy.id().startsWith("wave-")).count());
        assertTrue(world.undoLastCommand());
        assertEquals(2, world.snapshot().enemies().size());
        assertTrue(world.snapshot().enemies().stream().allMatch(enemy -> enemy.id().startsWith("wave-")));
    }

    @Test
    void aFreshWorldStartsEmptyAndShowsRegularsBeforeIntroducingAnyBoss() {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld(new SnapshotMapper(), spawner);
        assertTrue(world.snapshot().enemies().isEmpty());
        world.addPlayer("p1", CharacterClass.WARRIOR);
        world.setGodMode("p1", true);
        advance(world, 3);
        assertTrue(world.snapshot().enemies().isEmpty());
        advance(world, 1);
        assertEquals(2, world.snapshot().enemies().size());
        assertTrue(world.snapshot().enemies().stream().allMatch(enemy -> enemy.type() == EnemyType.REGULAR));
        advance(world, 11);
        assertTrue(world.snapshot().enemies().stream().noneMatch(enemy -> enemy.type() == EnemyType.BOSS));
        advance(world, 1);
        assertEquals(1, world.snapshot().enemies().stream().filter(enemy -> enemy.type() == EnemyType.BOSS).count());
        assertEquals(3, world.snapshot().enemies().stream().filter(enemy -> enemy.id().startsWith("wave-2-")).count());
    }

    @Test
    void bothFormationsSpawnOffscreenAndAwayFromPlayersAtTheCenterAndAllFourCorners() {
        List<Position> positions = List.of(new Position(944, 704), new Position(64, 64),
                new Position(1824, 64), new Position(64, 1344), new Position(1824, 1344));
        for (Position position : positions) {
            Player player = new Player("offscreen", 0, position, CharacterClass.WARRIOR);
            for (int seed = 0; seed < 30; seed++) {
                EnemySpawner scheduler = new EnemySpawner(new Random(seed));
                List<Enemy> regulars = scheduler.tick(4, List.of(player), List.of(), bounds, definitions);
                assertEquals(2, regulars.size(), "Regular wave at " + position + ", seed " + seed);
                assertOffscreenAndSafe(regulars, player);
                assertTrue(distance(regulars.get(0).center(), regulars.get(1).center()) > 300,
                        "Regulars must approach from separate places, rather than a single cluster");
                List<Enemy> bossWave = scheduler.tick(12, List.of(player), regulars, bounds, definitions);
                assertEquals(3, bossWave.size(), "Boss group at " + position + ", seed " + seed);
                assertOffscreenAndSafe(bossWave, player);
                for (int index = 1; index < bossWave.size(); index++) {
                    assertEquals(Math.hypot(index == 1 ? 110 : 90, 12),
                            distance(bossWave.get(0).center(), bossWave.get(index).center()), 1e-8);
                }
            }
        }
    }

    @Test
    void largerRegularWavesStayOutsideEveryPlayersViewAndRotateAcrossSuccessiveWaves() {
        List<Player> players = List.of(
                new Player("p1", 0, new Position(64, 64), CharacterClass.WARRIOR),
                new Player("p2", 1, new Position(1824, 64), CharacterClass.WARRIOR),
                new Player("p3", 2, new Position(64, 1344), CharacterClass.WARRIOR),
                new Player("p4", 3, new Position(1824, 1344), CharacterClass.WARRIOR));
        for (int count = 1; count <= 4; count++) {
            EnemySpawner scheduler = new EnemySpawner(new Random(42));
            for (int stage = 0; stage < 10; stage++) {
                scheduler.bossDefeated();
                List<Enemy> wave = scheduler.tick(12, players.subList(0, count), List.of(), bounds, definitions);
                assertEquals(2 * count, wave.size());
                for (Player player : players.subList(0, count)) {
                    assertOffscreenAndSafe(wave, player);
                }
            }
        }

        List<Enemy> first = tick(4, List.of());
        spawner.bossDefeated();
        List<Enemy> second = tick(12, List.of());
        assertNotEquals(first.get(0).position(), second.get(0).position(),
                "A new regular wave must not keep reusing the same approach directions");
    }

    @Test
    void worldRejectsASecondLivingBossOutsideTheAutomaticWaveSchedulerToo() {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld(new SnapshotMapper(), spawner);
        world.despawn("boss-1");
        BossEnemy first = new BossEnemy("first", new Position(1000, 1000));
        BossEnemy second = new BossEnemy("second", new Position(1200, 1000));
        assertTrue(world.spawn(first));
        assertFalse(world.spawn(second));
        assertEquals(1, world.snapshot().enemies().stream().filter(enemy -> enemy.type() == EnemyType.BOSS).count());
        first.takeDamage(10000);
        world.tick();
        assertTrue(world.spawn(second));
    }

    @Test
    void worldActuallyResetsTheBossCycleWhenCombatHealthReachesZero() {
        spawner.bossDefeated();
        AuthoritativeGameWorld world = new AuthoritativeGameWorld(new SnapshotMapper(), spawner);
        world.despawn("slime-1");
        world.despawn("boss-1");
        world.addPlayer("p1", CharacterClass.WARRIOR);
        world.setGodMode("p1", true);
        for (int stage = 0; stage < 4; stage++) {
            advance(world, stage == 0 ? 4 : 12);
            assertEquals(2, world.snapshot().enemies().size());
            world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
        }
        BossEnemy boss = new BossEnemy("test-boss", new Position(1200, 1000));
        world.spawn(boss);
        for (int tick = 0; tick < 12 * GameRules.TICKS_PER_SECOND - 1; tick++) {
            world.tick();
        }
        boss.takeDamage(10000);
        world.tick();
        assertEquals(2, world.snapshot().enemies().size(), "An already due regular wave must not be delayed");
        assertTrue(world.snapshot().enemies().stream().allMatch(enemy -> enemy.type() == EnemyType.REGULAR),
                "A boss defeat must restart the boss cycle before choosing an already due wave");
        world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
        for (int stage = 2; stage <= 5; stage++) {
            advance(world, 12);
            assertFalse(world.snapshot().enemies().isEmpty());
            assertEquals(stage == 5 ? EnemyType.BOSS : EnemyType.REGULAR,
                    world.snapshot().enemies().get(0).type());
            world.snapshot().enemies().forEach(enemy -> world.despawn(enemy.id()));
        }
    }

    private List<Enemy> tick(double seconds, List<Enemy> enemies) {
        return spawner.tick(seconds, List.of(solo), enemies, bounds, definitions);
    }

    private void assertOffscreenAndSafe(List<Enemy> wave, Player player) {
        assertTrue(isOffscreen(wave, player), "No part of a newly spawned enemy may overlap a player's viewport");
        for (Enemy enemy : wave) {
            assertTrue(distance(player.center(), enemy.center()) >= EnemyWaveSpawner.MIN_PLAYER_DISTANCE);
            assertTrue(enemy.position().x() >= 0 && enemy.position().y() >= 0);
            assertTrue(enemy.position().x() + enemy.size() <= bounds.width());
            assertTrue(enemy.position().y() + enemy.size() <= bounds.height());
        }
    }

    private boolean isOffscreen(List<Enemy> wave, Player player) {
        double cameraX = Math.max(0, Math.min(bounds.width() - GameRules.VIEWPORT_WIDTH,
                player.center().x() - GameRules.VIEWPORT_WIDTH / 2.0));
        double cameraY = Math.max(0, Math.min(bounds.height() - GameRules.VIEWPORT_HEIGHT,
                player.center().y() - GameRules.VIEWPORT_HEIGHT / 2.0));
        return wave.stream().allMatch(enemy -> enemy.position().x() >= cameraX + GameRules.VIEWPORT_WIDTH
                || enemy.position().y() >= cameraY + GameRules.VIEWPORT_HEIGHT
                || enemy.position().x() + enemy.size() <= cameraX
                || enemy.position().y() + enemy.size() <= cameraY);
    }

    private static double distance(Position first, Position second) {
        return Math.hypot(first.x() - second.x(), first.y() - second.y());
    }

    private static List<Enemy> existingRegulars(int count) {
        List<Enemy> enemies = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            enemies.add(new RegularEnemy("existing-" + i, new Position(1400 + 40 * i, 100)));
        }
        return enemies;
    }

    private static void advance(AuthoritativeGameWorld world, int seconds) {
        for (int tick = 0; tick < seconds * GameRules.TICKS_PER_SECOND; tick++) {
            world.tick();
        }
    }
}
