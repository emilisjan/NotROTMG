package com.notrotmg.server;

import com.notrotmg.domain.GameRules;
import com.notrotmg.domain.Player;
import com.notrotmg.domain.Position;
import com.notrotmg.domain.Vector2;
import com.notrotmg.domain.WorldBounds;
import com.notrotmg.domain.enemy.Enemy;
import com.notrotmg.domain.enemy.EnemyFactory;
import com.notrotmg.domain.enemy.EnemyType;
import com.notrotmg.domain.projectile.ProjectileDefinitionFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Template Method for creating a complete enemy group. Subclasses choose its
 * composition and may override the default formation and the completion hook.
 * The scheduler chooses when and where to try; this class creates nothing unless
 * the entire formation fits the population budget and has safe positions.
 */
public abstract class EnemyWaveSpawner {
    static final double MIN_PLAYER_DISTANCE = 300;
    private static final double SCREEN_CLEARANCE = 96;
    private static final double ENEMY_GAP = 8;
    private static final int BOSS_PRESSURE = 2;
    private static final int BASE_PRESSURE_LIMIT = 2;
    private static final int PRESSURE_PER_PLAYER = 4;
    private static final int MAX_PRESSURE = 20;

    public final List<Enemy> createWave(
            ProjectileDefinitionFactory definitions,
            Position center,
            double rotationRadians,
            long waveNumber,
            Collection<Player> players,
            Collection<Enemy> existingEnemies,
            WorldBounds bounds
    ) {
        Objects.requireNonNull(definitions);
        Objects.requireNonNull(center);
        Objects.requireNonNull(players);
        Objects.requireNonNull(existingEnemies);
        Objects.requireNonNull(bounds);
        if (waveNumber <= 0 || !Double.isFinite(center.x()) || !Double.isFinite(center.y())
                || !Double.isFinite(rotationRadians)) {
            throw new IllegalArgumentException("Wave number must be positive and formation coordinates must be finite");
        }

        List<Player> livingPlayers = players.stream().filter(Player::isAlive).toList();
        if (livingPlayers.isEmpty()) {
            return List.of();
        }
        List<Enemy> livingEnemies = existingEnemies.stream().filter(Enemy::isAlive).toList();
        int count = getEnemyCount(livingPlayers.size());
        if (count <= 0) {
            throw new IllegalStateException("A wave must contain at least one enemy");
        }

        List<EnemyType> types = new ArrayList<>(count);
        int pressure = livingEnemies.stream().mapToInt(enemy -> pressureOf(enemy.type())).sum();
        long bosses = livingEnemies.stream().filter(enemy -> enemy.type() == EnemyType.BOSS).count();
        for (int index = 0; index < count; index++) {
            EnemyType type = Objects.requireNonNull(getEnemyType(index));
            types.add(type);
            pressure += pressureOf(type);
            if (type == EnemyType.BOSS) {
                bosses++;
            }
        }
        int pressureLimit = Math.min(MAX_PRESSURE,
                BASE_PRESSURE_LIMIT + PRESSURE_PER_PLAYER * livingPlayers.size());
        if (pressure > pressureLimit || bosses > 1) {
            return List.of();
        }

        // Positions returned by a formation step are enemy centers, not top-left corners.
        List<Position> positions = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            double size = EnemyFactory.sizeOf(types.get(index));
            Position enemyCenter = getSpawnPosition(center, index, count, rotationRadians, bounds);
            if (enemyCenter == null) {
                return List.of();
            }
            Position position = new Position(enemyCenter.x() - size / 2, enemyCenter.y() - size / 2);
            if (!isSafePosition(position, size, bounds, livingPlayers, livingEnemies)) {
                return List.of();
            }
            for (int previous = 0; previous < positions.size(); previous++) {
                if (overlaps(position, size, positions.get(previous), EnemyFactory.sizeOf(types.get(previous)))) {
                    return List.of();
                }
            }
            positions.add(position);
        }

