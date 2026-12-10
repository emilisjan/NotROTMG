package com.notrotmg.server;

import com.notrotmg.domain.CharacterClass;
import com.notrotmg.domain.GameRules;
import com.notrotmg.protocol.servertoclient.EnemySnapshot;
import com.notrotmg.protocol.servertoclient.GameSnapshot;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class WaveMovementTest {
    @Test
    void firstRegularsActuallyEnterFromDifferentScreenEdges() {
        for (int seed = 0; seed < 10; seed++) {
            AuthoritativeGameWorld world = world(seed);
            advance(world, 4);
            Map<String, Integer> entryEdges = new HashMap<>();
            GameSnapshot previous = world.snapshot();
            for (int tick = 0; tick < 3 * GameRules.TICKS_PER_SECOND; tick++) {
                GameSnapshot current = world.tick();
                for (EnemySnapshot enemy : current.enemies()) {
                    if (visibleCenter(enemy) && !entryEdges.containsKey(enemy.id())) {
                        EnemySnapshot before = previous.enemies().stream()
                                .filter(candidate -> candidate.id().equals(enemy.id())).findFirst().orElseThrow();
                        double x = before.x() + before.size() / 2.0;
                        double y = before.y() + before.size() / 2.0;
                        int edge = x <= 0 ? 0 : x >= GameRules.VIEWPORT_WIDTH ? 1
                                : y <= 0 ? 2 : 3;
                        entryEdges.put(enemy.id(), edge);
                    }
                }
                previous = current;
            }
            assertEquals(2, entryEdges.size(), "Both regulars must enter within three seconds, seed " + seed);
            assertNotEquals(entryEdges.get("wave-1-0"), entryEdges.get("wave-1-1"),
                    "The player must see different entry edges, seed " + seed);
        }
    }

    @Test
    void bossAndBothMinionsEnterTogetherThenMoveIndependentlyWithoutOverlapping() {
        for (int seed = 0; seed < 10; seed++) {
            AuthoritativeGameWorld world = world(seed);
            advance(world, 16);
            Map<String, Integer> entryTicks = new HashMap<>();
            boolean spacingChanged = false;
            List<EnemySnapshot> initialGroup = world.snapshot().enemies().stream()
                    .filter(enemy -> enemy.id().startsWith("wave-2-")).toList();
            for (int tick = 0; tick < 10 * GameRules.TICKS_PER_SECOND; tick++) {
                GameSnapshot snapshot = world.tick();
                List<EnemySnapshot> group = snapshot.enemies().stream()
                        .filter(enemy -> enemy.id().startsWith("wave-2-")).toList();
                assertEquals(3, group.size());
                EnemySnapshot boss = group.get(0);
                for (EnemySnapshot enemy : group) {
                    if (visibleCenter(enemy)) {
                        entryTicks.putIfAbsent(enemy.id(), tick);
                    }
                    if (enemy != boss) {
                        EnemySnapshot initial = initialGroup.stream()
                                .filter(candidate -> candidate.id().equals(enemy.id())).findFirst().orElseThrow();
                        spacingChanged |= Math.abs(distance(boss, enemy) - distance(initialGroup.get(0), initial)) > 10;
                    }
                }
                assertSeparated(snapshot.enemies(), "seed " + seed + ", tick " + tick);
            }
            assertEquals(3, entryTicks.size(), "The boss must arrive with both escorts");
            assertTrue(spacingChanged, "The three enemies must move independently, rather than as one unit");
            int first = entryTicks.values().stream().mapToInt(Integer::intValue).min().orElseThrow();
            int last = entryTicks.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
            assertTrue(last - first <= GameRules.TICKS_PER_SECOND / 2,
                    "The boss group must enter together, rather than one enemy several seconds ahead");
        }
    }

    private static AuthoritativeGameWorld world(int seed) {
        AuthoritativeGameWorld world = new AuthoritativeGameWorld(new SnapshotMapper(), new EnemySpawner(new Random(seed)));
        world.addPlayer("p1", CharacterClass.WARRIOR);
        world.setGodMode("p1", true);
        return world;
    }

    private static void advance(AuthoritativeGameWorld world, int seconds) {
        for (int tick = 0; tick < seconds * GameRules.TICKS_PER_SECOND; tick++) {
            world.tick();
        }
    }

    private static boolean visibleCenter(EnemySnapshot enemy) {
        double x = enemy.x() + enemy.size() / 2.0;
        double y = enemy.y() + enemy.size() / 2.0;
        return x > 0 && y > 0 && x < GameRules.VIEWPORT_WIDTH && y < GameRules.VIEWPORT_HEIGHT;
    }

    private static double distance(EnemySnapshot first, EnemySnapshot second) {
        return Math.hypot(first.x() + first.size() / 2.0 - second.x() - second.size() / 2.0,
                first.y() + first.size() / 2.0 - second.y() - second.size() / 2.0);
    }

    private static void assertSeparated(List<EnemySnapshot> enemies, String context) {
        for (int first = 0; first < enemies.size(); first++) {
            for (int second = first + 1; second < enemies.size(); second++) {
                EnemySnapshot a = enemies.get(first);
                EnemySnapshot b = enemies.get(second);
                boolean overlap = a.x() < b.x() + b.size() && a.x() + a.size() > b.x()
                        && a.y() < b.y() + b.size() && a.y() + a.size() > b.y();
                assertFalse(overlap, a.id() + " overlaps " + b.id() + ", " + context);
            }
        }
    }
}
