package com.razlom.entity;

import com.razlom.Razlom;
import com.razlom.registry.ModRegistry;
import com.razlom.run.RoomLayout;
import com.razlom.run.RunManager;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class EnemyTacticsTests {
    @GameTest(template = "empty", timeoutTicks = 500, batch = "enemy_tactics")
    public static void rangedAndMeleeDodgeComboWithoutCancelingWindup(GameTestHelper h) {
        var p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        var run = RunManager.startRunUnchecked(p, testRoom());
        var middle = run.arenaCenter();
        var light = ModRegistry.COAL_IMP.get().create(run.level());
        var ranged = ModRegistry.SOUL_ARCHER.get().create(run.level());
        var ready = new EnemyTactics();
        var aiming = new EnemyTactics();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "загружена комната"))
                .thenExecute(() -> {
                    p.teleportTo(middle.x, middle.y, middle.z);
                    p.setYRot(0);
                    for (var mob : java.util.List.of(light, ranged)) {
                        mob.core().runId = run.id();
                        mob.getPersistentData().putBoolean("RazlomTactical", true);
                        mob.setPos(middle.x + (mob == light ? -1 : 1), middle.y, middle.z + 4.3);
                        mob.setNoAi(true);
                        run.level().addFreshEntity(mob);
                    }
                    run.combat().requestAttack(p);
                })
                .thenExecuteAfter(3, () -> {
                    light.setOnGround(true);
                    ranged.setOnGround(true);
                    light.setDeltaMovement(Vec3.ZERO);
                    ranged.setDeltaMovement(Vec3.ZERO);
                    ready.tick(light, light.core());
                    ranged.core().setPhase(EnemyCore.WINDUP, 20);
                    aiming.tick(ranged, ranged.core());
                    h.assertTrue(Math.abs(light.getDeltaMovement().x) > 0.15, "ближний уклонился в сторону");
                    h.assertTrue(ranged.getDeltaMovement().horizontalDistanceSqr() == 0
                            && ranged.core().phase() == EnemyCore.WINDUP, "дальний не отменяет объявленный выстрел");
                    ranged.core().setPhase(EnemyCore.MOVE, 0);
                    aiming.tick(ranged, ranged.core());
                    h.assertTrue(Math.abs(ranged.getDeltaMovement().x) > 0.15 && ranged.getDeltaMovement().z > 0,
                            "между атаками дальний уклоняется и увеличивает дистанцию");
                    light.setDeltaMovement(Vec3.ZERO);
                    ready.tick(light, light.core());
                    h.assertTrue(light.getDeltaMovement().horizontalDistanceSqr() == 0, "уклонение не спамится");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }
    @GameTest(template = "empty", timeoutTicks = 500, batch = "enemy_intercept")
    public static void archerLeadsAndCommitsItsShot(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var run = RunManager.startRunUnchecked(player, testRoom());
        var center = run.arenaCenter();
        var archer = ModRegistry.SOUL_ARCHER.get().create(run.level());
        com.razlom.combat.AttackShape.Line[] committed = new com.razlom.combat.AttackShape.Line[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "камера теста загружена"))
                .thenExecute(() -> {
                    move(player, center);
                    archer.core().runId = run.id();
                    archer.getPersistentData().putBoolean("RazlomTactical", true);
                    archer.setPos(center.add(0, 0, -7));
                    archer.setNoAi(true);
                    run.level().addFreshEntity(archer);
                })
                .thenExecuteAfter(3, () -> move(player, center.add(0.3, 0, 0)))
                .thenExecuteAfter(1, () -> move(player, center.add(0.6, 0, 0)))
                .thenExecuteAfter(1, () -> move(player, center.add(0.9, 0, 0)))
                .thenExecuteAfter(1, () -> {
                    var predicted = run.interceptPosition(player, 8, 2.8);
                    h.assertTrue(predicted.x > player.getX() + 0.65, "упреждение учитывает серию шагов");
                    archer.ai();
                    h.assertTrue(archer.core().shape instanceof com.razlom.combat.AttackShape.Line,
                            "стрелок начал замах по линии");
                    committed[0] = (com.razlom.combat.AttackShape.Line) archer.core().shape;
                    h.assertTrue(committed[0].ex() > center.x + 3, "линия ведёт вперёд по движению");
                    move(player, center.add(-4, 0, 0));
                })
                .thenExecuteAfter(2, () -> {
                    archer.ai();
                    h.assertTrue(archer.core().shape == committed[0], "разворот игрока не меняет уже объявленный выстрел");
                    h.assertTrue(Math.abs(run.interceptPosition(player, 8, 2.8).x - player.getX()) < 0.1,
                            "резкий перенос сбрасывает упреждение");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 500, batch = "enemy_punish_throw")
    public static void meleeAcceleratesAfterHammerThrow(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var run = RunManager.startRunUnchecked(player, testRoom());
        var center = run.arenaCenter();
        var fighter = ModRegistry.FOUNDER.get().create(run.level());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "комната готова"))
                .thenExecute(() -> {
                    move(player, center);
                    fighter.core().runId = run.id();
                    fighter.core().cooldown = 70;
                    fighter.getPersistentData().putBoolean("RazlomTactical", true);
                    fighter.setPos(center.add(4.2, 0, 0));
                    fighter.setOnGround(true);
                    fighter.setNoAi(true);
                    run.level().addFreshEntity(fighter);
                    var tactics = new EnemyTactics();
                    tactics.tick(fighter, fighter.core());
                    h.assertTrue(fighter.core().cooldown == 70, "игрок с молотом держит бойца на дистанции");
                    run.combat().requestSpecial(player, 0);
                    h.assertTrue(run.combat().hammerFlying(), "молот летит");
                    tactics.tick(fighter, fighter.core());
                    h.assertTrue(fighter.core().cooldown <= 5, "боец ускорил ответ, пока игрок без молота");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static RoomLayout testRoom() {
        return RoomLayout.parse("test:tactics", com.google.gson.JsonParser.parseString("""
                {"size":21, "entry":[0,8], "spawns":[[5,5]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":1}}]}
                """).getAsJsonObject());
    }

    private static void move(net.minecraft.server.level.ServerPlayer player, Vec3 point) {
        player.teleportTo(point.x, point.y, point.z);
        player.setDeltaMovement(Vec3.ZERO);
    }

}
