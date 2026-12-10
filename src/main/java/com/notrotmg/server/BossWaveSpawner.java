package com.notrotmg.server;

import com.notrotmg.common.logging.GameLogger;
import com.notrotmg.domain.Position;
import com.notrotmg.domain.Vector2;
import com.notrotmg.domain.WorldBounds;
import com.notrotmg.domain.enemy.Enemy;
import com.notrotmg.domain.enemy.EnemyType;

import java.util.List;

/** A boss and two independently moving minions entering from the same general direction. */
public final class BossWaveSpawner extends EnemyWaveSpawner {
    static final double ESCORT_SPREAD = 110;

    @Override
    protected int getEnemyCount(int livingPlayerCount) {
        return 3;
    }

    @Override
    protected EnemyType getEnemyType(int index) {
        return index == 0 ? EnemyType.BOSS : EnemyType.REGULAR;
    }

    @Override
    protected Position getSpawnPosition(Position center, int index, int count, double rotationRadians,
                                        WorldBounds bounds) {
        if (index == 0) {
            return center;
        }
        Vector2 forward = new Vector2(Math.cos(rotationRadians), Math.sin(rotationRadians));
        Vector2 sideways = forward.rotated(Math.PI / 2);
        double lateral = index == 1 ? ESCORT_SPREAD : -90;
        double depth = index == 1 ? -12 : 12;
        return center.translated(sideways, lateral).translated(forward, depth);
    }

    @Override
    protected void afterWaveCreated(List<Enemy> enemies) {
        GameLogger.getInstance().log("Boss wave created: 1 boss and " + (enemies.size() - 1) + " escorts");
    }
}
