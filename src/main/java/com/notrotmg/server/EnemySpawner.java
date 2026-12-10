package com.notrotmg.server;

import com.notrotmg.domain.GameRules;
import com.notrotmg.domain.Player;
import com.notrotmg.domain.Position;
import com.notrotmg.domain.WorldBounds;
import com.notrotmg.domain.enemy.Enemy;
import com.notrotmg.domain.enemy.EnemyFactory;
import com.notrotmg.domain.enemy.EnemyType;
import com.notrotmg.domain.projectile.ProjectileDefinitionFactory;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.random.RandomGenerator;

/** Schedules bounded groups; the fifth stage after a boss defeat is another boss wave. */
final class EnemySpawner {
    private static final double INITIAL_DELAY_SECONDS = 4;
    private static final double INTERVAL_SECONDS = 12;
    private static final int BOSS_WAVE_INTERVAL = 5;
    private static final double SCREEN_PADDING = 32;
    private static final int POSITION_ATTEMPTS = 64;

    private final RandomGenerator random;
    private final EnemyWaveSpawner regularWaves = new RegularWaveSpawner();
    private final EnemyWaveSpawner bossWaves = new BossWaveSpawner();
    private double elapsedSeconds;
    private long waveNumber;
    // Introduce both formations early; subsequent bosses need five fresh stages after defeat.
    private int regularWavesUntilBoss = 1;

    EnemySpawner() {
        this(new Random());
    }

    EnemySpawner(RandomGenerator random) {
        this.random = Objects.requireNonNull(random);
    }

    List<Enemy> tick(
            double deltaSeconds,
            Collection<Player> players,
            Collection<Enemy> enemies,
            WorldBounds bounds,
            ProjectileDefinitionFactory definitions
    ) {
        if (!Double.isFinite(deltaSeconds) || deltaSeconds < 0) {
            throw new IllegalArgumentException("Delta time must be finite and non-negative");
        }
        List<Player> livingPlayers = players.stream().filter(Player::isAlive).toList();
        if (livingPlayers.isEmpty()) {
            elapsedSeconds = 0;
            return List.of();
        }

        double interval = waveNumber == 0 ? INITIAL_DELAY_SECONDS : INTERVAL_SECONDS;
        elapsedSeconds = Math.min(interval, elapsedSeconds + deltaSeconds);
        if (elapsedSeconds + 1e-9 < interval) {
            return List.of();
        }
        // A blocked attempt never builds up a backlog of waves.
        elapsedSeconds = 0;

        boolean bossAlive = enemies.stream().anyMatch(enemy -> enemy.isAlive() && enemy.type() == EnemyType.BOSS);
        boolean bossWave = !bossAlive && regularWavesUntilBoss == 0;
        long nextWave = waveNumber + 1;
        EnemyWaveSpawner spawner = bossWave ? bossWaves : regularWaves;

        for (int attempt = 0; attempt < POSITION_ATTEMPTS; attempt++) {
            Player anchor = livingPlayers.get(random.nextInt(livingPlayers.size()));
            Position center = bossWave ? bossWaveCenter(anchor, bounds) : anchor.center();
            if (center == null) {
                continue;
            }
            double rotation = bossWave ? bossEntryDirection(center, anchor, bounds)
                    : random.nextDouble(0, Math.PI * 2);
            List<Enemy> wave = spawner.createWave(definitions, center, rotation, nextWave,
                    livingPlayers, enemies, bounds);
            if (!wave.isEmpty()) {
                waveNumber = nextWave;
                if (bossWave) {
                    regularWavesUntilBoss = BOSS_WAVE_INTERVAL - 1;
                } else if (!bossAlive) {
                    regularWavesUntilBoss--;
                }
                return wave;
            }
        }
        return List.of();
    }

    void bossDefeated() {
        regularWavesUntilBoss = BOSS_WAVE_INTERVAL - 1;
    }

    private Position bossWaveCenter(Player anchor, WorldBounds bounds) {
        // Match the client's clamped camera, including players near the world edges.
        double width = Math.min(GameRules.VIEWPORT_WIDTH, bounds.width());
        double height = Math.min(GameRules.VIEWPORT_HEIGHT, bounds.height());
        double cameraX = Math.max(0, Math.min(bounds.width() - width, anchor.center().x() - width / 2));
        double cameraY = Math.max(0, Math.min(bounds.height() - height, anchor.center().y() - height / 2));
        double halfBoss = EnemyFactory.sizeOf(EnemyType.BOSS) / 2;
        double entryMargin = halfBoss + SCREEN_PADDING;
        double lateralMargin = BossWaveSpawner.ESCORT_SPREAD + halfBoss + SCREEN_PADDING;
        if (bounds.width() <= 2 * lateralMargin || bounds.height() <= 2 * lateralMargin) {
            return null;
        }

        // Spawn just past one edge so faster minions cannot build up a long lead offscreen.
        int side = random.nextInt(4);
        double x;
        double y;
        if (side < 2) {
            x = side == 0 ? cameraX - entryMargin : cameraX + width + entryMargin;
            if (x < entryMargin || x > bounds.width() - entryMargin) {
                return null;
            }
            double minY = cameraY + lateralMargin;
            double maxY = cameraY + height - lateralMargin;
            if (minY >= maxY) {
                return null;
            }
            y = random.nextDouble(minY, maxY);
        } else {
            y = side == 2 ? cameraY - entryMargin : cameraY + height + entryMargin;
            if (y < entryMargin || y > bounds.height() - entryMargin) {
                return null;
            }
            double minX = cameraX + lateralMargin;
            double maxX = cameraX + width - lateralMargin;
            if (minX >= maxX) {
                return null;
            }
            x = random.nextDouble(minX, maxX);
        }
        return new Position(x, y);
    }

    private static double bossEntryDirection(Position center, Player anchor, WorldBounds bounds) {
        double cameraX = Math.max(0, Math.min(bounds.width() - GameRules.VIEWPORT_WIDTH,
                anchor.center().x() - GameRules.VIEWPORT_WIDTH / 2.0));
        return center.x() < cameraX || center.x() > cameraX + GameRules.VIEWPORT_WIDTH ? 0 : Math.PI / 2;
    }
}