        List<Enemy> enemies = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            enemies.add(EnemyFactory.create(types.get(index), "wave-" + waveNumber + "-" + index,
                    positions.get(index), definitions));
        }
        List<Enemy> wave = List.copyOf(enemies);
        afterWaveCreated(wave);
        return wave;
    }

    protected abstract int getEnemyCount(int livingPlayerCount);

    protected abstract EnemyType getEnemyType(int index);

    /** Default step: distribute enemies across distinct, available offscreen edges. */
    protected Position getSpawnPosition(Position center, int index, int count, double rotationRadians,
                                        WorldBounds bounds) {
        double cameraX = Math.max(0, Math.min(bounds.width() - GameRules.VIEWPORT_WIDTH,
                center.x() - GameRules.VIEWPORT_WIDTH / 2.0));
        double cameraY = Math.max(0, Math.min(bounds.height() - GameRules.VIEWPORT_HEIGHT,
                center.y() - GameRules.VIEWPORT_HEIGHT / 2.0));
        double right = cameraX + GameRules.VIEWPORT_WIDTH;
        double bottom = cameraY + GameRules.VIEWPORT_HEIGHT;
        double halfSize = EnemyFactory.sizeOf(EnemyType.REGULAR) / 2;
        List<SpawnEdge> edges = new ArrayList<>();
        double leftX = cameraX - SCREEN_CLEARANCE;
        double topY = cameraY - SCREEN_CLEARANCE;
        double rightX = right + SCREEN_CLEARANCE;
        double bottomY = bottom + SCREEN_CLEARANCE;
        if (leftX >= halfSize) {
            edges.add(new SpawnEdge(new Position(leftX, cameraY + SCREEN_CLEARANCE),
                    new Vector2(0, 1), GameRules.VIEWPORT_HEIGHT - 2 * SCREEN_CLEARANCE));
        }
        if (topY >= halfSize) {
            edges.add(new SpawnEdge(new Position(cameraX + SCREEN_CLEARANCE, topY),
                    new Vector2(1, 0), GameRules.VIEWPORT_WIDTH - 2 * SCREEN_CLEARANCE));
        }
        if (rightX + halfSize <= bounds.width()) {
            edges.add(new SpawnEdge(new Position(rightX, cameraY + SCREEN_CLEARANCE),
                    new Vector2(0, 1), GameRules.VIEWPORT_HEIGHT - 2 * SCREEN_CLEARANCE));
        }
        if (bottomY + halfSize <= bounds.height()) {
            edges.add(new SpawnEdge(new Position(cameraX + SCREEN_CLEARANCE, bottomY),
                    new Vector2(1, 0), GameRules.VIEWPORT_WIDTH - 2 * SCREEN_CLEARANCE));
        }
        if (edges.isEmpty()) {
            return null;
        }
        double phase = rotationRadians / (2 * Math.PI);
        phase -= Math.floor(phase);
        double selection = phase * edges.size();
        int firstEdge = (int) selection;
        int usedEdges = Math.min(count, edges.size());
        int edgeSlot = index % usedEdges;
        int edgeIndex = (firstEdge + edgeSlot * edges.size() / usedEdges) % edges.size();
        SpawnEdge edge = edges.get(edgeIndex);
        int lane = index / usedEdges;
        int lanes = (count - 1 - edgeSlot) / usedEdges + 1;
        double fraction = (lane + 0.2 + 0.25 * (selection - firstEdge)) / lanes;
        // Opposite entries use opposite halves of the edge, so they approach diagonally.
        if (edges.size() == 4 && (edge.direction().y() == 1 && edge.start().x() > center.x()
                || edge.direction().x() == 1 && edge.start().y() > center.y())) {
            fraction = 1 - fraction;
        }
        return edge.start().translated(edge.direction(), fraction * edge.length());
    }

    private record SpawnEdge(Position start, Vector2 direction, double length) { }

    /** Optional hook; creation does not require any additional action. */
    protected void afterWaveCreated(List<Enemy> enemies) {
    }

    private static int pressureOf(EnemyType type) {
        return type == EnemyType.BOSS ? BOSS_PRESSURE : 1;
    }

    private static boolean isSafePosition(Position position, double size, WorldBounds bounds,
                                          List<Player> players, List<Enemy> enemies) {
        if (!Double.isFinite(position.x()) || !Double.isFinite(position.y())
                || position.x() < 0 || position.y() < 0
                || position.x() + size > bounds.width() || position.y() + size > bounds.height()) {
            return false;
        }
        double centerX = position.x() + size / 2;
        double centerY = position.y() + size / 2;
        for (Player player : players) {
            double dx = centerX - player.center().x();
            double dy = centerY - player.center().y();
            if (dx * dx + dy * dy < MIN_PLAYER_DISTANCE * MIN_PLAYER_DISTANCE) {
                return false;
            }
            double cameraX = Math.max(0, Math.min(bounds.width() - GameRules.VIEWPORT_WIDTH,
                    player.center().x() - GameRules.VIEWPORT_WIDTH / 2.0));
            double cameraY = Math.max(0, Math.min(bounds.height() - GameRules.VIEWPORT_HEIGHT,
                    player.center().y() - GameRules.VIEWPORT_HEIGHT / 2.0));
            if (position.x() < cameraX + GameRules.VIEWPORT_WIDTH && position.x() + size > cameraX
                    && position.y() < cameraY + GameRules.VIEWPORT_HEIGHT && position.y() + size > cameraY) {
                return false;
            }
        }
        return enemies.stream().noneMatch(enemy -> overlaps(position, size, enemy.position(), enemy.size()));
    }

    private static boolean overlaps(Position first, double firstSize, Position second, double secondSize) {
        return first.x() < second.x() + secondSize + ENEMY_GAP
                && first.x() + firstSize + ENEMY_GAP > second.x()
                && first.y() < second.y() + secondSize + ENEMY_GAP
                && first.y() + firstSize + ENEMY_GAP > second.y();
    }
}
