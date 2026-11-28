package com.razlom.entity;

import com.google.gson.JsonParser;
import com.razlom.Razlom;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.registry.ModRegistry;
import com.razlom.run.ArenaBuilder;
import com.razlom.run.RoomLayout;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class NewEnemyTests {
    private record Fight(ServerPlayer player, Run run, Vec3 center) {
        void end() { RunManager.endRun(run, RunManager.EndReason.DEATH); }
    }

    @GameTest(template = "empty", timeoutTicks = 420, batch = "furnace_hound")
    public static void houndCanBeBaitedIntoWall(GameTestHelper h) {
        var f = fight(h, "furnace_hound");
        var hound = new FurnaceHound[1];
        h.startSequence().thenWaitUntil(() -> ready(h, f))
                .thenExecute(() -> {
                    hound[0] = focus(f, ModRegistry.FURNACE_HOUND.get(), true);
                    f.run.level().setBlock(f.run.center().offset(8, 1, 0), Blocks.BASALT.defaultBlockState(), ArenaBuilder.FLAGS);
                    move(f.player, f.center.add(5, 0, 0));
                    hound[0].core.cooldown = 0;
                })
                .thenWaitUntil(() -> h.assertTrue(hound[0].core.phase() == EnemyCore.WINDUP && hound[0].core.shape instanceof AttackShape.Line, "пёс показал линию"))
                .thenExecute(() -> move(f.player, f.center.add(5, 0, 3)))
                .thenWaitUntil(() -> h.assertTrue(hound[0].core.phase() == EnemyCore.RECOVER, "пёс закончил рывок"))
                .thenExecute(() -> {
                    h.assertTrue(hound[0].incomingDamageMultiplier() == 1.5f && hound[0].getX() > f.center.x + 5
                            && Math.abs(hound[0].getZ() - f.center.z) < .4, "пёс сохранил курс и оглушён об стену");
                    f.end();
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 420, batch = "urn_bearer")
    public static void thrownUrnBurnsAndInterruptExplodes(GameTestHelper h) {
        var f = fight(h, "urn_bearer");
        var bearer = new UrnBearer[1];
        var landed = f.run.center().offset(6, 1, 0);
        h.startSequence().thenWaitUntil(() -> ready(h, f))
                .thenExecute(() -> {
                    bearer[0] = focus(f, ModRegistry.URN_BEARER.get(), true);
                    move(f.player, f.center.add(6, 0, 0));
                    bearer[0].core.cooldown = 0;
                })
                .thenWaitUntil(() -> h.assertTrue(bearer[0].core.phase() == EnemyCore.WINDUP, "урнонос готовит бросок"))
                .thenExecute(() -> {
                    Damage.playerHits(f.player, bearer[0], 1, Damage.Kind.STRIKE, f.player.position(), false, true, 0, 0);
                    h.assertTrue(bearer[0].core.phase() == EnemyCore.RECOVER, "попадание сбило бросок");
                })
                .thenExecuteAfter(4, () -> {
                    h.assertTrue(bearer[0].getHealth() < bearer[0].getMaxHealth() - 5
                            && f.run.level().isEmptyBlock(landed), "урна взорвалась возле носителя");
                })
                .thenWaitUntil(() -> h.assertTrue(bearer[0].core.phase() == EnemyCore.MOVE, "носитель восстановился"))
                .thenExecute(() -> {
                    move(bearer[0], f.center);
                    move(f.player, f.center.add(6, 0, 0));
                    bearer[0].core.cooldown = 0;
                })
                .thenWaitUntil(() -> h.assertTrue(f.run.level().getBlockState(landed).is(Blocks.DECORATED_POT), "после полёта стоит настоящая урна"))
                .thenExecuteAfter(45, () -> h.assertTrue(f.run.level().getBlockState(landed).is(Blocks.DECORATED_POT), "предупреждение даёт время уйти"))
                .thenWaitUntil(() -> h.assertTrue(f.run.level().isEmptyBlock(landed), "после фитиля урна взорвалась"))
                .thenExecute(f::end).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 420, batch = "slag_droplet")
    public static void hammerThrowStopsDropletSplit(GameTestHelper h) {
        var f = fight(h, "slag_droplet");
        h.startSequence().thenWaitUntil(() -> ready(h, f))
                .thenExecute(() -> {
                    var drops = f.run.waves().aliveEntities().stream().filter(SlagDroplet.class::isInstance)
                            .map(SlagDroplet.class::cast).limit(2).toList();
                    h.assertTrue(drops.size() == 2, "две капли на поле");
                    for (Entity entity : f.run.waves().aliveEntities()) {
                        if (!drops.contains(entity)) entity.discard();
                    }
                    var first = drops.getFirst();
                    var second = drops.getLast();
                    first.setNoAi(true);
                    second.setNoAi(true);
                    move(first, f.center);
                    move(second, f.center.add(4, 0, 4));
                    Damage.playerHits(f.player, first, 1000, Damage.Kind.STRIKE, f.player.position(), false, true, 0, 0);
                    Damage.playerHits(f.player, second, 1000, Damage.Kind.SPECIAL, f.player.position(), false, true, 0, 0);
                })
                .thenWaitUntil(() -> h.assertTrue(f.run.waves().aliveEntities().size() == 2 && f.run.waves().aliveEntities().stream()
                        .allMatch(mob -> mob.getType() == ModRegistry.SLAG_SPLINTER.get()), "только удар создал два осколка"))
                .thenExecute(() -> {
                    h.assertTrue(f.run.phase() == Run.Phase.ARENA, "осколки удерживают волну открытой");
                    f.run.waves().aliveEntities().forEach(Entity::discard);
                })
                .thenWaitUntil(() -> h.assertTrue(f.run.phase() == Run.Phase.CLEARED, "после осколков волна завершается"))
                .thenExecute(f::end).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 420, batch = "niche_keeper")
    public static void keeperRefillsBrokenUrnAndCallsShards(GameTestHelper h) {
        var f = fight(h, "niche_keeper");
        var urn = f.run.center().offset(-4, 1, -3);
        h.startSequence().thenWaitUntil(() -> ready(h, f))
                .thenExecute(() -> {
                    focus(f, ModRegistry.NICHE_KEEPER.get(), true);
                    Vec3 point = Vec3.atBottomCenterOf(urn);
                    move(f.player, point.add(0, 0, 2));
                    f.run.hazards().onStrike(f.player, new AttackShape.Circle(point.x, point.y, point.z, 1));
                    move(f.player, f.center.add(5, 0, 5));
                })
                .thenWaitUntil(() -> h.assertTrue(f.run.level().isEmptyBlock(urn), "первоначальная урна разбита"))
                .thenWaitUntil(() -> h.assertTrue(f.run.waves().aliveEntities().stream()
                        .filter(enemy -> enemy.getType() == ModRegistry.BONE_SHARD.get()).count() == 2, "хранитель призвал два осколка"))
                .thenExecute(() -> {
                    h.assertTrue(f.run.level().getBlockState(urn).is(Blocks.DECORATED_POT), "хранитель восстановил урну");
                    h.assertTrue(f.run.waves().aliveEntities().stream().filter(e -> e.getType() == ModRegistry.BONE_SHARD.get())
                            .allMatch(e -> ((Mob) e).getMaxHealth() == 4), "у осколков по 4 HP");
                    f.end();
                }).thenSucceed();
    }

    private static Fight fight(GameTestHelper h, String enemy) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var fixture = RoomLayout.parse("test:" + enemy, JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6],[5,4],[-5,4]],
                 "hazards":[{"type":"urn","pos":[-4,-3]}],
                 "encounter":[{"pattern":"plain","enemies":{"%s":2,"archer":1}}]}
                """.formatted(enemy)).getAsJsonObject());
        Run run = RunManager.startRunUnchecked(player, fixture);
        player.getAbilities().invulnerable = true;
        run.waves().startNextWave(0);
        return new Fight(player, run, run.arenaCenter());
    }

    private static void ready(GameTestHelper h, Fight f) {
        h.assertTrue(f.run.areaReady() && f.run.waves().fighting() && !f.run.waves().aliveEntities().isEmpty(), "волна появилась");
    }

    private static <T extends RiftMonster> T focus(Fight f, EntityType<T> type, boolean stopOthers) {
        var enemies = f.run.waves().aliveEntities();
        var chosen = (RiftMonster) enemies.stream().filter(enemy -> enemy.getType() == type).findFirst().orElseThrow();
        if (stopOthers) enemies.stream().filter(enemy -> enemy != chosen).forEach(Entity::discard);
        move(chosen, f.center);
        @SuppressWarnings("unchecked") T result = (T) chosen;
        return result;
    }

    private static void move(Entity e, Vec3 point) {
        e.teleportTo(point.x, point.y, point.z);
        e.setDeltaMovement(Vec3.ZERO);
        e.setOnGround(true);
    }
}
