package com.notrotmg.server;

import com.notrotmg.domain.enemy.EnemyType;

/** Regular waves inherit the separate entry directions and the empty hook. */
public final class RegularWaveSpawner extends EnemyWaveSpawner {
    @Override
    protected int getEnemyCount(int livingPlayerCount) {
        return 2 * livingPlayerCount;
    }

    @Override
    protected EnemyType getEnemyType(int index) {
        return EnemyType.REGULAR;
    }
}
