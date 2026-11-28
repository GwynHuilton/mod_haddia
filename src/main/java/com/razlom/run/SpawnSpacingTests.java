package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.net.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class SpawnSpacingTests {
    @GameTest(template = "empty", timeoutTicks = 360, batch = "spawn_spacing")
    public static void crowdedAnchorAndBlockedWarning(GameTestHelper h) {
        var center = new BlockPos(5, 10, 5);
        for (BlockPos block : BlockPos.betweenClosed(center.offset(-8, -1, -8), center.offset(8, -1, 8))) {
            h.setBlock(block, Blocks.STONE);
        }
        Vec3 anchor = Vec3.atBottomCenterOf(h.absolutePos(center));
        var warnings = new ArrayList<Vec3>();
        var host = new WaveController.Host() {
            @Override public ServerLevel level() { return h.getLevel(); }
            @Override public long runId() { return 0; }
            @Override public List<Vec3> spawnPoints() { return List.of(anchor); }
            @Override public int overlapAt() { return 2; }
            @Override public int fieldLimit() { return 10; }
            @Override public void onWaveCleared(int wave, boolean last) {}
            @Override public void fx(Messages.Fx fx) {
                if (fx.kind() == Messages.FX_SPAWN) warnings.add(new Vec3(fx.x(), fx.y(), fx.z()));
            }
        };
        var waves = new WaveController(host, List.of(Map.of("imp", 3), Map.of("imp", 4, "archer", 2)));
        h.onEachTick(() -> {
            waves.tick();
            for (Entity entity : waves.aliveEntities()) ((Mob) entity).setNoAi(true);
        });
        waves.startEncounter();
        var survivor = new Entity[1];
        var blocked = new Vec3[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(waves.fighting() && waves.aliveEntities().size() == 3, "первая группа появилась"))
                .thenExecute(() -> {
                    assertSpacing(h, waves.aliveEntities());
                    survivor[0] = waves.aliveEntities().getFirst();
                    waves.aliveEntities().getLast().discard();
                })
                .thenWaitUntil(() -> h.assertTrue(waves.wave() == 1 && warnings.size() == 9, "перекрывающая волна размечена"))
                .thenExecute(() -> {
                    blocked[0] = warnings.get(3);
                    survivor[0].teleportTo(blocked[0].x, blocked[0].y, blocked[0].z);
                })
                .thenWaitUntil(() -> h.assertTrue(waves.fighting() && waves.aliveEntities().size() == 8, "новая волна вышла полностью"))
                .thenExecute(() -> {
                    h.assertTrue(warnings.size() > 9, "занятая точка получила новый телеграф в другом месте");
                    h.assertTrue(waves.aliveEntities().contains(survivor[0]), "переживший боец учитывается между волнами");
                    assertSpacing(h, waves.aliveEntities());
                    waves.aliveEntities().forEach(Entity::discard);
                }).thenSucceed();
    }

    private static void assertSpacing(GameTestHelper h, List<Entity> enemies) {
        for (int a = 0; a < enemies.size(); a++) {
            for (int b = a + 1; b < enemies.size(); b++) {
                h.assertTrue(enemies.get(a).position().distanceToSqr(enemies.get(b).position())
                        >= WaveController.SPAWN_GAP * WaveController.SPAWN_GAP - .01, "между врагами минимум 2,5 блока");
            }
        }
    }
}
