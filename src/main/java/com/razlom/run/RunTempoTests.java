package com.razlom.run;

import com.razlom.Razlom;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class RunTempoTests {
    @GameTest(template = "empty", timeoutTicks = 340, batch = "tempo_overlap")
    public static void reinforcementLeavesSurvivorsAndRewardsOnce(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = true;
        Run run = RunManager.startRunUnchecked(player, RoomLayout.Loader.get("razlom:arena_01"));
        var wave = run.waves();
        int[] triggered = new int[1];
        Entity[] survivor = new Entity[1];
        h.assertTrue(wave.waveCount() == 2 && wave.threatCost() == 32, "две волны на 16 единиц угрозы");
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(run.offerDebug(player).contains("orb=none"), "стартовый дар появился"))
                .thenExecute(() -> {
                    var middle = run.arenaCenter();
                    player.teleportTo(middle.x, middle.y, middle.z);
                })
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(player).contains("shown=true"), "стартовый дар открыт"))
                .thenExecute(() -> run.pickBoon(player, 0))
                .thenWaitUntil(() -> h.assertTrue(wave.fighting(), "первая волна на арене"))
                .thenExecute(() -> {
                    var enemies = wave.aliveEntities();
                    for (Entity enemy : enemies) ((Mob) enemy).setNoAi(true);
                    h.assertTrue(enemies.size() > 3, "стартовая группа больше порога");
                    for (int i = 3; i < enemies.size(); i++) enemies.get(i).discard();
                    survivor[0] = enemies.getFirst();
                })
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(wave.wave() == 0 && wave.aliveEntities().size() == 3, "при трёх врагах подкрепление ждёт");
                    wave.aliveEntities().getLast().discard();
                    triggered[0] = (int) h.getTick();
                })
                .thenWaitUntil(() -> h.assertTrue(wave.wave() == 1 && wave.fighting(), "подкрепление пришло при двух живых"))
                .thenExecute(() -> {
                    h.assertTrue(h.getTick() - triggered[0] <= 60, "подкрепление появилось за три секунды");
                    h.assertTrue(wave.aliveEntities().contains(survivor[0]) && wave.aliveEntities().size() == 2 + wave.plannedCount(1)
                            && wave.aliveEntities().size() <= 10, "старые враги остались и входят в лимит");
                    h.assertTrue(run.offerDebug(player).contains("orb=none"), "в бою нет сферы дара");
                    for (Entity enemy : wave.aliveEntities()) {
                        h.assertTrue(!run.level().getBlockCollisions(enemy, enemy.getBoundingBox()).iterator().hasNext(),
                                "точка появления в активной зоне свободна");
                        if (enemy != survivor[0]) enemy.discard();
                    }
                })
                .thenExecuteAfter(4, () -> {
                    h.assertTrue(run.phase() != Run.Phase.CLEARED, "выход не открылся при живом враге старой волны");
                    survivor[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "после последнего врага открылись выходы"))
                .thenExecute(() -> {
                    var orbs = run.level().getEntitiesOfClass(com.razlom.entity.BoonOrb.class, run.arenaInner());
                    h.assertTrue(orbs.size() == 1, "одна сфера за зачистку");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "arena_valve")
    public static void valveNeedsFinisherAndLiftsEnemies(GameTestHelper h) {
        for (String name : List.of("arena_01", "foundry", "foundry_reverse", "foundry_yard", "bone_gallery",
                "columbarium", "inferno", "slag_foundry", "bell_sanctum")) {
            RoomLayout layout = RoomLayout.Loader.get("razlom:" + name);
            long distinct = layout.extra().hazards().stream().map(RoomExtra.Hazard::type)
                    .filter(java.util.Set.of("conduit", "valve", "relay", "urn", "bell", "pillar")::contains)
                    .distinct().count();
            h.assertTrue(distinct >= 2 && distinct <= 3, name + " имеет 2–3 вида устройств");
        }
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var fixture = RoomLayout.parse("test:valve", com.google.gson.JsonParser.parseString("""
                {"size":21, "entry":[0,8], "spawns":[[8,-7],[8,-5]],
                 "hazards":[{"type":"valve","pos":[-5,-4],"dir":"south"}],
                 "encounter":[{"pattern":"plain","enemies":{"imp":2,"archer":1}}]}
                """).getAsJsonObject());
        var run = RunManager.startRunUnchecked(player, fixture);
        player.getAbilities().invulnerable = true;
        RoomExtra.Hazard valve = run.layout().extra().hazards().stream().filter(hazard -> hazard.type().equals("valve"))
                .findFirst().orElseThrow();
        var floor = run.center().offset(valve.pos()[0], 0, valve.pos()[1]);
        var device = new ArenaDevice(floor, valve);
        var lit = com.razlom.block.ArenaControlBlock.LIT;
        var direction = net.minecraft.core.Direction.byName(valve.dir());
        var origin = net.minecraft.world.phys.Vec3.atBottomCenterOf(device.control.relative(direction.getOpposite()));
        var target = com.razlom.registry.ModRegistry.COAL_IMP.get().create(run.level());
        float health = 40;
        target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(health);
        target.setHealth(health);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "Литейная готова"))
                .thenExecute(() -> run.waves().startNextWave(0))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting(), "идёт волна"))
                .thenExecute(() -> {
                    player.teleportTo(origin.x, origin.y, origin.z);
                    float yaw = direction.toYRot();
                    player.setYRot(yaw);
                    run.combat().requestAttack(player);
                    h.assertTrue(run.level().getBlockState(device.control).getValue(lit), "первый удар не запускает клапан");
                })
                .thenExecuteAfter(8, () -> {
                    run.combat().requestAttack(player);
                    h.assertTrue(run.level().getBlockState(device.control).getValue(lit), "второй удар не запускает клапан");
                })
                .thenExecuteAfter(8, () -> {
                    target.setPos(device.shape.center());
                    target.setNoAi(true);
                    target.setNoGravity(true);
                    target.core().runId = run.id();
                    run.level().addFreshEntity(target);
                    target.setHealth(health);
                    run.combat().requestAttack(player);
                    h.assertFalse(run.level().getBlockState(device.control).getValue(lit), "финишер открыл клапан");
                    h.assertTrue(target.getHealth() == health, "до выброса есть предупреждение");
                })
                .thenWaitUntil(() -> h.assertTrue(target.getHealth() < health && target.getDeltaMovement().y > 0.1,
                        "пар наносит урон и подбрасывает"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH)).thenSucceed();
    }

    @GameTest(template = "empty", batch = "tempo_budget")
    public static void budgetsForReachableArenas(GameTestHelper h) {
        for (String name : List.of("arena_01", "foundry", "foundry_reverse", "foundry_yard", "bone_gallery", "columbarium", "inferno")) {
            RoomLayout layout = RoomLayout.Loader.get("razlom:" + name);
            for (int room = ThreatBudget.debugEntryTier(layout); room <= Run.FLOOR_ROOMS; room++) {
                var enc = layout.extra().encounterForRoom(room);
                if (room == 1) enc = List.of(enc.getFirst(), enc.getLast());
                int target = ThreatBudget.target(room, Run.isInferno(layout));
                var waves = ThreatBudget.fit(enc.stream().map(RoomExtra.Wave::enemies).toList(), target);
                int total = waves.stream().mapToInt(ThreatBudget::cost).sum();
                h.assertTrue(total <= target && target - total <= 1, name + " комната " + room + ": бюджет " + total + "/" + target);
                for (var group : waves) h.assertTrue(ThreatBudget.roleCount(group) >= 2
                        && group.values().stream().mapToInt(Integer::intValue).sum() <= 10, name + ": смешанная группа в лимите");
            }
        }
        h.succeed();
    }
}
