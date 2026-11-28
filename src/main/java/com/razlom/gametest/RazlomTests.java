package com.razlom.gametest;

import com.razlom.Razlom;
import com.razlom.RazlomConfig;
import com.razlom.boon.BoonRegistry;
import com.razlom.combat.AttackShape;
import com.razlom.combat.DashCharges;
import com.razlom.entity.CoalImp;
import com.razlom.entity.Founder;
import com.razlom.net.Messages;
import com.razlom.registry.ModRegistry;
import com.razlom.run.HubManager;
import com.razlom.run.PlayerStash;
import com.razlom.run.Run;
import com.razlom.boon.BoonEvents;
import com.razlom.run.Hazards;
import com.razlom.run.RunManager;
import com.razlom.run.ServerEvents;
import com.razlom.run.WaveController;
import com.razlom.run.RoomLayout;
import com.razlom.run.ArenaBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Автотесты вехи 0.1 (Forge GameTest). Запуск: ./gradlew runGameTestServer */
@GameTestHolder(Razlom.MODID)
@net.neoforged.neoforge.gametest.PrefixGameTestTemplate(false)
public final class RazlomTests {
    private static final String T = "empty"; // → razlom:empty (без префикса класса)

    private static boolean isFoundry(Run run) {
        return run.layout().id().equals("razlom:foundry") || run.layout().id().equals("razlom:foundry_reverse");
    }

    @GameTest(template = T, timeoutTicks = 400, batch = "foundry_west_staging")
    public static void foundryWestStaging(GameTestHelper h) { stagedFoundry(h, "razlom:foundry"); }

    @GameTest(template = T, timeoutTicks = 400, batch = "foundry_east_staging")
    public static void foundryEastStaging(GameTestHelper h) { stagedFoundry(h, "razlom:foundry_reverse"); }

    private static void stagedFoundry(GameTestHelper h, String id) {
        RoomLayout layout = RoomLayout.Loader.get(id);
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, layout);
        p.getAbilities().invulnerable = true;
        int side = layout.extra().encounter().get(0).pattern().equals("west") ? -1 : 1;
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "сцена загружена"))
                .thenExecute(() -> {
                    h.assertTrue(layout.size() == 33, "Литейная 33×33");
                    for (int flank : new int[]{-1, 1}) {
                        assertLevelPath(h, run, p, new int[][]{{0, 14}, {0, 10}, {flank * 15, 10},
                                {flank * 15, -11}, {flank * 8, -11}, {flank * 8, -15}});
                        BlockPos drain = run.center().offset(flank * 13, 0, 0);
                        h.assertTrue(run.level().getBlockState(drain).is(Blocks.WAXED_OXIDIZED_COPPER_GRATE)
                                && run.level().getBlockState(drain.below()).is(Blocks.SEA_LANTERN), "светящийся боковой сток");
                        h.assertTrue(run.level().getBlockState(run.center().offset(flank * 10, 2, 5))
                                .is(Blocks.POLISHED_BASALT), "базальтовое укрытие на подходе");
                    }
                    h.assertTrue(run.hazards().urnsLeft() == 4, "четыре урны");
                    h.assertTrue(side < 0 ? run.hazards().laneCount() == 1 : run.hazards().ventCount() == 6,
                            "западная Литейная включает пресс, восточная — пар");
                    h.assertTrue(layout.extra().hazards().stream().noneMatch(hz -> Math.abs(hz.pos()[0]) < 4), "центр свободен от опасностей");
                    CoalImp probe = ModRegistry.COAL_IMP.get().create(run.level());
                    for (Vec3 pos : run.spawnPoints()) for (double dx : new double[]{-0.6, 0.6}) for (double dz : new double[]{-0.6, 0.6}) {
                        probe.moveTo(pos.x + dx, pos.y, pos.z + dz);
                        h.assertTrue(run.level().noCollision(probe, probe.getBoundingBox()), "спавн с разбросом не пересекает декор: " + probe.position());
                    }
                    for (int[] a : layout.extra().arches()) h.assertTrue(run.level().getBlockState(run.center().offset(a[0], 4, a[1]))
                            .is(net.minecraft.world.level.block.Blocks.WAXED_OXIDIZED_CUT_COPPER), "боковая арка построена");
                    run.waves().startNextWave(0);
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size() == run.waves().plannedCount(0), "первая группа появилась"))
                .thenExecute(() -> {
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(e -> e instanceof com.razlom.entity.SparkMage), "маг появляется уже в первой волне Литейной");
                    if (side > 0) h.assertTrue(run.waves().aliveEntities().stream()
                            .anyMatch(com.razlom.entity.EmberAcolyte.class::isInstance), "восточная группа приходит с Жаровником");
                    for (Entity mob : run.waves().aliveEntities()) h.assertTrue((mob.getX() - run.center().getX()) * side > 7, "первая волна у первой группы урн");
                    run.waves().aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().state() == WaveController.State.CLEARED, "первая волна закончилась"))
                .thenExecute(() -> run.waves().startNextWave(0))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size() == run.waves().plannedCount(1), "вторая группа появилась"))
                .thenExecute(() -> {
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(e -> e instanceof Founder), "литейщик появляется во второй волне");
                    if (side < 0) h.assertTrue(run.waves().aliveEntities().stream()
                            .anyMatch(com.razlom.entity.ChainHunter.class::isInstance), "западную сцену усиливает Цепник");
                    for (Entity mob : run.waves().aliveEntities()) h.assertTrue((mob.getX() - run.center().getX()) * side < -7, "вторая волна с противоположной стороны");
                    run.waves().aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().state() == WaveController.State.CLEARED, "вторая волна закончилась"))
                .thenExecute(() -> run.waves().startNextWave(0))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size() == run.waves().plannedCount(2), "финальная смешанная группа"))
                .thenExecute(() -> {
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(e -> e instanceof Founder), "в финале литейщик");
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(e -> e instanceof com.razlom.entity.SparkMage), "в финале маг");
                    run.waves().aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "сцена пройдена"))
                .thenExecute(() -> {
                    for (int[] d : layout.extra().doors()) {
                        h.assertTrue(run.level().getBlockState(run.center().offset(d[0], 1, d[1]))
                                .is(ModRegistry.RIFT_PORTAL.get()), "пелена выхода включилась");
                        assertLevelPath(h, run, p, new int[][]{{d[0], -13}, {d[0], -17}});
                    }
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static void assertLevelPath(GameTestHelper h, Run run, ServerPlayer p, int[][] route) {
        for (int i = 1; i < route.length; i++) {
            int[] from = route[i - 1];
            int[] to = route[i];
            Vec3 start = ArenaBuilder.standPos(run.center(), from[0], from[1]);
            Vec3 end = ArenaBuilder.standPos(run.center(), to[0], to[1]);
            AABB playerBox = p.getBoundingBox().move(start.subtract(p.position()));
            h.assertFalse(run.level().getBlockCollisions(p, playerBox.expandTowards(end.subtract(start))).iterator().hasNext(),
                    "проход без прыжка: " + start + " → " + end);
            for (BlockPos floor : BlockPos.betweenClosed(run.center().offset(from[0], 0, from[1]),
                    run.center().offset(to[0], 0, to[1]))) {
                var shape = run.level().getBlockState(floor).getCollisionShape(run.level(), floor);
                h.assertTrue(!shape.isEmpty() && shape.max(Direction.Axis.Y) == 1,
                        "ровный пол под маршрутом: " + floor);
            }
        }
    }

    private static void assertSpawnSpaces(GameTestHelper h, Run run) {
        for (var wave : run.layout().extra().encounter()) for (String enemy : wave.enemies().keySet()) {
            var probe = WaveController.enemyType(enemy).create(run.level());
            for (Vec3 pos : run.spawnPoints(wave.pattern(), enemy)) {
                for (double dx : new double[]{-0.6, 0.6}) for (double dz : new double[]{-0.6, 0.6}) {
                    probe.setPos(pos.x + dx, pos.y, pos.z + dz);
                    h.assertFalse(run.level().getBlockCollisions(probe, probe.getBoundingBox()).iterator().hasNext(),
                            "спавн " + enemy + " с разбросом: " + probe.position());
                }
            }
        }
    }

    @GameTest(template = T, timeoutTicks = 200, batch = "expanded_room_cleanup")
    public static void expandedRoomCleanup(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:slag_foundry"));
        ServerLevel level = run.level();
        BlockPos c = run.center();
        h.assertTrue(run.layout().size() == 37 && run.exits().size() == 2, "зал Шлакохвата 37×37 с двумя выходами");
        h.assertTrue(run.hazards().laneCount() == 2, "две шлаковые полосы по бокам зала босса");
        for (int side : new int[]{-1, 1}) {
            h.assertTrue(level.getBlockState(c.offset(side * 11, 0, 0)).is(Blocks.WAXED_WEATHERED_CUT_COPPER),
                    "шлаковая дорожка обозначена на полу");
            assertLevelPath(h, run, p, new int[][]{{0, 16}, {0, 12}, {side * 17, 12}, {side * 17, -12}, {side * 9, -12}, {side * 9, -17}});
        }

        var slag = ModRegistry.SLAG_GRABBER.get().create(level);
        Vec3 spawn = run.spawnPoints("plain", "slag_grabber").getFirst();
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            slag.moveTo(spawn.x + x, spawn.y, spawn.z + z);
            h.assertTrue(level.noCollision(slag, slag.getBoundingBox()), "свободная зона босса и уклонения: " + slag.position());
        }
        assertLevelPath(h, run, p, new int[][]{{-6, -4}, {6, -4}});

        run.onWaveCleared(0, true);
        for (int[] exit : run.exits()) {
            h.assertTrue(level.getBlockState(c.offset(exit[0], 1, exit[1])).is(ModRegistry.RIFT_PORTAL.get()),
                    "каждые ворота зала босса пропускают после зачистки");
            assertLevelPath(h, run, p, new int[][]{{exit[0], -15}, {exit[0], -19}});
        }

        AABB box = run.arenaFull();
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX - 1, box.maxY - 1, box.maxZ - 1);
        BlockPos last = new BlockPos(max.getX(), min.getY(), max.getZ());
        h.assertFalse(level.getBlockState(last).isAir(), "край основания построен");
        RunManager.endRun(run, RunManager.EndReason.DEATH);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getBlockState(last).isAir(), "очистка дошла до края основания"))
                .thenExecute(() -> {
                    h.assertTrue(BlockPos.betweenClosedStream(min, max).allMatch(b -> level.getBlockState(b).isAir()),
                            "очищены пол, декор, стоки и стены");
                    for (var chunk : com.razlom.run.BlockClearJob.chunksOf(box)) {
                        h.assertFalse(level.getForcedChunks().contains(chunk.toLong()), "чанк комнаты отпущен");
                    }
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 240, batch = "bone_gallery")
    public static void boneGalleryRouteAndGeometry(GameTestHelper h) {
        String gallery = "razlom:bone_gallery";
        for (String id : List.of("razlom:foundry", "razlom:foundry_reverse")) {
            var route = RoomLayout.Loader.get(id).extra().routes().get(1);
            h.assertTrue(route.room().equals(gallery) && route.reward() == Run.Reward.BOON,
                    "оба варианта Литейной предлагают Галерею с даром");
        }
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        run.onWaveCleared(1, true);
        RunManager.advance(run, 0);
        run.rollDoors(false);
        h.assertTrue(run.doorRewards().equals(List.of(Run.Reward.RARE_BOON, Run.Reward.BOON)), "разные награды у двух дверей");
        run.onWaveCleared(2, true);
        int[] exit = run.exits().get(1);
        BlockPos portal = run.center().offset(exit[0], 1, exit[1]);
        run.level().getBlockState(portal).entityInside(run.level(), portal, p);

        h.assertTrue(run.layout().id().equals(gallery) && run.layout().size() == 33, "вход в Галерею 33×33");
        h.assertTrue(run.pendingReward() == Run.Reward.BOON, "дар ожидает зачистки");
        assertLevelPath(h, run, p, new int[][]{{0, 14}, {0, 0}, {8, 0}, {8, -11}, {0, -11}, {0, -15}});
        for (int side : new int[]{-1, 1}) {
            assertLevelPath(h, run, p, new int[][]{{0, 14}, {0, 8}, {side * 13, 8},
                    {side * 13, -11}, {0, -11}, {0, -15}});
        }
        var probe = ModRegistry.COAL_IMP.get().create(run.level());
        for (var wave : run.layout().extra().encounter()) for (String enemy : wave.enemies().keySet()) {
            for (Vec3 pos : run.spawnPoints(wave.pattern(), enemy)) {
                for (double dx : new double[]{-0.6, 0.6}) for (double dz : new double[]{-0.6, 0.6}) {
                    probe.moveTo(pos.x + dx, pos.y, pos.z + dz);
                    h.assertFalse(run.level().getBlockCollisions(probe, probe.getBoundingBox()).iterator().hasNext(),
                            "точка появления свободна: " + probe.position());
                }
            }
        }
        BlockPos galleryEdge = run.center().offset(17, -1, 17);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "Галерея загружена"))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size() == run.waves().plannedCount(0), "первая волна Галереи появилась"))
                .thenExecute(() -> {
                    h.assertTrue(run.waves().aliveEntities().stream()
                            .filter(mob -> mob instanceof com.razlom.entity.SoulArcher).count() >= 1, "стрелок на севере");
                    run.waves().aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().wave() == 1 && run.waves().fighting() && run.waves().aliveEntities().size() == run.waves().plannedCount(1), "вторая группа засады появилась"))
                .thenExecute(() -> {
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(com.razlom.entity.GraveRinger.class::isInstance),
                            "во второй волне появился Звонарь");
                    p.setHealth(5);
                    run.waves().aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().wave() == 2, "третья волна уже предупреждает"))
                .thenExecute(() -> {
                    var orbs = run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner());
                    h.assertTrue(orbs.size() == 1, "раненому игроку оставлена одна сфера");
                    Vec3 pos = orbs.getFirst().position();
                    p.teleportTo(pos.x, pos.y - 0.25, pos.z);
                })
                .thenWaitUntil(() -> h.assertTrue(p.getHealth() >= 9, "сфера восстановила два сердца"))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size() == run.waves().plannedCount(2), "финальная группа появилась"))
                .thenExecute(() -> {
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(com.razlom.entity.GraveWarden.class::isInstance),
                            "в финале появился элитный Надзиратель");
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(com.razlom.entity.FrostArcher.class::isInstance),
                            "в финале появился элитный Стрелок");
                    run.waves().aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "Галерея зачищена"))
                .thenExecute(() -> {
                    h.assertTrue(run.pendingReward() == null, "дар выдан при зачистке");
                    assertLevelPath(h, run, p, new int[][]{{0, -13}, {0, -17}});
                    BlockPos north = run.center().offset(0, 1, -16);
                    run.level().getBlockState(north).entityInside(run.level(), north, p);
                    h.assertTrue("razlom:slag_bridge".equals(run.layout().id()) && run.stats().rooms == 4, "Галерея ведёт на мост");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                })
                .thenWaitUntil(() -> h.assertTrue(run.level().getBlockState(galleryEdge).isAir(), "край Галереи очищен"))
                .thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 500, batch = "gallery_bell_lanes")
    public static void galleryBellsLeaveSafeRoutes(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:bone_gallery"));
        p.getAbilities().invulnerable = true;
        h.assertTrue(run.hazards().laneCount() == 2, "в Галерее две полосы звона");
        var bells = run.layout().extra().hazards().stream().filter(hazard -> "bell".equals(hazard.type())).toList();
        for (var bell : bells) {
            BlockPos block = run.center().offset(bell.pos()[0], 4, bell.pos()[1]);
            var state = run.level().getBlockState(block);
            h.assertTrue(state.is(ModRegistry.DECOR_ANCHOR.get())
                    && "ossuary_bell".equals(com.razlom.block.DecorAnchorBlock.model(state).id),
                    "модель колокола отмечает начало полосы над проходом");
        }
        int side = Integer.signum(bells.getFirst().pos()[0]);
        BlockPos c = run.center();
        Vec3 first = ArenaBuilder.standPos(c, side * 6, 7);
        Vec3 second = ArenaBuilder.standPos(c, -side * 10, -2);
        CoalImp[] probes = new CoalImp[3];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "Галерея загружена"))
                .thenExecute(() -> {
                    probes[0] = spawnSoul(run, first);
                    probes[1] = spawnSoul(run, second);
                    probes[2] = spawnSoul(run, run.arenaCenter());
                    for (CoalImp probe : probes) {
                        probe.setNoAi(true);
                        probe.setNoGravity(true);
                        probe.noPhysics = true;
                    }
                    run.waves().startNextWave(0);
                })
                .thenWaitUntil(() -> h.assertTrue(probes[0].getHealth() < probes[0].getMaxHealth(), "первая поперечная полоса ударила"))
                .thenExecute(() -> h.assertTrue(probes[1].getHealth() == probes[1].getMaxHealth(), "вторая полоса ещё безопасна"))
                .thenWaitUntil(() -> {
                    probes[1].setPos(second);
                    probes[1].setDeltaMovement(Vec3.ZERO);
                    h.assertTrue(probes[1].getHealth() < probes[1].getMaxHealth(), "продольная полоса ударила позже");
                })
                .thenExecute(() -> {
                    h.assertTrue(probes[2].getHealth() == probes[2].getMaxHealth(), "центр остаётся доступен");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 500, batch = "gallery_bell_triggers")
    public static void ringerAndHammerTriggerOssuaryBells(GameTestHelper h) {
        h.runAfterDelay(20, () -> checkBellTriggers(h));
    }

    private static void checkBellTriggers(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:bone_gallery"));
        p.getAbilities().invulnerable = true;
        var bells = run.layout().extra().hazards().stream().filter(hazard -> "bell".equals(hazard.type())).toList();
        int[] first = bells.getFirst().pos(), second = bells.getLast().pos();
        BlockPos a = run.center().offset(first[0], 4, first[1]);
        BlockPos b = run.center().offset(second[0], 4, second[1]);
        var state = com.razlom.block.DecorAnchorBlock.OPEN;
        var ringer = ModRegistry.GRAVE_RINGER.get().create(run.level());
        Vec3 secondFoot = ArenaBuilder.standPos(run.center(), second[0], second[1]);
        Vec3 firstFoot = ArenaBuilder.standPos(run.center(), first[0], first[1]);
        var strike = new AttackShape.Circle(firstFoot.x, firstFoot.y, firstFoot.z, 2.5f);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "Галерея загружена"))
                .thenExecute(() -> run.waves().startNextWave(0))
                .thenWaitUntil(() -> h.assertTrue(run.waves().state() == WaveController.State.FIGHT, "волна идёт"))
                .thenExecute(() -> {
                    ringer.setPos(secondFoot);
                    ringer.core().runId = run.id();
                    run.level().addFreshEntity(ringer);
                    ringer.core().beginWindup(new AttackShape.Circle(firstFoot.x, firstFoot.y, firstFoot.z, 1),
                            4, Messages.STYLE_RUNE);
                })
                .thenWaitUntil(() -> h.assertTrue(run.level().getBlockState(b).getValue(state),
                        "удар Звонаря раскачивает ближайший колокол"))
                .thenExecute(() -> {
                    ringer.discard();
                    run.hazards().onStrike(p, strike);
                    h.assertFalse(run.level().getBlockState(a).getValue(state), "предупреждения не перекрываются");
                })
                .thenWaitUntil(() -> h.assertFalse(run.level().getBlockState(b).getValue(state), "колокол снова неподвижен"))
                .thenExecuteAfter(18, () -> {
                    run.hazards().onStrike(p, strike);
                    h.assertTrue(run.level().getBlockState(a).getValue(state), "финишер игрока запускает первый колокол");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 240, batch = "late_bone_gallery")
    public static void lateGalleryStartsWithMoreEnemies(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry"));
        RunManager.advance(run, 1);
        RunManager.advance(run, 0);
        RunManager.advance(run, 1);
        h.assertTrue(run.stats().rooms == 4 && run.layout().id().equals("razlom:bone_gallery"), "Галерея в четвёртой комнате");
        h.assertTrue(run.layout().extra().encounterForRoom(4).stream()
                .map(w -> w.enemies().values().stream().mapToInt(Integer::intValue).sum())
                .toList().equals(List.of(6, 7, 8)), "поздняя Галерея усиливает все три волны");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.waves().fighting()
                        && run.waves().aliveEntities().size() == run.waves().plannedCount(0), "поздняя первая волна появилась"))
                .thenExecute(() -> {
                    var warden = ModRegistry.GRAVE_WARDEN.get().create(run.level());
                    warden.setPos(run.arenaCenter());
                    warden.setYRot(0);
                    Vec3 front = warden.position().add(0, 0, 2);
                    h.assertTrue(warden.directionalMultiplier(front, false) == 0, "элита держит щит спереди");
                    warden.core().setPhase(com.razlom.entity.EnemyCore.RECOVER, 26);
                    h.assertTrue(warden.directionalMultiplier(front, false) == 1, "после замаха щит открыт");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 480, batch = "gallery_enemy_attacks")
    public static void galleryEnemyAttacks(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:bone_gallery"));
        Vec3 c = run.arenaCenter();
        var ringer = ModRegistry.GRAVE_RINGER.get().create(run.level());
        var frost = ModRegistry.FROST_ARCHER.get().create(run.level());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "Галерея загружена"))
                .thenExecute(() -> {
                    p.teleportTo(c.x, c.y, c.z);
                    p.setHealth(20);
                    ringer.setPos(c.add(0, 0, 4));
                    ringer.core().runId = run.id();
                    ringer.applyConfigStats();
                    run.level().addFreshEntity(ringer);
                })
                .thenWaitUntil(() -> h.assertTrue(ringer.core().phase() == com.razlom.entity.EnemyCore.WINDUP, "звонарь начал замах"))
                .thenExecute(() -> {
                    h.assertTrue(ringer.core().shape instanceof AttackShape.Circle circle
                            && circle.center().distanceToSqr(c) < 0.1, "звон предупреждает о круге на исходной позиции");
                    p.teleportTo(c.x + 5, c.y, c.z);
                })
                .thenWaitUntil(() -> h.assertTrue(ringer.core().phase() == com.razlom.entity.EnemyCore.RECOVER, "звон завершился"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == 20, "из круга можно уйти");
                    ringer.discard();
                    p.teleportTo(c.x, c.y, c.z);
                    frost.setPos(c.add(-5, 0, 0));
                    frost.core().runId = run.id();
                    frost.applyConfigStats();
                    run.level().addFreshEntity(frost);
                })
                .thenWaitUntil(() -> h.assertTrue(frost.core().phase() == com.razlom.entity.EnemyCore.WINDUP, "стрелок начал замах"))
                .thenExecute(() -> h.assertTrue(frost.core().shape instanceof AttackShape.Line line && line.halfWidth() > 0.7f,
                        "элитный выстрел показывает широкую полосу"))
                .thenWaitUntil(() -> h.assertTrue(frost.core().phase() == com.razlom.entity.EnemyCore.RECOVER, "выстрел завершился"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() < 20 && p.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN),
                            "попадание наносит урон и замедляет");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, batch = "foundry_routing")
    public static void foundryVariantsAndMirror(GameTestHelper h) {
        var west = RoomLayout.Loader.get("razlom:foundry");
        var east = RoomLayout.Loader.get("razlom:foundry_reverse");
        h.assertTrue(west != null && east != null && !west.extra().start() && !east.extra().start(), "обе Литейные отдельно от старта");
        for (String prev : List.of("razlom:arena_01", "razlom:foundry_yard")) {
            h.assertTrue(RoomLayout.Loader.get(prev).extra().next().containsAll(List.of(west.id(), east.id())), "оба варианта доступны после " + prev);
        }
        var mirrored = west.mirrored();
        h.assertTrue(mirrored.extra().encounter().get(0).pattern().equals("east") && mirrored.extra().encounter().get(1).pattern().equals("west"), "зеркало меняет порядок сторон");
        h.assertTrue(mirrored.extra().hazards().get(0).pos()[0] == -west.extra().hazards().get(0).pos()[0], "зеркало меняет урны");
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 220, batch = "healing_drop")
    public static void healingOrbActualDeathAndPickup(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        com.razlom.entity.HealingOrb[] orb = new com.razlom.entity.HealingOrb[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "комната готова"))
                .thenExecute(() -> {
                    p.teleportTo(c.x + 6, c.y, c.z);
                    double chance = RazlomConfig.HEAL_ORB_CHANCE.get();
                    try {
                        RazlomConfig.HEAL_ORB_CHANCE.set(1.0);
                        CoalImp enemy = spawnSoul(run, c); enemy.setNoAi(true);
                        com.razlom.combat.Damage.playerHits(p, enemy, 1000, com.razlom.combat.Damage.Kind.STRIKE, p.position(), false, true, 0, 0);
                    } finally { RazlomConfig.HEAL_ORB_CHANCE.set(chance); }
                })
                .thenWaitUntil(() -> h.assertTrue(run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner()).size() == 1, "реальное убийство создало одну сферу"))
                .thenExecute(() -> {
                    orb[0] = run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner()).get(0);
                    p.teleportTo(c.x, c.y, c.z); p.setHealth(p.getMaxHealth());
                })
                .thenExecuteAfter(4, () -> {
                    h.assertFalse(orb[0].isRemoved(), "при полном здоровье сфера остаётся");
                    p.setHealth(p.getMaxHealth() - 1);
                })
                .thenWaitUntil(() -> h.assertTrue(orb[0].isRemoved(), "сфера подобрана раненым владельцем"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == p.getMaxHealth(), "лечение ограничено максимальным HP");
                    p.setHealth(10);
                })
                .thenExecuteAfter(4, () -> {
                    h.assertTrue(p.getHealth() == 10, "сфера не лечит повторно");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 220, batch = "healing_limits")
    public static void healingOrbChanceOwnerAndCleanup(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel(); p.setGameMode(GameType.SURVIVAL);
        ServerPlayer other = h.makeMockServerPlayerInLevel(); other.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        com.razlom.entity.HealingOrb[] orb = new com.razlom.entity.HealingOrb[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "комната готова"))
                .thenExecute(() -> {
                    p.teleportTo(c.x + 6, c.y, c.z); other.teleportTo(c.x, c.y, c.z); other.setHealth(10);
                    double chance = RazlomConfig.HEAL_ORB_CHANCE.get();
                    try {
                        RazlomConfig.HEAL_ORB_CHANCE.set(0.0);
                        var enemy = spawnSoul(run, c); enemy.setNoAi(true);
                        com.razlom.entity.HealingOrb.tryDrop(run, enemy);
                        h.assertTrue(run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner()).isEmpty(), "шанс 0 отключает выпадение");
                        RazlomConfig.HEAL_ORB_CHANCE.set(1.0);
                        run.setModifier(Run.Modifier.SILENCE);
                        com.razlom.entity.HealingOrb.tryDrop(run, enemy);
                        h.assertTrue(run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner()).isEmpty(), "Тишина запрещает выпадение");
                        run.setModifier(null);
                        enemy.kill(); // административное удаление не выдаёт лечение
                    } finally { RazlomConfig.HEAL_ORB_CHANCE.set(chance); }
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner()).isEmpty(), "/kill не выдаёт сферу");
                    orb[0] = ModRegistry.HEALING_ORB.get().create(run.level());
                    orb[0].runId = run.id(); orb[0].room = run.stats().rooms; orb[0].setPos(c.x, c.y + 0.25, c.z);
                    run.level().addFreshEntity(orb[0]);
                })
                .thenExecuteAfter(4, () -> {
                    h.assertTrue(other.getHealth() == 10 && !orb[0].isRemoved(), "другой игрок не подбирает лечение чужого забега");
                    p.teleportTo(c.x, c.y, c.z); p.setHealth(10);
                    run.setModifier(Run.Modifier.SILENCE);
                })
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(p.getHealth() == 10 && !orb[0].isRemoved(), "Тишина запрещает подбор");
                    run.setModifier(null);
                })
                .thenWaitUntil(() -> h.assertTrue(orb[0].isRemoved(), "владелец подбирает после снятия Тишины"))
                .thenExecute(() -> {
                    h.assertTrue(Math.abs(p.getHealth() - 14) < 0.001, "сфера лечит на 4 HP");
                    p.teleportTo(c.x + 6, c.y, c.z);
                    double chance = RazlomConfig.HEAL_ORB_CHANCE.get();
                    try {
                        RazlomConfig.HEAL_ORB_CHANCE.set(1.0);
                        var enemy = spawnSoul(run, c);
                        enemy.setNoAi(true);
                        for (int drop = 0; drop < 2; drop++) {
                            com.razlom.entity.HealingOrb.tryDrop(run, enemy);
                            var drops = run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner());
                            h.assertTrue(drops.size() == 1, "сфера появилась в пределах лимита");
                            drops.getFirst().discard();
                        }
                        com.razlom.entity.HealingOrb.tryDrop(run, enemy);
                        h.assertTrue(run.level().getEntitiesOfClass(com.razlom.entity.HealingOrb.class, run.arenaInner()).isEmpty(),
                                "убранные сферы тоже учитываются в лимите комнаты");
                    } finally { RazlomConfig.HEAL_ORB_CHANCE.set(chance); }
                    orb[0] = ModRegistry.HEALING_ORB.get().create(run.level()); orb[0].runId = run.id(); orb[0].room = run.stats().rooms;
                    orb[0].setPos(c.x, c.y + 0.25, c.z); run.level().addFreshEntity(orb[0]);
                })
                .thenExecuteAfter(2, () -> RunManager.advance(run, 0))
                .thenWaitUntil(() -> h.assertTrue(orb[0].isRemoved(), "сфера не переносится в следующую комнату"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH)).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 240, batch = "archer_attack")
    public static void archerWarnsHitsAndCanBeDodged(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel(); p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        com.razlom.entity.SoulArcher[] enemy = new com.razlom.entity.SoulArcher[1];
        float[] hp = new float[1];
        h.startSequence().thenExecuteAfter(65, () -> p.teleportTo(c.x, c.y, c.z))
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "комната готова"))
                .thenExecute(() -> {
                    enemy[0] = ModRegistry.SOUL_ARCHER.get().create(run.level()); enemy[0].core().runId = run.id();
                    enemy[0].applyConfigStats(); enemy[0].setPos(c.x - 5, c.y, c.z); run.level().addFreshEntity(enemy[0]); hp[0] = p.getHealth();
                })
                .thenWaitUntil(() -> h.assertTrue(enemy[0].core().phase() == com.razlom.entity.EnemyCore.WINDUP, "стрелок показал прицел"))
                .thenExecute(() -> h.assertTrue(enemy[0].core().shape instanceof AttackShape.Line && p.getHealth() == hp[0], "нет урона до конца замаха"))
                .thenWaitUntil(() -> h.assertTrue(enemy[0].core().phase() == com.razlom.entity.EnemyCore.RECOVER, "выстрел завершён"))
                .thenExecute(() -> {
                    h.assertTrue(Math.abs(hp[0] - p.getHealth() - com.razlom.entity.SoulArcher.SHOT_DAMAGE * Run.damageForRoom(1)) < 0.01, "реальный выстрел использует усиленный урон комнаты");
                    p.teleportTo(c.x, c.y, c.z); hp[0] = p.getHealth();
                })
                .thenWaitUntil(() -> h.assertTrue(enemy[0].core().phase() == com.razlom.entity.EnemyCore.WINDUP, "следующий прицел"))
                .thenExecute(() -> p.teleportTo(c.x, c.y, c.z + 4))
                .thenWaitUntil(() -> h.assertTrue(enemy[0].core().phase() == com.razlom.entity.EnemyCore.RECOVER, "второй выстрел завершён"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == hp[0], "от зафиксированной линии можно уйти в сторону");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 450, batch = "archer_cover")
    public static void archerDoesNotShootThroughCover(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel(); p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p); Vec3 c = run.arenaCenter();
        com.razlom.entity.SoulArcher[] enemy = new com.razlom.entity.SoulArcher[1]; float[] hp = new float[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "комната готова"))
                .thenExecute(() -> {
                    p.teleportTo(c.x, c.y, c.z);
                    enemy[0] = ModRegistry.SOUL_ARCHER.get().create(run.level()); enemy[0].core().runId = run.id();
                    enemy[0].setPos(c.x - 5, c.y, c.z); enemy[0].applyConfigStats(); run.level().addFreshEntity(enemy[0]); hp[0] = p.getHealth();
                })
                .thenWaitUntil(() -> h.assertTrue(enemy[0].core().phase() == com.razlom.entity.EnemyCore.WINDUP, "замах начался"))
                .thenExecute(() -> {
                    for (int y = 0; y < 4; y++) for (int z = -1; z <= 1; z++) run.level().setBlock(BlockPos.containing(c.add(-3, y, z)), net.minecraft.world.level.block.Blocks.BLACKSTONE.defaultBlockState(), 3);
                })
                .thenWaitUntil(() -> h.assertTrue(enemy[0].core().phase() == com.razlom.entity.EnemyCore.RECOVER, "выстрел в укрытие"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == hp[0], "новое укрытие останавливает попадание");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    // ------------------------------------------------------------------ смена волн

    @GameTest(template = T, batch = "boon_upgrade_logic")
    public static void duplicateUpgradesSingleBoon(GameTestHelper h) {
        var loadout = new com.razlom.boon.Loadout();
        var passive = BoonRegistry.get("razlom:kindling");
        loadout.add(passive, com.razlom.boon.BoonRarity.RARE);
        loadout.add(passive, com.razlom.boon.BoonRarity.COMMON);
        h.assertTrue(loadout.all().size() == 1 && loadout.get(passive.id()).level() == 2, "дубликат пассивного дара повышает уровень без второй записи");
        h.assertTrue(loadout.get(passive.id()).rarity() == com.razlom.boon.BoonRarity.RARE, "редкость не понижается");
        h.assertTrue(Math.abs(loadout.get(passive.id()).multiplier() - 1.56) < 0.001, "уровень и редкость совместно усиливают дар");
        for (int i = 0; i < 10; i++) loadout.add(passive, com.razlom.boon.BoonRarity.COMMON);
        h.assertTrue(loadout.get(passive.id()).level() == com.razlom.boon.Loadout.MAX_LEVEL && loadout.all().size() == 1, "максимум 5 уровней без копий");
        var slot = BoonRegistry.get("razlom:ash_step");
        loadout.add(slot, com.razlom.boon.BoonRarity.COMMON);
        loadout.add(slot, com.razlom.boon.BoonRarity.COMMON);
        h.assertTrue(loadout.get(slot.id()).level() == 2 && loadout.all().size() == 2, "слотовые дары тоже усиливаются");
        h.succeed();
    }

    @GameTest(template = T, batch = "boon_duplicate_roll")
    public static void duplicateOfferChanceAndCap(GameTestHelper h) {
        double before = RazlomConfig.BOON_DUPLICATE_CHANCE.get();
        try {
            var loadout = new com.razlom.boon.Loadout();
            var def = BoonRegistry.get("razlom:ash_step");
            loadout.add(def, com.razlom.boon.BoonRarity.EPIC);
            var rng = net.minecraft.util.RandomSource.create(72);
            RazlomConfig.BOON_DUPLICATE_CHANCE.set(1.0);
            var offer = com.razlom.boon.BoonOffers.roll(loadout, null, rng);
            h.assertTrue(offer.stream().filter(o -> o.def().id().equals(def.id())).count() == 1, "не больше одного дубликата в предложении");
            h.assertTrue(offer.stream().filter(o -> o.def().id().equals(def.id())).allMatch(o -> o.rarity() == com.razlom.boon.BoonRarity.EPIC), "усиление не понижает эпическую редкость");
            RazlomConfig.BOON_DUPLICATE_CHANCE.set(0.0);
            h.assertTrue(com.razlom.boon.BoonOffers.roll(loadout, null, rng).stream().noneMatch(o -> loadout.has(o.def().id())), "шанс 0 отключает дубликаты");
            RazlomConfig.BOON_DUPLICATE_CHANCE.set(1.0);
            for (int i = 1; i < com.razlom.boon.Loadout.MAX_LEVEL; i++) loadout.add(def, com.razlom.boon.BoonRarity.COMMON);
            h.assertTrue(com.razlom.boon.BoonOffers.roll(loadout, null, rng).stream().noneMatch(o -> o.def().id().equals(def.id())), "дар максимального уровня не предлагается как дубликат");
        } finally { RazlomConfig.BOON_DUPLICATE_CHANCE.set(before); }
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 100, batch = "boon_upgrade_effect")
    public static void upgradeChangesActualEffect(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        var def = com.razlom.boon.BoonDef.parse("test:healing", com.google.gson.JsonParser.parseString("{\"school\":\"soul\",\"slot\":\"passive\",\"rules\":[{\"event\":\"hit\",\"effects\":[{\"type\":\"heal\",\"amount\":5}]}]}").getAsJsonObject());
        run.loadout().add(def, com.razlom.boon.BoonRarity.COMMON);
        run.loadout().add(def, com.razlom.boon.BoonRarity.COMMON);
        p.setHealth(10);
        com.razlom.boon.BoonEvents.fire(p, com.razlom.boon.BoonEvent.HIT, null, p.position());
        h.assertTrue(Math.abs(p.getHealth() - 16) < 0.001, "дар уровня 2 реально лечит на 6 вместо 5");
        RunManager.endRun(run, RunManager.EndReason.DEATH);
        h.succeed();
    }

    @GameTest(template = T, batch = "boon_upgrade_codec")
    public static void upgradeOfferRoundTrip(GameTestHelper h) {
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            var entry = new Messages.OfferEntry("razlom:storm_stride", (byte) 1, "", "minecraft:lightning_rod",
                    (byte) 2, (byte) 1, 3, 1.82, true, "razlom.bow.short");
            var offer = new Messages.BoonOffer(List.of(entry), 18, 0, 20);
            Messages.BoonOffer.CODEC.encode(buf, offer);
            h.assertTrue(Messages.BoonOffer.CODEC.decode(buf).equals(offer), "уровень, сила, признак усиления и оружие передаются клиенту");
        } finally { buf.release(); }
        h.succeed();
    }

    @GameTest(template = T, batch = "room_growth")
    public static void gradualRoomDifficulty(GameTestHelper h) {
        h.assertTrue(Math.abs(Run.healthForRoom(1) - 1.25) < 0.001 && Math.abs(Run.damageForRoom(1) - 1.2) < 0.001, "враги сильнее уже в первой комнате");
        h.assertTrue(Math.abs(Run.healthForRoom(2) - 1.45) < 0.001 && Math.abs(Run.damageForRoom(2) - 1.332) < 0.001, "рост идёт с каждой комнаты");
        h.assertTrue(Math.abs(Run.healthForRoom(6) - 2.25) < 0.001 && Math.abs(Run.damageForRoom(6) - 1.86) < 0.001, "к шестой комнате HP x2,25, урон x1,86");
        h.assertTrue(Run.healthForRoom(100) == Run.healthForRoom(6), "множитель ограничен шестой комнатой");
        for (int room = 2; room <= Run.FLOOR_ROOMS; room++) {
            h.assertTrue(Run.attackTempoForRoom(room) > Run.attackTempoForRoom(room - 1), "атаки учащаются в каждой комнате");
        }
        h.succeed();
    }

    @GameTest(template = T, batch = "soul_geometry")
    public static void soulContactGeometry(GameTestHelper h) {
        CoalImp soul = ModRegistry.COAL_IMP.get().create(h.getLevel());
        AABB player = new AABB(2.7, 0, -0.3, 3.3, 1.8, 0.3);
        h.assertFalse(soul.leapTouches(player, Vec3.ZERO, new Vec3(0.6, 0.25, 0)), "игрок в конце телеграфа ещё не задет первым шагом");
        h.assertTrue(soul.leapTouches(player, new Vec3(2.4, 0.3, 0), new Vec3(3, 0.2, 0)), "контакт телом во время прыжка");
        h.assertTrue(soul.leapTouches(new AABB(1.2, 0, -0.3, 1.8, 1.8, 0.3), Vec3.ZERO, new Vec3(3, 0, 0)), "быстрый шаг не пролетает сквозь игрока");
        h.assertFalse(soul.leapTouches(new AABB(-0.3, 0, 2.7, 0.3, 1.8, 3.3), Vec3.ZERO, new Vec3(3, 0, 3)), "пустой угол диагонального охвата не наносит урон");
        h.assertFalse(soul.leapTouches(player.move(0, 5, 0), Vec3.ZERO, new Vec3(3, 0, 0)), "игрок выше траектории не задет");
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 220, batch = "soul_contact")
    public static void soulDamageFollowsBody(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        CoalImp[] soul = new CoalImp[1];
        float[] hp = new float[1];
        h.startSequence()
                .thenExecuteAfter(65, () -> p.teleportTo(c.x, c.y, c.z))
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> {
                    soul[0] = spawnSoul(run, c.add(-2.8, 0, 0));
                    hp[0] = p.getHealth();
                })
                .thenWaitUntil(() -> h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.WINDUP, "душа предупреждает о прыжке"))
                .thenWaitUntil(() -> h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.ACTIVE, "прыжок начался"))
                .thenExecute(() -> h.assertTrue(p.getHealth() == hp[0], "в конце линии нет урона до реального контакта"))
                .thenWaitUntil(() -> h.assertTrue(p.getHealth() < hp[0], "движущаяся душа столкнулась с игроком"))
                .thenWaitUntil(() -> h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.RECOVER, "после прыжка есть окно для ответа"))
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(Math.abs(p.getHealth() - (hp[0] - RazlomConfig.balance(RazlomConfig.IMP_DAMAGE, 5) * Run.damageForRoom(run.stats().rooms, soul[0]))) < 0.001, "один прыжок наносит урон ровно один раз");
                    h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.RECOVER, "душа ещё восстанавливается");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 220, batch = "soul_wall")
    public static void soulLeapStoppedByWall(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        CoalImp[] soul = new CoalImp[1];
        float[] hp = new float[1];
        h.startSequence().thenExecuteAfter(65, () -> p.teleportTo(c.x, c.y, c.z))
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> { soul[0] = spawnSoul(run, c.add(-2.8, 0, 0)); hp[0] = p.getHealth(); })
                .thenWaitUntil(() -> h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.WINDUP, "замах начат с прямой видимостью"))
                .thenExecute(() -> {
                    for (int z = -1; z <= 1; z++) for (int y = 1; y <= 3; y++) run.level().setBlock(run.center().offset(-1, y, z),
                            net.minecraft.world.level.block.Blocks.BLACKSTONE.defaultBlockState(), ArenaBuilder.FLAGS);
                })
                .thenWaitUntil(() -> h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.RECOVER, "душа закончила прыжок в стену"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == hp[0], "телеграф за стеной не наносит урон сквозь препятствие");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 220, batch = "soul_immunity")
    public static void blockedSoulContactNotRetried(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        CoalImp[] soul = new CoalImp[1];
        float[] hp = new float[1];
        h.startSequence().thenExecuteAfter(65, () -> p.teleportTo(c.x, c.y, c.z))
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> {
                    p.getAbilities().invulnerable = true;
                    soul[0] = spawnSoul(run, c.add(-1, 0, 0)); hp[0] = p.getHealth();
                })
                .thenWaitUntil(() -> h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.ACTIVE, "контакт в начале прыжка"))
                .thenExecute(() -> p.getAbilities().invulnerable = false)
                .thenWaitUntil(() -> h.assertTrue(soul[0].core().phase() == com.razlom.entity.EnemyCore.RECOVER, "прыжок завершён"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == hp[0], "погашенный неуязвимостью контакт не повторяется тем же прыжком");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static CoalImp spawnSoul(Run run, Vec3 pos) {
        CoalImp soul = ModRegistry.COAL_IMP.get().create(run.level());
        soul.moveTo(pos.x, pos.y, pos.z);
        soul.applyConfigStats();
        soul.core().runId = run.id();
        soul.core().cooldown = 0;
        run.level().addFreshEntity(soul);
        return soul;
    }

    @GameTest(template = T, timeoutTicks = 500, batch = "soul_pack")
    public static void soulAttackSlots(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        CoalImp[] souls = new CoalImp[3];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> {
                    for (int i = 0; i < 3; i++) { souls[i] = spawnSoul(run, run.arenaCenter().add(i, 0, 0)); souls[i].setNoAi(true); }
                })
                .thenWaitUntil(() -> h.assertTrue(run.level().getEntitiesOfClass(CoalImp.class, run.arenaInner()).size() == 3, "все души в мире"))
                .thenExecute(() -> {
                    h.assertTrue(run.trySoulAttack(souls[0]), "первая атака разрешена");
                    souls[0].core().setPhase(com.razlom.entity.EnemyCore.WINDUP, 100);
                    h.assertFalse(run.trySoulAttack(souls[1]), "синхронный второй старт запрещён");
                })
                .thenExecuteAfter(Run.SOUL_ATTACK_SPACING, () -> {
                    h.assertTrue(run.trySoulAttack(souls[1]), "через 0,3 с вторая атака разрешена");
                    souls[1].core().setPhase(com.razlom.entity.EnemyCore.ACTIVE, 100);
                })
                .thenExecuteAfter(Run.SOUL_ATTACK_SPACING, () -> {
                    h.assertFalse(run.trySoulAttack(souls[2]), "третья атака запрещена, пока заняты оба места");
                    souls[0].core().setPhase(com.razlom.entity.EnemyCore.RECOVER, 100);
                    h.assertTrue(run.trySoulAttack(souls[2]), "восстановление освобождает место");
                    souls[2].core().setPhase(com.razlom.entity.EnemyCore.WINDUP, 100);
                    souls[1].discard();
                    souls[0].core().setPhase(com.razlom.entity.EnemyCore.MOVE, 0);
                })
                .thenExecuteAfter(Run.SOUL_ATTACK_SPACING, () -> {
                    h.assertTrue(run.trySoulAttack(souls[0]), "удалённая душа не удерживает место атаки");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, batch = "hud_codec")
    public static void hudRoomRoundTrip(GameTestHelper h) {
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            var original = new Messages.Hud(2, 4, 0, false, 1, 3, 5, 20, List.of(new Messages.BoonIcon("razlom:ash_step", (byte) 1, (byte) 2, "minecraft:campfire", 2, 1.56)), "smoke", 4, 6, 0);
            Messages.Hud.CODEC.encode(buf, original);
            h.assertTrue(Messages.Hud.CODEC.decode(buf).equals(original), "номер комнаты и лимит этажа проходят сетевой кодек");
        } finally { buf.release(); }
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 300, batch = "waves")
    public static void wavesAdvance(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int x = 1; x <= 7; x++) for (int z = 1; z <= 7; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 spawn = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 4)));
        List<String> cleared = new ArrayList<>();
        WaveController.Host host = new WaveController.Host() {
            public ServerLevel level() { return level; }
            public long runId() { return 0; }
            public List<Vec3> spawnPoints() { return List.of(spawn); }
            public double enemyHealthMultiplier() { return 1.16; }
            public void fx(Messages.Fx fx) {}
            public void onWaveCleared(int wave, boolean last) { cleared.add(wave + (last ? "L" : "")); }
        };
        WaveController wc = new WaveController(host, List.of(Map.of("imp", 2), Map.of("founder", 1)));
        h.onEachTick(wc::tick);
        wc.startNextWave(0);
        int tele = RazlomConfig.ticks(RazlomConfig.SPAWN_TELEGRAPH);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(wc.aliveEntities().size() == 2, "волна 1: ждём 2 беса"))
                .thenExecute(() -> {
                    h.assertTrue(wc.state() == WaveController.State.FIGHT, "состояние FIGHT");
                    h.assertTrue(wc.aliveEntities().stream().allMatch(e -> e instanceof CoalImp), "в волне 1 только бесы");
                    h.assertTrue(wc.aliveEntities().stream().allMatch(e -> Math.abs(((net.minecraft.world.entity.LivingEntity)e).getMaxHealth() - RazlomConfig.balance(RazlomConfig.IMP_HEALTH, 20) * 1.16) < 0.001), "реальный спавн учитывает множитель здоровья комнаты");
                    wc.aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(cleared.equals(List.of("0")), "волна 1 зачищена: " + cleared))
                .thenExecute(() -> {
                    h.assertTrue(wc.state() == WaveController.State.CLEARED, "после волны 1 — CLEARED, ждём продолжения");
                    wc.startNextWave(0);
                    h.assertTrue(wc.wave() == 1, "номер волны 2");
                })
                .thenExecuteAfter(tele + 2, () -> {
                    h.assertTrue(wc.aliveEntities().size() == 1 && wc.aliveEntities().get(0) instanceof Founder, "волна 2: литейщик");
                    wc.aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(cleared.equals(List.of("0", "1L")), "последняя волна: " + cleared))
                .thenExecute(() -> h.assertTrue(wc.state() == WaveController.State.DONE, "DONE"))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ заряды рывка

    @GameTest(template = T, batch = "logic")
    public static void dashCharges(GameTestHelper h) {
        DashCharges d = new DashCharges(2, 24);
        h.assertTrue(d.tryConsume() && d.tryConsume(), "два заряда");
        h.assertFalse(d.tryConsume(), "третьего нет");
        for (int i = 0; i < 12; i++) d.tick();
        h.assertTrue(d.charges() == 0 && d.progress() == 12, "копится первый");
        for (int i = 0; i < 12; i++) d.tick();
        h.assertTrue(d.charges() == 1 && d.progress() == 0, "через 1,2 с — один заряд");
        for (int i = 0; i < 6; i++) d.tick();
        h.assertTrue(d.tryConsume(), "рывок");
        h.assertTrue(d.progress() == 6, "новый рывок не сбрасывает таймер копящегося заряда");
        for (int i = 0; i < 18; i++) d.tick();
        h.assertTrue(d.charges() == 1, "заряд пришёл через 24 тика от предыдущего, а не от рывка");
        for (int i = 0; i < 24; i++) d.tick();
        h.assertTrue(d.charges() == 2 && d.progress() == 0, "восстанавливаются по одному, по очереди; на максимуме таймер стоит");
        d.restore(5);
        h.assertTrue(d.charges() == 2, "не больше максимума");
        h.succeed();
    }

    // ------------------------------------------------------------------ телеграф = зона урона

    @GameTest(template = T, timeoutTicks = 150, batch = "logic")
    public static void telegraphMatchesDamageShape(GameTestHelper h) {
        List<AttackShape> shapes = List.of(
                new AttackShape.Circle(0, 64, 0, 3f),
                new AttackShape.Circle(10, 64, 10, 1.5f),
                new AttackShape.Arc(0, 64, 0, 37f, 120f, 3.5f),
                new AttackShape.Line(0, 64, 0, 3, 2, 0.7f));
        for (AttackShape s : shapes) {
            List<Vec3> pts = s.telegraphPoints(0.3);
            h.assertTrue(!pts.isEmpty(), "у фигуры есть точки телеграфа");
            for (Vec3 p : pts) {
                h.assertTrue(s.contains(p.x, p.y, p.z), "точка телеграфа вне зоны урона: " + s + " " + p);
                h.assertTrue(s.hits(new AABB(p.x - 0.01, p.y, p.z - 0.01, p.x + 0.01, p.y + 1.8, p.z + 0.01)),
                        "хитбокс в точке телеграфа не получает урон: " + s);
            }
        }
        AttackShape.Circle c = new AttackShape.Circle(0, 64, 0, 3f);
        h.assertFalse(c.hits(new AABB(3.4, 64, -0.3, 4.0, 65.8, 0.3)), "хитбокс за кругом не задет");
        h.assertTrue(c.hits(new AABB(2.8, 64, -0.3, 3.4, 65.8, 0.3)), "хитбокс на краю круга задет");
        AttackShape.Arc a = new AttackShape.Arc(0, 64, 0, 0f, 120f, 3.5f); // yaw 0 = +Z
        h.assertTrue(a.hits(new AABB(-0.3, 64, 2.0, 0.3, 65.8, 2.6)), "спереди дуги — попадание");
        h.assertFalse(a.hits(new AABB(-0.3, 64, -2.6, 0.3, 65.8, -2.0)), "сзади дуги — мимо");

        // проверка на настоящем враге: литейщик бьёт по кругу, урон получает тот, кто в фигуре
        ServerPlayer inside = h.makeMockServerPlayerInLevel();
        ServerPlayer outside = h.makeMockServerPlayerInLevel();
        inside.setGameMode(GameType.SURVIVAL);
        outside.setGameMode(GameType.SURVIVAL);
        BlockPos fp = h.absolutePos(new BlockPos(4, 1, 4));
        Founder f = h.spawn(ModRegistry.FOUNDER.get(), new BlockPos(4, 1, 4));
        inside.teleportTo(fp.getX() + 2.0, fp.getY(), fp.getZ() + 0.5);
        outside.teleportTo(fp.getX() + 0.5, fp.getY(), fp.getZ() + 4.6);
        // у только что вошедшего игрока 3 с ванильной неуязвимости — ждём её окончания
        h.startSequence()
                .thenExecuteAfter(65, () -> {
                    AttackShape ring = new AttackShape.Circle(f.getX(), f.getY(), f.getZ(), 3f);
                    float hpIn = inside.getHealth(), hpOut = outside.getHealth();
                    f.core().resolve(ring, 8f);
                    h.assertTrue(inside.getHealth() == hpIn - 8f, "в круге: −8 (было " + hpIn + ", стало " + inside.getHealth() + ")");
                    h.assertTrue(outside.getHealth() == hpOut, "вне круга: без урона");
                    inside.discard();
                    outside.discard();
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ статусы

    @GameTest(template = T, timeoutTicks = 200, batch = "status")
    public static void statusStacks(GameTestHelper h) {
        CoalImp imp = h.spawn(ModRegistry.COAL_IMP.get(), new BlockPos(4, 1, 4));
        imp.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        imp.setHealth(200);
        for (int i = 0; i < 7; i++) imp.core().addBurn(1, null);
        h.assertTrue(imp.core().burnStacks() == RazlomConfig.BURN_MAX.get(), "Ожог: не больше 5 стаков");
        h.assertTrue(imp.core().burnTimer() == RazlomConfig.ticks(RazlomConfig.BURN_DURATION), "общий таймер обновлён");
        imp.core().addCharge(2, null);
        h.assertTrue(imp.core().chargeStacks() == 2, "Заряд: 2 стака");
        float before = imp.getHealth();
        imp.core().addCharge(1, null);
        h.assertTrue(imp.core().chargeStacks() == 0, "на 3-м стаке Заряд сбрасывается");
        h.assertTrue(before - imp.getHealth() == (float) RazlomConfig.CHARGE_DAMAGE.get().doubleValue(),
                "молния Заряда: урон 8, нанесено " + (before - imp.getHealth()));
        float afterLightning = imp.getHealth();
        h.startSequence()
                .thenExecuteAfter(25, () -> h.assertTrue(afterLightning - imp.getHealth() == 5f,
                        "Ожог: раз в секунду по 1 за стак (5), нанесено " + (afterLightning - imp.getHealth())))
                .thenExecuteAfter(RazlomConfig.ticks(RazlomConfig.BURN_DURATION) + 5, () -> {
                    h.assertTrue(imp.core().burnStacks() == 0, "таймер 3 с истёк — Ожог снят");
                    imp.discard();
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ /razlom room: забег в заданной раскладке

    @GameTest(template = T, timeoutTicks = 100, batch = "hub_return")
    public static void safeHubForEveryOutcome(GameTestHelper h) {
        ServerLevel level = h.getLevel().getServer().overworld();
        com.razlom.world.NecropolisHub.build(level);
        HubManager.buildSafety(level);
        BlockPos spawn = HubManager.SPAWN;
        BlockPos portal = com.razlom.world.NecropolisHub.MASK_PORTAL;
        h.assertTrue(spawn.equals(portal.south(7)) && !HubManager.isMaskEntrance(level, spawn), "появление перед маской");
        h.assertTrue(level.getBlockState(portal).is(ModRegistry.RIFT_PORTAL.get()), "разлом в маске построен");
        AABB walk = new AABB(spawn.getX() + 0.2, spawn.getY(), portal.getZ() + 0.2,
                spawn.getX() + 0.8, spawn.getY() + 1.8, spawn.getZ() + 0.8);
        h.assertTrue(level.noCollision(walk), "до маски можно дойти по прямой");
        for (BlockPos floor : BlockPos.betweenClosed(spawn.below(), portal.below())) {
            h.assertTrue(level.getBlockState(floor).isCollisionShapeFullBlock(level, floor), "ровный пол к разлому");
        }
        for (int side : new int[]{-1, 1}) {
            BlockPos approach = spawn.offset(side * 20, 0, 0);
            AABB walkToStation = new AABB(spawn.getX() + 0.2, spawn.getY(), spawn.getZ() + 0.2,
                    spawn.getX() + 0.8, spawn.getY() + 1.8, spawn.getZ() + 0.8).expandTowards(side * 20, 0, 0);
            h.assertTrue(level.noCollision(walkToStation), "прямой проход к боковой станции");
            h.assertTrue(BlockPos.betweenClosedStream(spawn.below(), approach.below())
                    .allMatch(b -> level.getBlockState(b).isCollisionShapeFullBlock(level, b)), "боковая станция на уровне двора");
        }
        h.assertTrue(HubManager.unsafeHubPosition(new Vec3(0, 63, 0)), "приземление на страховочное дно возвращает в хаб");
        h.assertFalse(HubManager.unsafeHubPosition(Vec3.atBottomCenterOf(HubManager.SPAWN)), "обычная точка появления безопасна");
        h.assertTrue(!level.getBlockState(new BlockPos(30, 70, 0)).getCollisionShape(level, new BlockPos(30, 70, 0)).isEmpty(), "боковая граница хаба непроходима");
        h.assertTrue(!level.getBlockState(new BlockPos(0, 62, 0)).isAir(), "под хабом есть страховочное дно");
        for (RunManager.EndReason reason : RunManager.EndReason.values()) {
            ServerPlayer p = h.makeMockServerPlayerInLevel();
            p.setGameMode(GameType.SURVIVAL);
            Run run = RunManager.startRunUnchecked(p);
            p.setDeltaMovement(new Vec3(1, -3, 1));
            p.fallDistance = 100;
            RunManager.endRun(run, reason);
            h.assertTrue(p.blockPosition().equals(HubManager.SPAWN), "исход " + reason + " возвращает в хаб");
            h.assertTrue(p.fallDistance == 0 && p.getDeltaMovement().equals(Vec3.ZERO), "падение и скорость сброшены");
            h.assertTrue(level.noCollision(p), "точка возврата свободна");
            h.assertTrue(level.getBlockState(HubManager.SPAWN.below()).isCollisionShapeFullBlock(level, HubManager.SPAWN.below()), "под игроком полный блок");
            h.getLevel().getServer().getPlayerList().remove(p);
        }
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 100, batch = "gate_passage")
    public static void gateWithoutJump(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry_yard"));
        assertOpenGate(h, run, p);
        ServerLevel level = run.level();
        BlockPos c = run.center();
        BlockPos portal = c.offset(0, 1, run.exits().getFirst()[1]);
        level.getBlockState(portal).entityInside(level, portal, p);
        h.assertTrue(isFoundry(run), "проход ведёт в Литейную");
        RunManager.endRun(run, RunManager.EndReason.DEATH);
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 240, batch = "final_gate")
    public static void finalGateWalkReturnsToHub(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry_yard"));
        run.stats().rooms = Run.FLOOR_ROOMS;
        run.rollDoors(false);
        h.assertTrue(run.finalExit(), "ворота последней комнаты");
        assertOpenGate(h, run, p);

        Vec3 approach = ArenaBuilder.standPos(run.center(), 0, run.exits().getFirst()[1] + 4);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "последняя комната загружена"))
                .thenExecute(() -> {
                    p.teleportTo(approach.x, approach.y, approach.z);
                    for (int step = 0; step < 24 && RunManager.get(p) != null; step++) {
                        p.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, 0, -0.2));
                    }
                    h.assertTrue(RunManager.get(p) == null && p.blockPosition().equals(HubManager.SPAWN),
                            "игрок пешком вошёл в портал и вернулся в хаб");
                }).thenSucceed();
    }

    @GameTest(template = T, batch = "gate_surface")
    public static void gateSurfacesDoNotOverlap(GameTestHelper h) {
        var gate = com.razlom.world.DecorModel.get("gate");
        for (boolean open : new boolean[]{false, true}) {
            record Plane(int axis, float value) {}
            Map<Plane, List<float[]>> planes = new java.util.HashMap<>();
            var mesh = gate.gateMesh(open);
            h.assertTrue(!mesh.isEmpty(), "ворота сохранили видимые поверхности");
            for (var patch : mesh) {
                int dir = patch.face().dir();
                int axis = dir < 2 ? 2 : dir < 4 ? 0 : 1;
                int u = axis == 0 ? 2 : 0;
                int v = axis == 1 ? 2 : 1;
                float[] from = patch.cube().from(), to = patch.cube().to();
                boolean reverseU = dir == 0 || dir == 2, reverseV = dir != 4;
                float[] rect = {
                        net.minecraft.util.Mth.lerp(reverseU ? 1 - patch.s1() : patch.s0(), from[u], to[u]),
                        net.minecraft.util.Mth.lerp(reverseV ? 1 - patch.t1() : patch.t0(), from[v], to[v]),
                        net.minecraft.util.Mth.lerp(reverseU ? 1 - patch.s0() : patch.s1(), from[u], to[u]),
                        net.minecraft.util.Mth.lerp(reverseV ? 1 - patch.t0() : patch.t1(), from[v], to[v])
                };
                float depth = dir == 1 || dir == 2 || dir == 4 ? to[axis] : from[axis];
                var neighbors = planes.computeIfAbsent(new Plane(axis, depth), key -> new ArrayList<>());
                for (float[] other : neighbors) {
                    float width = Math.min(rect[2], other[2]) - Math.max(rect[0], other[0]);
                    float height = Math.min(rect[3], other[3]) - Math.max(rect[1], other[1]);
                    h.assertFalse(width > 0.001f && height > 0.001f, "поверхности ворот не накладываются друг на друга");
                }
                neighbors.add(rect);
            }
        }
        h.succeed();
    }

    private static void assertOpenGate(GameTestHelper h, Run run, ServerPlayer p) {
        var level = run.level();
        int doorZ = run.exits().getFirst()[1];
        var anchor = run.center().offset(0, 1, doorZ + 1);
        var closed = level.getBlockState(anchor);
        var openProperty = com.razlom.block.DecorAnchorBlock.OPEN;
        h.assertTrue(closed.is(ModRegistry.DECOR_ANCHOR.get()) && !closed.getValue(openProperty),
                "до зачистки модель закрыта");
        var model = com.razlom.block.DecorAnchorBlock.model(closed);
        h.assertTrue(model.cubes(false).stream().anyMatch(cube -> "left_leaf".equals(cube.group())), "створка видна до боя");

        run.onWaveCleared(2, true);
        var opened = level.getBlockState(anchor);
        h.assertTrue(opened.is(ModRegistry.DECOR_ANCHOR.get()) && opened.getValue(openProperty), "якорь передал открытое состояние");
        var visible = model.cubes(opened.getValue(openProperty));
        h.assertTrue(visible.stream().noneMatch(cube -> "left_leaf".equals(cube.group()) || "right_leaf".equals(cube.group())),
                "открытая модель не рисует створки");
        h.assertTrue(visible.stream().noneMatch(cube -> cube.from()[0] < 24 && cube.to()[0] > -24
                        && cube.from()[1] < 48 && cube.to()[1] > 0),
                "видимый порог и центральные блоки убраны");
        h.assertTrue(visible.stream().anyMatch(cube -> "lintel".equals(cube.group())), "арка сохранена");
        for (int x = -1; x <= 1; x++) {
            assertLevelPath(h, run, p, new int[][]{{x, doorZ + 6}, {x, doorZ - 1}});
        }
    }

    @GameTest(template = T, timeoutTicks = 400, batch = "boon_actions")
    public static void rerollGoldAndDecline(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        p.getAbilities().invulnerable = true;
        Vec3 c = run.arenaCenter();
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(run.offerDebug(p).contains("orb=none"), "ждём сферу"))
                .thenExecute(() -> p.teleportTo(c.x, c.y, c.z))
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(p).contains("shown=true"), "выбор открыт"))
                .thenExecute(() -> {
                    int old = run.offerRevision();
                    run.boonAction(p, 1, old - 1);
                    h.assertTrue(run.stats().gold == 0, "устаревшее предложение не даёт золото");
                    p.teleportTo(c.x + 6, c.y, c.z);
                    run.boonAction(p, 1, old);
                    h.assertTrue(run.stats().gold == 0, "издалека нельзя обменять дар");
                    p.teleportTo(c.x, c.y, c.z);
                    run.boonAction(p, 0, old);
                    int current = run.offerRevision();
                    h.assertTrue(current > old && run.rerollsLeft() == 0, "один рерол потрачен, версия обновилась");
                    run.boonAction(p, 0, current);
                    h.assertTrue(run.offerRevision() == current, "второй рерол запрещён");
                    Messages.PickBoon.handle(new Messages.PickBoon(0, old), p);
                    h.assertTrue(run.loadout().all().isEmpty(), "старый клик после рерола отклонён");
                    run.boonAction(p, 1, current);
                    run.boonAction(p, 1, current);
                    h.assertTrue(run.stats().gold == Run.SKIP_BOON_GOLD && run.loadout().all().isEmpty(), "обмен даёт золото ровно один раз, без дара");
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size() == run.waves().plannedCount(0), "обмен запускает бой и спавнит первую волну"))
                .thenExecute(() -> { p.setHealth(10); run.waves().aliveEntities().forEach(Entity::kill); })
                .thenWaitUntil(() -> h.assertTrue(run.waves().wave() == 1 && run.waves().fighting(), "вторая волна без меню"))
                .thenExecute(() -> {
                    h.assertTrue(run.offerDebug(p).contains("orb=none") && p.getHealth() == 10, "без дара и лечения между волнами");
                    run.waves().aliveEntities().forEach(Entity::kill);
                })
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(p).contains("shown=true"), "новый выбор после комнаты"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == 10, "между волнами больше нет автоматического лечения");
                    h.assertTrue(run.rerollsLeft() == 0, "новая сфера той же комнаты не восстанавливает рерол");
                    int revision = run.offerRevision();
                    run.boonAction(p, 0, revision);
                    h.assertTrue(run.offerRevision() == revision, "рерол второго предложения отклонён после траты лимита");
                    run.boonAction(p, 2, run.offerRevision());
                    h.assertTrue(run.stats().gold == Run.SKIP_BOON_GOLD && run.loadout().all().isEmpty(), "отказ ничего не выдаёт");
                    h.assertTrue(run.offerDebug(p).contains("offer=null"), "отказ убирает сферу");
                })
                .thenExecute(() -> {
                    RunManager.advance(run, 0);
                    h.assertTrue(run.rerollsLeft() == 1, "следующая комната восстанавливает ровно один рерол");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 620, batch = "arena_controls")
    public static void arenaControlAndAutomaticNextWave(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        p.getAbilities().invulnerable = true;
        var level = run.level();
        var c = run.center();
        int relayX = run.layout().extra().hazards().stream().filter(hazard -> hazard.type().equals("relay"))
                .findFirst().orElseThrow().pos()[0];
        int side = Integer.signum(relayX);
        var control = c.offset(5 * side, 1, 5);
        var relay = c.offset(relayX, 1, 6);
        var lit = com.razlom.block.ArenaControlBlock.LIT;
        var probe = ModRegistry.COAL_IMP.get().create(level);
        long[] firstPulse = new long[1];
        h.assertTrue(level.getBlockState(control).is(ModRegistry.ARENA_CONTROL.get()), "якорь построен");
        h.startSequence().thenWaitUntil(() -> h.assertFalse(run.offerDebug(p).contains("orb=none"), "стартовый дар появился"))
                .thenExecute(() -> p.teleportTo(c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5))
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(p).contains("shown=true"), "стартовый дар открыт"))
                .thenExecute(() -> run.boonAction(p, 2, run.offerRevision()))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting(), "началась первая волна"))
                .thenExecute(() -> {
                    for (Entity enemy : run.waves().aliveEntities()) {
                        var mob = (net.minecraft.world.entity.Mob) enemy;
                        mob.setNoAi(true);
                        mob.teleportTo(c.getX() - 8, c.getY() + 1, c.getZ() + 7);
                    }
                    p.teleportTo(control.getX() + 0.5, control.getY(), control.getZ() + 3.5);
                    probe.setPos(ArenaBuilder.standPos(c, side * 3, 0));
                    probe.core().runId = run.id();
                    probe.setNoAi(true);
                    level.addFreshEntity(probe);
                    level.getBlockState(control).useItemOn(p.getMainHandItem(), level, p,
                            net.minecraft.world.InteractionHand.MAIN_HAND,
                            new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(control), Direction.SOUTH, control, false));
                    h.assertTrue(level.getBlockState(control).getValue(lit), "ПКМ по блоку не запускает якорь");
                    run.hazards().onSweep(p, new AABB(control), false);
                    h.assertTrue(level.getBlockState(control).getValue(lit), "обратный пролёт не запускает якорь");
                    run.combat().requestSpecial(p, 180);
                })
                .thenWaitUntil(() -> h.assertFalse(level.getBlockState(control).getValue(lit), "реальный бросок зарядил якорь"))
                .thenExecute(() -> h.assertTrue(probe.getHealth() == probe.getMaxHealth(), "есть предупреждение до импульса"))
                .thenWaitUntil(() -> h.assertTrue(probe.getHealth() < probe.getMaxHealth(), "якорь ударил по врагу в зоне"))
                .thenExecute(() -> {
                    firstPulse[0] = level.getGameTime();
                    var origin = Vec3.atBottomCenterOf(relay.south());
                    p.teleportTo(origin.x, origin.y, origin.z);
                    run.hazards().onStrike(p, new AttackShape.Arc(origin.x, origin.y, origin.z, 180, 100, 3));
                    h.assertFalse(level.getBlockState(relay).getValue(lit), "медная отметка ускорила соседний якорь");
                })
                .thenWaitUntil(() -> h.assertTrue(probe.getDeltaMovement().x * side > 0.05 || (probe.getX() - c.getX() - 0.5) * side > 3.05,
                        "якорь тянет к центру зоны"))
                .thenWaitUntil(() -> h.assertTrue(level.getBlockState(control).getValue(lit), "якорь зарядился в той же волне"))
                .thenExecute(() -> {
                    h.assertTrue(level.getGameTime() - firstPulse[0] < 200 && run.waves().wave() == 0, "отметка примерно вдвое сократила время");
                    p.teleportTo(control.getX() + 0.5, control.getY(), control.getZ() + 3.5);
                    run.combat().requestSpecial(p, 180);
                })
                .thenWaitUntil(() -> h.assertFalse(level.getBlockState(control).getValue(lit), "повторный бросок в той же волне"))
                .thenExecute(() -> {
                    probe.discard();
                    run.waves().aliveEntities().forEach(Entity::discard);
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().wave() == 1 && run.waves().fighting(), "следующая волна началась сама"))
                .thenExecute(() -> {
                    h.assertTrue(run.offerDebug(p).contains("orb=none") && !level.getBlockState(control).getValue(lit),
                            "вторая волна не сбрасывает перезарядку");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 100, batch = "first_arena")
    public static void firstArenaDoor(GameTestHelper h) {
        var starts = RoomLayout.Loader.starts();
        h.assertTrue(starts.size() == 1 && starts.get(0).id().equals("razlom:arena_01"), "маска всегда ведёт на первую арену");
        RoomLayout l = starts.get(0);
        h.assertTrue(l.size() == 29, "первая арена 29×29");
        h.assertTrue(l.extra().hazards().size() == 3 && l.extra().hazards().stream()
                        .allMatch(hz -> java.util.Set.of("conduit", "relay").contains(hz.type())),
                "на первой арене якоря и медная отметка, без опасностей Литейной");
        h.assertTrue(l.extra().encounter().size() == 3 && l.extra().encounter().stream()
                .allMatch(w -> java.util.Set.of("imp", "archer", "volley_archer").containsAll(w.enemies().keySet()))
                && l.extra().encounter().getLast().enemies().containsKey("volley_archer"),
                "первая арена смешивает души и стрелков без мобов Литейной; в финале залпщик");
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        h.assertTrue(run.layout().id().equals(l.id()), "обычный старт выбирает arena_01");
        h.assertTrue(run.exits().size() == 1, "одна дверь");
        var finalArchers = run.spawnPoints("crossfire", "archer");
        h.assertTrue(finalArchers.size() == 2 && finalArchers.get(0).x < run.center().getX() - 10
                && finalArchers.get(1).x > run.center().getX() + 10, "финальный перекрёстный огонь идёт с обоих флангов");
        int[] d = run.exits().get(0);
        BlockPos door = run.center().offset(d[0], 1, d[1]);
        ServerLevel level = run.level();
        h.assertTrue(level.getBlockState(door).is(net.minecraft.world.level.block.Blocks.IRON_BARS), "дверь закрыта до боя");
        h.assertTrue(level.noCollision(p), "игрок стоит у входа без пересечения блоков");
        for (int side : new int[]{-1, 1}) {
            assertLevelPath(h, run, p, new int[][]{{0, 12}, {0, 8}, {side * 12, 8}, {side * 12, -9}, {0, -9}});
            Vec3 archer = ArenaBuilder.standPos(run.center(), side * 11, -7).add(0, 1.6, 0);
            Vec3 behindCover = ArenaBuilder.standPos(run.center(), side * 10, 6).add(0, 1.6, 0);
            Vec3 onFlank = ArenaBuilder.standPos(run.center(), side * 12, -7).add(0, 1.6, 0);
            h.assertTrue(level.clip(new ClipContext(archer, behindCover, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.BLOCK, "базальт прерывает линию выстрела");
            h.assertTrue(level.clip(new ClipContext(archer, onFlank, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS, "обход открывает фланг");
        }
        var probe = ModRegistry.SOUL_ARCHER.get().create(level);
        for (var wave : run.layout().extra().encounter()) for (String enemy : wave.enemies().keySet()) {
            for (Vec3 pos : run.spawnPoints(wave.pattern(), enemy)) {
                for (double dx : new double[]{-0.6, 0.6}) for (double dz : new double[]{-0.6, 0.6}) {
                    probe.moveTo(pos.x + dx, pos.y, pos.z + dz);
                    h.assertFalse(level.getBlockCollisions(probe, probe.getBoundingBox()).iterator().hasNext(),
                            "спавн волны с разбросом: " + probe.position());
                }
            }
        }
        AABB betweenBars = new AABB(door.getX() + 0.7, door.getY(), door.getZ() + 0.4,
                door.getX() + 1.3, door.getY() + 1.8, door.getZ() + 0.99);
        h.assertFalse(level.noCollision(betweenBars), "между соседними прутьями нельзя пройти до зачистки");
        run.onWaveCleared(2, true);
        h.assertTrue(run.phase() == Run.Phase.CLEARED, "арена зачищена");
        for (int w = -1; w <= 1; w++) for (int y = 0; y < 3; y++) {
            BlockPos b = door.offset(w, y, 0);
            h.assertTrue(level.getBlockState(b).is(ModRegistry.RIFT_PORTAL.get()), "проём 3×3 открыт: " + b);
            h.assertTrue(run.arenaFull().contains(b.getCenter()), "дверь внутри очистки");
        }
        h.assertTrue(level.noCollision(betweenBars), "открытая дверь пропускает игрока");
        assertLevelPath(h, run, p, new int[][]{{0, -9}, {0, -15}});
        h.assertFalse(level.getBlockState(run.center().above()).is(ModRegistry.RIFT_PORTAL.get()), "в центре не появляется запасной портал");
        int oldSlot = run.slot;
        level.getBlockState(door).entityInside(level, door, p);
        h.assertTrue(isFoundry(run) && run.slot != oldSlot, "шаг в дверь ведёт в отдельную Литейную");
        h.assertTrue(run.phase() == Run.Phase.ARENA && run.arenaInner().contains(p.position()), "новая комната готова к бою");
        long id = run.id();
        level.getBlockState(door).entityInside(level, door, p);
        h.assertTrue(RunManager.get(p).id() == id && run.stats().rooms == 2, "повторный callback старой двери не запускает второй переход");
        RunManager.endRun(run, RunManager.EndReason.DEATH);
        level.getBlockState(door).entityInside(level, door, p);
        h.assertTrue(RunManager.get(p) == null, "старый портал после завершения не запускает новый забег");
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 100, batch = "run_forced_room")
    public static void forcedRoomLayout(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        RoomLayout want = RoomLayout.Loader.get("razlom:arena_01");
        h.assertTrue(want != null, "раскладка razlom:arena_01 загружена");
        Run run = RunManager.startRunUnchecked(p, want);
        h.assertTrue(run != null && run.layout().id().equals(want.id()), "забег начался в заданной раскладке");
        RunManager.endRun(run, RunManager.EndReason.DEATH);
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 100, batch = "foundry_dress")
    public static void foundryDressed(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        RoomLayout l = RoomLayout.Loader.get("razlom:foundry_yard");
        h.assertTrue(l != null, "foundry_yard загружена");
        Run run = RunManager.startRunUnchecked(p, l);
        ServerLevel level = h.getLevel().getServer().overworld();
        BlockPos c = run.center();
        int o = l.half() + 1;
        h.assertTrue(level.getBlockState(c.offset(6, 0, 6)).is(net.minecraft.world.level.block.Blocks.WAXED_OXIDIZED_COPPER_GRATE), "решётка-сток");
        h.assertTrue(level.getBlockState(c.offset(0, 3, o)).is(net.minecraft.world.level.block.Blocks.BARRIER), "барьер на южном парапете");
        h.assertTrue(level.getBlockState(c.offset(0, 6, o)).isAir(), "над парапетом открыто");
        h.assertTrue(run.arenaFull().contains(c.offset(0, 4, o).getCenter()), "декор внутри объёма очистки");
        int gateZ = run.exits().getFirst()[1] + 1;
        BlockPos gate = c.offset(0, 1, gateZ);
        h.assertTrue(level.getBlockState(gate).is(ModRegistry.DECOR_ANCHOR.get()), "якорь ворот");
        h.assertTrue(com.razlom.block.DecorAnchorBlock.model(level.getBlockState(gate)).id.equals("gate"), "модель ворот в состоянии якоря");
        h.assertTrue(l.size() == 31, "расширенный двор 31×31");
        assertSpawnSpaces(h, run);
        for (int side : new int[]{-1, 1}) {
            assertLevelPath(h, run, p, new int[][]{{0, 12}, {0, 11}, {side * 11, 11},
                    {side * 11, -7}, {0, -7}, {0, -10}});
        }
        h.assertTrue(run.arenaFull().maxY >= c.getY() + 13, "объём очистки выше ворот");
        long barriers = BlockPos.betweenClosedStream(c.offset(-6, 1, gateZ - 3), c.offset(6, 12, gateZ + 4))
                .filter(b -> level.getBlockState(b).is(net.minecraft.world.level.block.Blocks.BARRIER)).count();
        h.assertTrue(barriers > 20, "барьеры по клеткам ворот: " + barriers);
        h.assertTrue(level.getBlockState(c.offset(0, 1, gateZ + 3)).isAir(), "ступени ворот проходимы");
        RunManager.endRun(run, RunManager.EndReason.DEATH);
        h.succeed();
    }

    // ------------------------------------------------------------------ цепочка комнат: ворота → Литейная → дальше

    @GameTest(template = T, timeoutTicks = 200, batch = "room_chain")
    public static void roomChainToFoundry(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        h.assertTrue(RoomLayout.Loader.starts().stream().noneMatch(l -> l.id().equals("razlom:foundry")), "Литейная не стартовая");
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry_yard"));
        h.assertTrue(run.pendingReward() == null && run.doorRewards().size() == 1, "двор: одна дверь-ворота, награды в первой нет");
        int oldSlot = run.slot;
        Run.Reward chosen0 = run.doorRewards().get(0);
        RunManager.advance(run, 0);
        ServerLevel level = h.getLevel().getServer().overworld();
        h.assertTrue(isFoundry(run), "после ворот — Литейная, а не " + run.layout().id());
        h.assertTrue(run.slot != oldSlot && run.stats().rooms == 2, "новый участок, комната 2");
        h.assertTrue(run.pendingReward() == chosen0, "награда двери переходит в комнату");
        h.assertTrue(run.phase() == Run.Phase.ARENA && run.waves().wave() < 0, "Литейная начинается с боя");
        h.assertTrue(run.arenaInner().contains(p.position()), "игрок внутри Литейной");
        h.assertTrue(run.hazards().urnsLeft() == 4 && (run.hazards().ventCount() == 6 || run.hazards().laneCount() == 1),
                "урны и опасность выбранной Литейной");
        h.assertTrue(run.doorRewards().size() == 2 && run.doorRewards().get(0) != run.doorRewards().get(1), "две двери, разные награды");
        BlockPos c = run.center();
        for (int[] door : run.exits()) {
            h.assertTrue(level.getBlockState(c.offset(door[0], 2, door[1])).is(Blocks.IRON_BARS),
                    "выход закрыт решёткой до зачистки");
        }
        int[] urnPos = run.layout().extra().hazards().stream().filter(hz -> hz.type().equals("urn")).findFirst().orElseThrow().pos();
        h.assertTrue(level.getBlockState(c.offset(urnPos[0], 1, urnPos[1])).is(net.minecraft.world.level.block.Blocks.DECORATED_POT), "урна стоит");
        h.assertTrue(RunManager.pendingClears() >= 1, "старый участок очищается");
        net.minecraft.world.phys.AABB box = run.arenaFull();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "участок Литейной загрузился"))
                .thenWaitUntil(() -> {
                    var icons = level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, box);
                    h.assertTrue(icons.size() == 2, "значки наград над дверями: " + icons.size());
                    for (var ic : icons) h.assertFalse(ic.getSlot(0).get().isEmpty(), "у значка есть предмет");
                    for (var ic : icons) h.assertTrue(level.getBlockState(ic.blockPosition()).isAir(),
                            "значок не в стене: " + ic.blockPosition() + " " + level.getBlockState(ic.blockPosition()));
                })
                .thenExecute(() -> {
                    Run.Reward chosen = run.doorRewards().get(1);
                    RunManager.advance(run, 1);
                    h.assertTrue(run.stats().rooms == 3 && !isFoundry(run), "из Литейной — дальше по этажу");
                    h.assertTrue(run.pendingReward() == chosen, "выбранная награда ждёт зачистки");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                })
                .thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 650, batch = "columbarium")
    public static void columbariumRouteAndCombat(GameTestHelper h) {
        String room = "razlom:columbarium";
        for (String id : List.of("razlom:foundry", "razlom:foundry_reverse")) {
            var routes = RoomLayout.Loader.get(id).extra().routes();
            h.assertTrue(room.equals(routes.get(0).room()) && routes.get(0).depth() == 3,
                    "Колумбарий предложен из обоих вариантов Литейной на глубине 3");
            h.assertTrue("razlom:bone_gallery".equals(routes.get(1).room()), "другая дверь ведёт в Галерею");
        }
        h.assertTrue(RoomLayout.Loader.starts().stream().noneMatch(l -> room.equals(l.id())),
                "Колумбарий не может заменить стартовую арену");
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        p.getAbilities().invulnerable = true;
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        RunManager.advance(run, 0);
        h.assertTrue(isFoundry(run) && run.stats().rooms == 2, "вторая комната — Литейная");
        h.assertTrue(run.doorRewards().equals(List.of(Run.Reward.RARE_BOON, Run.Reward.BOON)),
                "у веток разные награды");
        run.onWaveCleared(2, true);
        int[] door = run.exits().getFirst();
        BlockPos portal = run.center().offset(door[0], 1, door[1]);
        ServerLevel level = run.level();
        level.getBlockState(portal).entityInside(level, portal, p);

        h.assertTrue(room.equals(run.layout().id()) && run.layout().size() == 33 && run.stats().rooms == 3,
                "портал ведёт в Колумбарий 33×33");
        h.assertTrue(run.pendingReward() == Run.Reward.RARE_BOON && run.hazards().urnsLeft() == 6, "награда и урны");
        BlockPos c = run.center();
        for (int side : new int[]{-1, 1}) {
            assertLevelPath(h, run, p, new int[][]{{0, 14}, {0, 10}, {side * 9, 10},
                    {side * 9, -10}, {side * 6, -10}, {side * 6, -15}});
            h.assertTrue(level.getBlockState(c.offset(side * 6, 1, -16)).is(Blocks.IRON_BARS),
                    "оба выхода заперты до зачистки");
        }
        assertSpawnSpaces(h, run);
        BlockPos crack = c.offset(13, 1, -10);
        h.assertTrue(level.getBlockState(crack).is(Blocks.CRACKED_DEEPSLATE_BRICKS), "ниша скрыта треснувшей стеной");
        var altar = level.getBlockState(c.offset(0, 2, -13));
        h.assertTrue(altar.is(ModRegistry.DECOR_ANCHOR.get())
                && "erasure_altar".equals(com.razlom.block.DecorAnchorBlock.model(altar).id), "уникальный алтарь");
        var erased = level.getBlockState(c.offset(5, 2, -6));
        var names = level.getBlockState(c.offset(5, 2, 3));
        h.assertTrue("archive_erased".equals(com.razlom.block.DecorAnchorBlock.model(erased).id)
                && "archive_plaque".equals(com.razlom.block.DecorAnchorBlock.model(names).id), "имена стираются к алтарю");
        var mage = ModRegistry.SPARK_MAGE.get().create(level);
        BlockPos urnBlock = c.offset(12, 1, -9);
        int gold = run.stats().gold;
        CoalImp[] probes = new CoalImp[2];
        BlockPos support = c.offset(0, 1, 3);
        BlockPos rubble = c.offset(3, 1, 3);
        AABB box = run.arenaFull();
        var sequence = h.startSequence().thenWaitUntil(() -> h.assertTrue(run.waves().fighting(), "волна началась"))
                .thenExecute(() -> {
                    for (Entity enemy : run.waves().aliveEntities()) {
                        var mob = (net.minecraft.world.entity.Mob) enemy;
                        mob.setNoAi(true);
                        mob.teleportTo(c.getX() + 0.5, c.getY() + 1, c.getZ() + 10.5);
                    }
                    Vec3 urn = ArenaBuilder.standPos(c, 12, -9);
                    p.teleportTo(urn.x + 1, urn.y, urn.z);
                    mage.setPos(ArenaBuilder.standPos(c, 13, -3));
                    mage.core().runId = run.id();
                    level.addFreshEntity(mage);
                    probes[0] = spawnSoul(run, ArenaBuilder.standPos(c, 2, 4));
                    probes[1] = spawnSoul(run, ArenaBuilder.standPos(c, -4, 4));
                    for (CoalImp probe : probes) {
                        probe.setNoAi(true);
                        probe.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40);
                        probe.setHealth(40);
                    }
                    Vec3 strike = ArenaBuilder.standPos(c, -1, 3);
                    run.hazards().onStrike(p, new AttackShape.Circle(strike.x, strike.y, strike.z, 2.5f));
                })
                .thenExecuteAfter(8, () -> {
                    h.assertTrue(level.getBlockState(support).is(Blocks.CRACKED_DEEPSLATE_BRICKS)
                            && probes[0].getHealth() == probes[0].getMaxHealth(), "опора предупреждает до обвала");
                    h.assertTrue(mage.core().shape instanceof AttackShape.Circle circle
                            && circle.center().distanceToSqr(Vec3.atBottomCenterOf(urnBlock)) < 0.01
                            && level.getBlockState(urnBlock).is(Blocks.DECORATED_POT), "маг заранее отмечает конкретную урну");
                })
                .thenWaitUntil(() -> h.assertTrue(level.getBlockState(rubble).is(Blocks.COBBLED_DEEPSLATE), "обломки остались в нефе"))
                .thenWaitUntil(() -> h.assertTrue(level.getBlockState(crack).isAir(), "урна взорвалась после ритуала"))
                .thenExecute(() -> {
                    mage.discard();
                    h.assertTrue(level.getBlockState(support.above(2)).isAir(), "верх опоры исчез");
                    h.assertTrue(probes[0].getHealth() < probes[0].getMaxHealth(), "обломки задели врага в полосе");
                    h.assertTrue(probes[1].getHealth() == probes[1].getMaxHealth(), "противоположный проход безопасен");
                    h.assertTrue(run.stats().gold == gold + 50 && level.getBlockState(crack).isAir()
                            && level.getBlockState(c.offset(13, 2, -13)).is(Blocks.DECORATED_POT),
                            "взрыв открывает нишу и выдаёт золото один раз");
                    assertLevelPath(h, run, p, new int[][]{{13, -9}, {13, -12}});
                    for (int side : new int[]{-1, 1}) {
                        assertLevelPath(h, run, p, new int[][]{{0, 10}, {side * 9, 10}, {side * 9, -10}});
                    }
                    for (CoalImp probe : probes) probe.discard();
                    Vec3 entry = ArenaBuilder.standPos(c, 0, 14);
                    p.teleportTo(entry.x, entry.y, entry.z);
                });
        for (int wave = 0; wave < 3; wave++) {
            int index = wave;
            sequence.thenWaitUntil(() -> h.assertTrue(run.waves().wave() == index && run.waves().fighting(),
                            "все враги волны " + (index + 1) + " появились"))
                    .thenExecute(() -> {
                        var enemies = run.waves().aliveEntities();
                        h.assertTrue(enemies.size() == run.waves().plannedCount(index), "полный состав очередной волны");
                        if (index == 1) h.assertTrue(enemies.stream().anyMatch(com.razlom.entity.FrostArcher.class::isInstance),
                                "Инейный стрелок во второй волне");
                        if (index == 2) h.assertTrue(enemies.stream().anyMatch(e -> e.getType() == ModRegistry.ELITE_FOUNDER.get()),
                                "элитный литейщик в финале");
                        enemies.forEach(Entity::discard);
                    });
            if (wave == 2) continue;
            sequence.thenExecute(() -> h.assertTrue(run.offerDebug(p).contains("orb=none"), "нет дара между волнами"));
        }
        sequence.thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "три волны завершены"))
                .thenExecute(() -> {
                    for (int[] exit : run.exits()) {
                        assertLevelPath(h, run, p, new int[][]{{exit[0], -14}, {exit[0], -17}});
                        h.assertTrue(level.getBlockState(c.offset(exit[0], 1, exit[1])).is(ModRegistry.RIFT_PORTAL.get()),
                                "оба выходных портала открыты");
                    }
                    h.assertTrue(run.pendingReward() == null && !run.offerDebug(p).contains("orb=none"), "сфера появилась после зачистки");
                    Vec3 center = run.arenaCenter();
                    p.teleportTo(center.x, center.y, center.z);
                })
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(p).contains("shown=true"), "дар можно забрать"))
                .thenExecute(() -> {
                    run.pickBoon(p, 0);
                    h.assertTrue(run.loadout().all().stream().anyMatch(o -> o.rarity().ordinal() >=
                            com.razlom.boon.BoonRarity.RARE.ordinal()), "итоговый дар не ниже редкого");
                    int normal = run.doors().getFirst().inferno() ? 1 : 0;
                    int[] exit = run.exits().get(normal);
                    BlockPos next = c.offset(exit[0], 1, exit[1]);
                    level.getBlockState(next).entityInside(level, next, p);
                    h.assertTrue("razlom:slag_bridge".equals(run.layout().id()) && run.stats().rooms == 4, "обычная дверь ведёт на мост");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                })
                .thenWaitUntil(() -> h.assertTrue(BlockPos.betweenClosedStream(
                        BlockPos.containing(box.minX, box.minY, box.minZ),
                        BlockPos.containing(box.maxX - 1, box.maxY - 1, box.maxZ - 1))
                        .allMatch(pos -> level.getBlockState(pos).isAir()), "Колумбарий полностью очищен"))
                .thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 225, batch = "elite_variants")
    public static void eliteFounderAndVolleyArcher(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        Vec3 c = run.arenaCenter();
        var founder = ModRegistry.ELITE_FOUNDER.get().create(run.level());
        var archer = ModRegistry.VOLLEY_ARCHER.get().create(run.level());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена загружена"))
                .thenExecute(() -> {
                    p.teleportTo(c.x, c.y, c.z);
                    founder.setPos(c.add(0, 0, -5));
                    founder.core().runId = run.id();
                    founder.applyConfigStats();
                    h.assertTrue(founder.isCurrentlyGlowing() && founder.getMaxHealth() > RazlomConfig.FOUNDER_HEALTH.get(),
                            "элита светится и имеет запас здоровья");
                    run.level().addFreshEntity(founder);
                })
                .thenWaitUntil(() -> h.assertTrue(founder.core().shape instanceof AttackShape.Line, "элита готовит длинный удар"))
                .thenExecute(() -> p.teleportTo(c.x + 3, c.y, c.z))
                .thenWaitUntil(() -> h.assertTrue(founder.core().phase() == com.razlom.entity.EnemyCore.RECOVER, "элита закончила удар"))
                .thenExecute(() -> {
                    founder.setYRot(0);
                    h.assertTrue(founder.directionalMultiplier(founder.position().add(0, 0, 2), false) == 1,
                            "элита раскрывает щит после удара");
                    founder.discard();
                    p.teleportTo(c.x, c.y, c.z);
                    p.setHealth(20);
                    p.invulnerableTime = 0;
                    archer.setPos(c.add(0, 0, -9));
                    archer.core().runId = run.id();
                    archer.applyConfigStats();
                    run.level().addFreshEntity(archer);
                })
                .thenWaitUntil(() -> h.assertTrue(archer.core().shape instanceof AttackShape.Line, "залпщик прицелился"))
                .thenExecute(() -> {
                    p.teleportTo(c.x + 2.92, c.y, c.z);
                    h.assertFalse(archer.core().shape.hits(p.getBoundingBox()), "игрок уже за пределами центральной стрелы");
                })
                .thenWaitUntil(() -> h.assertTrue(p.getHealth() < 20, "боковая стрела залпа задела игрока"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH)).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 650, batch = "name_keeper_route")
    public static void optionalNameKeeperEchoAndReward(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        RunManager.advance(run, 0);
        RunManager.advance(run, 1);
        h.assertTrue(run.layout().id().equals("razlom:bone_gallery") && run.stats().rooms == 3, "этап перед развилкой — Галерея");
        var door = run.doors().get(1);
        h.assertTrue("razlom:bell_sanctum".equals(door.destination()) && door.reward() == Run.Reward.RARE_BOON
                && !run.doors().getFirst().inferno(), "отдельный вход к боссу и обычный выход");
        run.onWaveCleared(2, true);
        int[] exit = run.exits().get(1);
        assertLevelPath(h, run, p, new int[][]{{exit[0], -13}, {exit[0], -17}});
        BlockPos portal = run.center().offset(exit[0], 1, exit[1]);
        run.level().getBlockState(portal).entityInside(run.level(), portal, p);
        h.assertTrue(run.layout().id().equals("razlom:bell_sanctum") && run.stats().rooms == 4 && run.hazards().laneCount() == 2,
                "отдельное святилище четвёртой комнатой");
        assertSpawnSpaces(h, run);
        assertLevelPath(h, run, p, new int[][]{{0, 13}, {0, -14}});
        var c = run.arenaCenter();
        var capture = new com.razlom.entity.NameKeeper[1];
        var primary = new AttackShape[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size() == 1, "Хранитель появился"))
                .thenExecute(() -> {
                    capture[0] = (com.razlom.entity.NameKeeper) run.waves().aliveEntities().getFirst();
                    capture[0].setHealth(capture[0].getMaxHealth() * 0.4f);
                    p.getAbilities().invulnerable = true;
                    p.teleportTo(c.x, c.y, c.z);
                })
                .thenWaitUntil(() -> h.assertTrue(capture[0].hasEcho() && capture[0].core().shape instanceof AttackShape.Circle,
                        "вторая фаза готовит первый удар"))
                .thenExecute(() -> {
                    primary[0] = capture[0].core().shape;
                    p.teleportTo(c.x + 4, c.y, c.z);
                })
                .thenWaitUntil(() -> h.assertTrue(capture[0].core().shape != primary[0]
                        && capture[0].core().shape instanceof AttackShape.Circle, "эхо фиксирует новую точку игрока"))
                .thenExecute(() -> {
                    h.assertTrue(capture[0].core().shape.hits(p.getBoundingBox()) && !capture[0].exposed(),
                            "эхо предупреждает до окна уязвимости");
                    p.teleportTo(c.x, c.y, c.z);
                })
                .thenWaitUntil(() -> h.assertTrue(capture[0].exposed(), "после эха Хранитель уязвим"))
                .thenExecute(() -> {
                    float dealt = com.razlom.combat.Damage.playerHits(p, capture[0], 10,
                            com.razlom.combat.Damage.Kind.STRIKE, p.position(), false, true, 0, 0);
                    h.assertTrue(dealt > 10, "в окне усиленный урон");
                })
                .thenWaitUntil(() -> h.assertTrue(capture[0].core().shape instanceof AttackShape.Line,
                        "Хранитель использует длинную линию"))
                .thenWaitUntil(() -> h.assertTrue(capture[0].core().shape instanceof AttackShape.Rect,
                        "Хранитель перекрывает целую поперечную полосу"))
                .thenExecute(() -> capture[0].kill())
                .thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "победа открыла выход"))
                .thenExecute(() -> {
                    assertLevelPath(h, run, p, new int[][]{{0, -12}, {0, -16}});
                    h.assertTrue(run.pendingReward() == null && !run.offerDebug(p).contains("orb=none"), "сфера появилась только после победы");
                })
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(p).contains("shown=true"), "открыта награда"))
                .thenExecute(() -> {
                    run.pickBoon(p, 0);
                    h.assertTrue(run.loadout().all().stream().anyMatch(o -> o.rarity().ordinal() >=
                            com.razlom.boon.BoonRarity.RARE.ordinal()), "награда не ниже редкой");
                    BlockPos next = run.center().offset(0, 1, -15);
                    run.level().getBlockState(next).entityInside(run.level(), next, p);
                    h.assertTrue(run.stats().rooms == 5 && isFoundry(run), "выход возвращает на общий маршрут");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 200, batch = "inferno")
    public static void infernoDoorAndRoom(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry_yard"));
        h.assertTrue(run.doors().stream().noneMatch(Run.Door::inferno), "в одной двери Пекла не бывает");
        RunManager.advance(run, 0);
        run.rollDoors(true); // комната 2 → комната 3: ещё слишком рано для Пекла
        h.assertTrue(run.doors().stream().noneMatch(Run.Door::inferno), "Пекло не доступно в третьей комнате даже принудительно");
        RunManager.advance(run, 1); // комната 3 — Галерея костей
        RunManager.advance(run, 0); // комната 4 — Мост над шлаком, снова две двери
        run.rollDoors(true);
        int idx = -1;
        for (int i = 0; i < run.doors().size(); i++) if (run.doors().get(i).inferno()) idx = i;
        h.assertTrue(idx >= 0, "одна из дверей моста ведёт в Пекло");
        h.assertTrue(run.doors().stream().filter(Run.Door::inferno).count() == 1, "рядом всегда обычная дверь");
        // Мимо Пекла: обычная дверь → комната 5 → последняя Литейная.
        RunManager.advance(run, 1 - idx);
        h.assertTrue(!Run.isInferno(run.layout()), "обычная дверь ведёт не в Пекло");
        while (run.stats().rooms < Run.FLOOR_ROOMS && !isFoundry(run)) RunManager.advance(run, 0);
        if (run.doors().size() >= 2) {
            run.rollDoors(true);
            h.assertTrue(run.doors().stream().noneMatch(Run.Door::inferno), "Пекло — не чаще раза за этаж");
        }
        RunManager.endRun(run, RunManager.EndReason.DEATH);

        Run hot = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:inferno"));
        h.assertTrue(Run.isInferno(hot.layout()), "раскладка Пекла");
        h.assertTrue(hot.modifier() != null, "в Пекле модификатор обязателен");
        h.assertTrue(hot.pendingReward() == Run.Reward.INFERNO, "награда Пекла");
        h.assertTrue(hot.layout().size() == 33 && hot.hazards().urnsLeft() == 6 && hot.hazards().laneCount() == 4, "урны и чередующиеся шлаковые полосы");
        assertSpawnSpaces(h, hot);
        for (int side : new int[]{-1, 1}) {
            assertLevelPath(h, hot, p, new int[][]{{0, 14}, {0, 13}, {side * 15, 13},
                    {side * 15, -13}, {side * 8, -13}, {side * 8, -15}});
            assertLevelPath(h, hot, p, new int[][]{{0, 14}, {0, -13}, {side * 8, -13}});
        }
        h.assertTrue(hot.layout().extra().encounter().getLast().enemies().keySet().containsAll(
                java.util.Set.of("elite_chain_hunter", "ember_acolyte")), "финальная волна Пекла соединяет обе роли");
        int budget = com.razlom.run.ThreatBudget.target(Run.INFERNO_FROM, true);
        h.assertTrue(Math.abs(hot.waves().threatCost() - budget) <= 1, "бюджет Пекла ×1,6");
        h.assertTrue(hot.fieldLimit() == 12, "в Пекле лимит 12 активных врагов");
        RunManager.endRun(hot, RunManager.EndReason.DEATH);
        h.succeed();
    }

    // ------------------------------------------------------------------ новые дары: каждый эффект в деле

    @GameTest(template = T, timeoutTicks = 500, batch = "boons_v2")
    public static void newBoonEffects(GameTestHelper h) {
        h.assertTrue(BoonRegistry.all().size() >= 30, "даров 30+: " + BoonRegistry.all().size());
        h.assertTrue(BoonRegistry.all().stream().anyMatch(d -> d.school() == com.razlom.boon.BoonDef.School.SOUL), "школа Душа");
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        ServerLevel level = h.getLevel().getServer().overworld();
        Vec3 c = run.arenaCenter();
        CoalImp[] imps = new CoalImp[3];
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "участок загружен до появления врагов"))
                .thenExecute(() -> {
                    for (int i = 0; i < 3; i++) {
                        imps[i] = ModRegistry.COAL_IMP.get().create(level);
                        imps[i].moveTo(c.x + i * 1.5, c.y, c.z + 3);
                        imps[i].getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                        imps[i].setHealth(100);
                        imps[i].core().runId = run.id();
                        imps[i].setNoAi(true);
                        level.addFreshEntity(imps[i]);
                    }
                })
                .thenWaitUntil(() -> h.assertTrue(level.getEntitiesOfClass(CoalImp.class, new net.minecraft.world.phys.AABB(c, c).inflate(6)).containsAll(List.of(imps)), "враги в участке"))
                .thenExecute(() -> {
                    var L = run.loadout();
                    var common = com.razlom.boon.BoonRarity.COMMON;
                    CoalImp a = imps[0], b = imps[1], d = imps[2];
                    // Перегрев: +25% по горящим
                    L.add(BoonRegistry.get("razlom:overheat"), common);
                    float plain = com.razlom.combat.Damage.playerHits(p, b, 4f, com.razlom.combat.Damage.Kind.STRIKE, p.position(), false, true, 0, 0);
                    a.core().addBurn(1, p);
                    a.invulnerableTime = 0;
                    float hot = com.razlom.combat.Damage.playerHits(p, a, 4f, com.razlom.combat.Damage.Kind.STRIKE, p.position(), false, true, 0, 0);
                    h.assertTrue(Math.abs(plain - 4f) < 0.01f && Math.abs(hot - 5f) < 0.01f, "Перегрев: " + plain + " → " + hot);
                    // Палач: +50% ниже 30% здоровья
                    L.add(BoonRegistry.get("razlom:executioner"), common);
                    d.setHealth(20);
                    float exec = com.razlom.combat.Damage.playerHits(p, d, 4f, com.razlom.combat.Damage.Kind.STRIKE, p.position(), false, true, 0, 0);
                    h.assertTrue(Math.abs(exec - 6f) < 0.01f, "Палач: " + exec);
                    // Перегрузка: только молния
                    L.add(BoonRegistry.get("razlom:overcharge"), common);
                    d.setHealth(40);
                    d.invulnerableTime = 0;
                    float bolt = com.razlom.combat.Damage.playerHits(p, d, 4f, com.razlom.combat.Damage.Kind.LIGHTNING, p.position(), false, true, 0, 0);
                    h.assertTrue(Math.abs(bolt - 6f) < 0.01f, "Перегрузка по молнии: " + bolt);
                    // Шаг сквозь: щит
                    L.add(BoonRegistry.get("razlom:soul_dash"), common);
                    BoonEvents.fire(p, com.razlom.boon.BoonEvent.DASH, null, p.position());
                    h.assertTrue(p.getAbsorptionAmount() >= 1.99f, "щит после рывка: " + p.getAbsorptionAmount());
                    // Мзда: золото за убийство
                    L.add(BoonRegistry.get("razlom:tithe"), common);
                    int gold = run.stats().gold;
                    BoonEvents.fire(p, com.razlom.boon.BoonEvent.KILL, b, b.position());
                    h.assertTrue(run.stats().gold == gold + 2, "Мзда: " + gold + " → " + run.stats().gold);
                    // Пожар: Ожоги переходят на соседей
                    L.add(BoonRegistry.get("razlom:wildfire"), common);
                    a.core().addBurn(4, p);
                    int before = b.core().burnStacks();
                    BoonEvents.fire(p, com.razlom.boon.BoonEvent.KILL, a, a.position());
                    h.assertTrue(b.core().burnStacks() > before, "Пожар перекинулся: " + before + " → " + b.core().burnStacks());
                    // Шлаковый взрыв: враг с 2+ Ожогами взрывается при смерти
                    L.add(BoonRegistry.get("razlom:slag_burst"), common);
                    float hpB = b.getHealth();
                    b.invulnerableTime = 0;
                    BoonEvents.fire(p, com.razlom.boon.BoonEvent.KILL, a, a.position());
                    h.assertTrue(b.getHealth() < hpB, "взрыв задел соседа: " + hpB + " → " + b.getHealth());
                    // Зов душ: стягивает к цели
                    L.add(BoonRegistry.get("razlom:soul_pull"), common);
                    d.setDeltaMovement(Vec3.ZERO);
                    BoonEvents.fire(p, com.razlom.boon.BoonEvent.SPECIAL, a, a.position());
                    h.assertTrue(d.getDeltaMovement().x < -0.01, "Зов душ тянет к цели: " + d.getDeltaMovement());
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                })
                .thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 220, batch = "yard_press")
    public static void yardPressCanBeUsedAgainstEnemies(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry_yard"));
        p.getAbilities().invulnerable = true;
        Vec3 c = run.arenaCenter();
        CoalImp trapped = ModRegistry.COAL_IMP.get().create(run.level());
        CoalImp safe = ModRegistry.COAL_IMP.get().create(run.level());
        h.assertTrue(run.hazards().laneCount() == 1, "полоса пресса во дворе");
        assertSpawnSpaces(h, run);
        h.assertTrue(run.level().getBlockState(run.center().offset(0, 0, 3)).is(Blocks.WAXED_EXPOSED_CUT_COPPER),
                "пресс отмечен медью");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "двор загружен"))
                .thenExecute(() -> {
                    for (CoalImp imp : List.of(trapped, safe)) {
                        imp.core().runId = run.id();
                        imp.setPos(imp == trapped ? c.add(0, 0, 3) : c);
                        imp.setNoAi(true);
                        run.level().addFreshEntity(imp);
                    }
                    run.waves().startNextWave(0);
                })
                .thenExecuteAfter(24, () -> h.assertTrue(trapped.getHealth() == trapped.getMaxHealth(),
                        "пресс даёт время выйти после срабатывания"))
                .thenWaitUntil(() -> h.assertTrue(trapped.getHealth() < trapped.getMaxHealth(), "пресс ударил по врагу в полосе"))
                .thenExecute(() -> {
                    h.assertTrue(safe.getHealth() == safe.getMaxHealth(), "рядом с полосой остаётся безопасное место");
                    h.assertTrue(run.waves().aliveEntities().stream().anyMatch(com.razlom.entity.ChainHunter.class::isInstance),
                            "в первой волне двора появляется Цепник");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 500, batch = "slag_lanes")
    public static void bossHallHasUnobstructedApproaches(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:slag_foundry"));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "зал загружен"))
                .thenExecute(() -> {
                    h.assertTrue(run.layout().size() == 37 && run.exits().size() == 2, "зал и два выхода");
                    for (int side : new int[]{-1, 1}) {
                        assertLevelPath(h, run, p, new int[][]{{0, 16}, {0, 12}, {side * 4, 12}, {side * 4, -13}, {side * 9, -13}});
                    }
                    h.assertTrue(run.level().isEmptyBlock(run.center().above()), "центр открыт до перелива");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 500, batch = "foundry_enemy_roles")
    public static void foundryEnemyRoles(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry_yard"));
        Vec3 c = run.arenaCenter();
        var chain = ModRegistry.CHAIN_HUNTER.get().create(run.level());
        var acolyte = ModRegistry.EMBER_ACOLYTE.get().create(run.level());
        var ally = ModRegistry.COAL_IMP.get().create(run.level());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady() && p.tickCount >= 65, "участок загружен, защита после входа закончилась"))
                .thenExecute(() -> {
                    p.teleportTo(c.x, c.y, c.z);
                    p.setDeltaMovement(Vec3.ZERO);
                    p.setHealth(20);
                    p.invulnerableTime = 0;
                    chain.core().runId = run.id();
                    chain.applyConfigStats();
                    chain.core().cooldown = 0;
                    chain.setPos(c.add(0, 0, -4));
                    run.level().addFreshEntity(chain);
                })
                .thenWaitUntil(() -> h.assertTrue(chain.core().phase() == com.razlom.entity.EnemyCore.RECOVER, "Цепник выпустил цепь"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() < 20 && (p.getDeltaMovement().z < -0.05 || p.getZ() < c.z - 0.05),
                            "попадание тянет к Цепнику: hp=" + p.getHealth() + ", скорость=" + p.getDeltaMovement()
                                    + ", игрок=" + p.position() + ", стрелок=" + chain.position() + ", линия=" + chain.core().shape);
                    chain.discard();
                    p.teleportTo(c.x, c.y, c.z);
                    acolyte.core().runId = run.id();
                    acolyte.setPos(c.add(3, 0, 0));
                    ally.core().runId = run.id();
                    ally.setPos(c.add(4, 0, 0));
                    ally.setHealth(1);
                    ally.setNoAi(true);
                    run.level().addFreshEntity(ally);
                    run.level().addFreshEntity(acolyte);
                })
                .thenWaitUntil(() -> h.assertTrue(acolyte.core().phase() == com.razlom.entity.EnemyCore.WINDUP, "Жаровник начал ритуал"))
                .thenExecute(() -> h.assertTrue(ally.getHealth() == 1 && acolyte.core().shape instanceof AttackShape.Circle,
                        "лечение имеет предупреждение"))
                .thenWaitUntil(() -> h.assertTrue(ally.getHealth() >= 6, "Жаровник восстановил здоровье союзника"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH)).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 440, batch = "elite_chain")
    public static void armoredChainHunterAddsASecondAttack(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        Vec3 c = run.arenaCenter();
        var hunter = ModRegistry.ELITE_CHAIN_HUNTER.get().create(run.level());
        float[] hp = new float[2];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена загружена"))
                .thenExecute(() -> {
                    p.teleportTo(c.x, c.y, c.z);
                    p.setDeltaMovement(Vec3.ZERO);
                    hp[0] = p.getHealth();
                    hunter.core().runId = run.id();
                    hunter.applyConfigStats();
                    hunter.core().cooldown = 0;
                    hunter.setPos(c.add(0, 0, -5));
                    run.level().addFreshEntity(hunter);
                    h.assertTrue(hunter.isCurrentlyGlowing() && hunter.getMaxHealth() == 45, "элиту видно до атаки");
                })
                .thenWaitUntil(() -> h.assertTrue(p.getHealth() < hp[0], "попадание цепью"))
                .thenExecute(() -> {
                    hp[1] = p.getHealth();
                    p.teleportTo(hunter.getX() + 1.4, c.y, hunter.getZ());
                    p.setDeltaMovement(Vec3.ZERO);
                })
                .thenExecuteAfter(5, () -> h.assertTrue(p.getHealth() == hp[1], "повторный удар предупреждён"))
                .thenWaitUntil(() -> h.assertTrue(p.getHealth() < hp[1], "затем элита бьёт по кругу"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH)).thenSucceed();
    }

    @GameTest(template = T, timeoutTicks = 200, batch = "urn_hazard")
    public static void urnExplodesOnStrike(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry"));
        ServerLevel level = h.getLevel().getServer().overworld();
        int[] urnPos = run.layout().extra().hazards().stream().filter(hz -> hz.type().equals("urn")).findFirst().orElseThrow().pos();
        BlockPos urn = run.center().offset(urnPos[0], 1, urnPos[1]);
        var imp = ModRegistry.COAL_IMP.get().create(level);
        float[] hp = new float[1];
        // сущности в только что загруженном участке появляются через пару тиков
        h.startSequence()
                .thenExecuteAfter(5, () -> {
                    imp.core().runId = run.id();
                    imp.moveTo(urn.getX() + 1.5, urn.getY(), urn.getZ() + 0.5);
                    level.addFreshEntity(imp);
                })
                .thenWaitUntil(() -> h.assertTrue(!level.getEntitiesOfClass(CoalImp.class, new net.minecraft.world.phys.AABB(urn).inflate(3)).isEmpty(), "враг виден в участке"))
                .thenExecute(() -> {
                    hp[0] = imp.getHealth();
                    run.hazards().onStrike(p, new com.razlom.combat.AttackShape.Circle(urn.getX() + 0.5, urn.getY(), urn.getZ() + 0.5, 0.2f));
                })
                .thenExecuteAfter(Hazards.URN_FUSE + 3, () -> {
            h.assertTrue(run.hazards().urnsLeft() == 3, "урна взорвалась");
            h.assertTrue(level.getBlockState(urn).isAir(), "горшок разбит");
            h.assertTrue(imp.getHealth() < hp[0] || !imp.isAlive(), "взрыв задел врага: hp " + imp.getHealth() + "/" + hp[0]);
            RunManager.endRun(run, RunManager.EndReason.DEATH);
            h.succeed();
                });
    }

    @GameTest(template = T, batch = "layout_extra")
    public static void layoutExtraAndMirror(GameTestHelper h) {
        com.google.gson.JsonObject j = com.google.gson.JsonParser.parseString("""
                {"size": 21, "spawns": [[-8, -8]], "pillars": [[-5, 3]], "entry": [2, 8], "type": "combat", "mirror": true,
                 "arches": [[-6, -10]], "glows": [[-6, 2, -10, 3.0, "FF8A3C"]],
                 "hazards": [{"type": "press", "pos": [-4, 0], "dir": "east"}],
                 "encounter": [{"pattern": "pincer", "enemies": {"imp": 4, "founder": 1}}]}""").getAsJsonObject();
        RoomLayout l = RoomLayout.parse("t:x", j);
        h.assertTrue(l.extra().hazards().size() == 1 && l.extra().encounter().get(0).enemies().get("imp") == 4, "новые поля прочитаны");
        h.assertTrue(l.extra().glows().get(0).rgb() == 0xFF8A3C, "цвет ореола");
        RoomLayout m = l.mirrored();
        h.assertTrue(m.spawns().get(0)[0] == 8 && m.pillars().get(0)[0] == 5 && m.entry()[0] == -2, "отражение точек");
        h.assertTrue(m.extra().arches().get(0)[0] == 6 && m.extra().glows().get(0).x() == 6.0, "отражение арок и ореолов");
        h.assertTrue(m.extra().hazards().get(0).pos()[0] == 4 && m.extra().hazards().get(0).dir().equals("west"), "отражение опасности");
        for (String bad : new String[]{"\"type\": \"disco\"", "\"hazards\": [{\"type\": \"lava\", \"pos\": [0, 0]}]",
                "\"encounter\": [{\"enemies\": {\"imp\": 11}}]", "\"encounter\": [{\"enemies\": {\"dragon\": 1}}]",
                "\"arches\": [[0, 12]]", "\"glows\": [[0, 1, 0, 1, \"red\"]]"}) {
            boolean thrown = false;
            try {
                RoomLayout.parse("t:bad", com.google.gson.JsonParser.parseString("{\"size\": 21, \"spawns\": [[1, 1]], " + bad + "}").getAsJsonObject());
            } catch (RuntimeException ex) {
                thrown = true;
            }
            h.assertTrue(thrown, "ошибка не поймана: " + bad);
        }
        h.succeed();
    }

    @GameTest(template = T, batch = "guardian")
    public static void guardianLines(GameTestHelper h) {
        h.assertTrue(com.razlom.run.Guardian.count() > 0, "реплики Стража загружены");
        com.razlom.run.Guardian.Line l = com.razlom.run.Guardian.pick(RoomLayout.Loader.fallback(), h.getLevel().getRandom());
        h.assertTrue(l != null && !l.text().isBlank(), "для боевой комнаты есть реплика");
        boolean thrown = false;
        try {
            com.razlom.run.Guardian.parse(com.google.gson.JsonParser.parseString("{\"lines\": [{\"mask\": \"owl\", \"text\": \"x\"}]}").getAsJsonObject());
        } catch (RuntimeException ex) {
            thrown = true;
        }
        h.assertTrue(thrown, "неизвестная маска отклонена");
        h.succeed();
    }

    @GameTest(template = T, timeoutTicks = 100, batch = "encounter")
    public static void encounterFromLayout(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        RoomLayout l = RoomLayout.parse("t:enc", com.google.gson.JsonParser.parseString("""
                {"size": 21, "spawns": [[-8, -8], [8, -8], [0, 6], [-3, 7]], "entry": [0, 8], "arches": [[-6, -10], [6, -10]],
                 "encounter": [{"pattern": "pincer", "enemies": {"imp": 5}},
                               {"pattern": "cover", "enemies": {"founder": 1, "mage": 1, "imp": 2}},
                               {"pattern": "swarm", "enemies": {"imp": 6}}]}""").getAsJsonObject());
        Run run = RunManager.startRunUnchecked(p, l);
        h.assertTrue(run != null && run.waves().waveCount() == 3, "3 волны из раскладки, а не из конфига");
        h.assertTrue(run.waves().pattern(0).equals("pincer") && run.waves().pattern(2).equals("swarm"), "шаблоны волн");
        var pincer = run.spawnPoints("pincer", "imp");
        h.assertTrue(pincer.size() == 2, "клещи: две арки");
        double dz = pincer.get(0).z - run.center().getZ();
        h.assertTrue(dz < -6 && dz > -8, "клещи: точка в 3 блоках от арки, dz=" + dz);
        var mages = run.spawnPoints("cover", "mage");
        h.assertTrue(mages.stream().allMatch(v -> v.z - run.center().getZ() < 0), "прикрытие: маги в дальней половине");
        RunManager.endRun(run, RunManager.EndReason.DEATH);
        h.succeed();
    }

    // ------------------------------------------------------------------ очистка арены и повторное использование участка

    @GameTest(template = T, timeoutTicks = 400, batch = "run_cleanup")
    public static void arenaCleanup(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        h.assertTrue(run != null, "забег начался");
        ServerLevel level = h.getLevel().getServer().overworld();
        AABB box = run.arenaFull();
        int slot = run.slot;
        BlockPos c = run.center();
        h.assertFalse(level.getBlockState(c).isAir(), "пол арены построен");
        h.assertTrue(level.getForcedChunks().contains(new net.minecraft.world.level.ChunkPos(c).toLong()), "чанки арены держатся");
        CoalImp imp = ModRegistry.COAL_IMP.get().create(level);
        imp.moveTo(c.getX() + 2.5, c.getY() + 1, c.getZ() + 2.5);
        imp.core().runId = run.id();
        level.addFreshEntity(imp);
        h.startSequence()
                .thenExecuteAfter(5, () -> RunManager.endRun(run, RunManager.EndReason.DEATH))
                .thenExecute(() -> h.assertTrue(level.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof ServerPlayer)).isEmpty(),
                        "сущности забега удалены"))
                .thenWaitUntil(() -> h.assertTrue(RunManager.pendingClears() == 0, "очистка блоков идёт частями"))
                .thenExecute(() -> {
                    for (BlockPos bp : BlockPos.betweenClosed((int) box.minX, (int) box.minY, (int) box.minZ,
                            (int) box.maxX - 1, (int) box.maxY - 1, (int) box.maxZ - 1)) {
                        if (!level.getBlockState(bp).isAir()) h.fail("блок остался: " + bp + " " + level.getBlockState(bp));
                    }
                    h.assertFalse(level.getForcedChunks().contains(new net.minecraft.world.level.ChunkPos(c).toLong()), "чанки отпущены");
                    Run again = RunManager.startRunUnchecked(p);
                    h.assertTrue(again != null && again.slot == slot, "участок сетки используется повторно");
                    RunManager.endRun(again, RunManager.EndReason.DEATH);
                })
                .thenWaitUntil(() -> h.assertTrue(RunManager.pendingClears() == 0, "вторая очистка"))
                .thenExecute(p::discard)
                .thenSucceed();
    }

    // ------------------------------------------------------------------ выход из игры

    @GameTest(template = T, timeoutTicks = 200, batch = "run_logout")
    public static void logoutResets(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        Run run = RunManager.startRunUnchecked(p);
        h.assertTrue(run != null, "забег начался");
        h.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 0, "обычные предметы убраны на время забега");
        h.assertTrue(p.getInventory().getItem(0).is(ModRegistry.HAMMER.get()), "молот в руке");
        h.assertTrue(p.getMaxHealth() == (float) RazlomConfig.RUN_MAX_HEALTH.get().doubleValue(), "30 здоровья в забеге");
        h.assertTrue(p.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "блоки не ломаются (приключение)");
        // рывок через сервер: заряд и неуязвимость
        run.combat().requestDash(p, 0, 1);
        h.assertTrue(run.combat().dash().charges() == RazlomConfig.DASH_CHARGES.get() - 1, "рывок списал заряд");
        h.assertTrue(run.combat().isInvulnerable(p), "неуязвимость рывка");
        // выход из игры: настоящий путь PlayerList.remove → PlayerLoggedOutEvent
        h.getLevel().getServer().getPlayerList().remove(p);
        h.assertTrue(RunManager.get(p) == null && !RunManager.isActive(run.id()), "забег завершён при выходе");
        h.assertFalse(PlayerStash.hasStash(p), "тайник возвращён");
        h.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 5, "предметы возвращены");
        h.assertTrue(p.getMaxHealth() == 20f, "здоровье как в ваниле");
        h.assertTrue(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "режим игры восстановлен");
        h.assertTrue(p.blockPosition().equals(HubManager.SPAWN), "при следующем входе — в хабе: " + p.blockPosition());
        PlayerStash.leaveRun(p);
        h.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 5, "повторный leaveRun не стирает вещи");
        h.assertTrue(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "повторный leaveRun не меняет режим");

        // падение сервера посреди забега: тайник остался в данных игрока → при входе всё возвращается
        ServerPlayer q = h.makeMockServerPlayerInLevel();
        q.setGameMode(GameType.SURVIVAL);
        q.getInventory().clearContent();
        q.getInventory().add(new ItemStack(Items.EMERALD, 3));
        PlayerStash.enterRun(q);
        h.assertTrue(PlayerStash.hasStash(q) && q.getInventory().countItem(Items.EMERALD) == 0, "имитация незавершённого забега");
        ServerEvents.login(new PlayerEvent.PlayerLoggedInEvent(q));
        h.assertTrue(!PlayerStash.hasStash(q) && q.getInventory().countItem(Items.EMERALD) == 3, "при входе предметы вернулись");
        h.getLevel().getServer().getPlayerList().remove(q);
        h.succeed();
    }

    // ------------------------------------------------------------------ обычный мир не трогаем

    @GameTest(template = T, batch = "run_world")
    public static void noRunOutsideRazlomWorld(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(Items.DIAMOND, 2));
        ServerLevel level = h.getLevel().getServer().overworld();
        BlockPos c = RunManager.slotCenter(0);
        net.minecraft.world.level.block.state.BlockState before = level.getBlockState(c);
        int active = RunManager.activeCount();
        h.assertFalse(HubManager.isRazlomWorld(level.getServer()), "мир GameTest — обычный");
        h.assertTrue(RunManager.startRun(p) == null, "в обычном мире забег не начинается");
        BlockPos mask = new BlockPos(0, com.razlom.world.NecropolisHub.Y + 1, -14);
        h.assertTrue(HubManager.isMaskEntrance(level, mask), "координаты щели маски распознаны");
        ModRegistry.RIFT_PORTAL.get().defaultBlockState().entityInside(level, mask, p);
        h.assertTrue(RunManager.get(p) == null, "шаг в маску в обычном мире тоже не создаёт арену");
        h.assertTrue(RunManager.activeCount() == active, "забег не создан");
        h.assertTrue(level.getBlockState(c).equals(before), "блоки мира на месте сетки не тронуты");
        h.assertFalse(PlayerStash.hasStash(p), "вещи не убирались");
        h.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 2, "вещи на месте");
        h.getLevel().getServer().getPlayerList().remove(p);
        h.succeed();
    }

    // ------------------------------------------------------------------ дары загружены и выбор работает

    @GameTest(template = T, timeoutTicks = 200, batch = "run_boons")
    public static void boonPickStartsWave(GameTestHelper h) {
        h.assertTrue(BoonRegistry.all().size() >= 5, "загружено даров: " + BoonRegistry.all().size());
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        h.assertTrue(run.waves().wave() == -1, "до выбора дара волн нет");
        run.pickBoon(p, 0);
        h.assertTrue(run.loadout().all().isEmpty(), "издалека (от входа) дар не выбирается");
        Vec3 c = run.arenaCenter();
        h.startSequence()
                // чанк арены в мире GameTest генерируется с нуля — ждём, пока сфера появится в мире
                .thenWaitUntil(() -> h.assertFalse(run.offerDebug(p).contains("orb=none"), "сфера в мире: " + run.offerDebug(p)))
                .thenExecute(() -> p.teleportTo(c.x, c.y, c.z))
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(p).contains("shown=true"), "выбор показан у сферы: " + run.offerDebug(p)))
                .thenExecute(() -> {
                    p.teleportTo(c.x + 6, c.y, c.z); // показали выбор — и отошли
                    run.pickBoon(p, 0);
                    h.assertTrue(run.loadout().all().isEmpty(), "отойдя от сферы, дар выбрать нельзя");
                    p.teleportTo(c.x, c.y, c.z);
                    run.pickBoon(p, 0);
                    h.assertTrue(run.loadout().all().size() == 1, "у сферы дар получен: " + run.offerDebug(p));
                    h.assertTrue(run.loadout().all().get(0).def().slot().isSlot(), "первый дар школы — слотовый");
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().wave() == 0
                        && run.waves().state() == WaveController.State.FIGHT, "после выбора дара началась волна 1"))
                .thenExecute(() -> h.getLevel().getServer().getPlayerList().remove(p))
                .thenWaitUntil(() -> h.assertTrue(RunManager.pendingClears() == 0, "очистка"))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ ревью 2: убийство засчитывается один раз

    @GameTest(template = T, timeoutTicks = 100, batch = "run_kill")
    public static void killCountedOnce(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(p);
        run.loadout().add(BoonRegistry.get("razlom:discharge"), com.razlom.boon.BoonRarity.COMMON);
        run.loadout().add(BoonRegistry.get("razlom:recoil"), com.razlom.boon.BoonRarity.COMMON);
        run.combat().dash().tryConsume();
        run.combat().dash().tryConsume();
        CoalImp imp = h.spawn(ModRegistry.COAL_IMP.get(), new BlockPos(4, 1, 4));
        imp.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10);
        imp.setHealth(10);
        // удар с рывка 5 → цель жива → «Разряд» (молния 6) добивает её во вложенном вызове
        com.razlom.combat.Damage.playerHits(p, imp, 5f, com.razlom.combat.Damage.Kind.DASH_STRIKE, p.position(), false, false, 0, 0);
        h.assertTrue(imp.isDeadOrDying(), "цель добита молнией Разряда");
        h.assertTrue(run.stats().kills == 1, "убийство засчитано один раз: " + run.stats().kills);
        h.assertTrue(run.combat().dash().charges() == 1, "Отдача сработала один раз: зарядов " + run.combat().dash().charges());
        h.getLevel().getServer().getPlayerList().remove(p);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(RunManager.pendingClears() == 0, "очистка")).thenSucceed();
    }

    // ------------------------------------------------------------------ ревью 2: проверка данных и конфига

    @GameTest(template = T, batch = "logic")
    public static void dataValidation(GameTestHelper h) {
        // волны
        h.assertTrue(RazlomConfig.validWave("imp=4") && RazlomConfig.validWave("imp=3, founder=1,mage=2"), "верные волны");
        for (String bad : new String[]{"imp=abc", "dragon=1", "", "imp=0", "imp=4,", "imp", "imp=1=2"}) {
            h.assertFalse(RazlomConfig.validWave(bad), "неверная волна принята: '" + bad + "'");
        }
        h.assertFalse(RazlomConfig.waves().isEmpty(), "волны никогда не пусты");
        boolean threw = false;
        try { WaveController.parseWaves(List.of("imp=abc")); } catch (IllegalArgumentException e) { threw = true; }
        h.assertTrue(threw, "разбор неверной волны — понятная ошибка, а не падение посреди забега");

        // поля даров
        h.assertTrue(parseFails("{\"school\":\"storm\",\"slot\":\"strike\",\"rules\":[{\"event\":\"strike\",\"conditions\":[{\"type\":\"every_nth\"}],\"effects\":[]}]}"),
                "every_nth без n не загружается");
        h.assertTrue(parseFails("{\"school\":\"storm\",\"slot\":\"strike\",\"rules\":[{\"event\":\"hit\",\"effects\":[{\"type\":\"lightning\"}]}]}"),
                "lightning без damage не загружается");
        h.assertTrue(parseFails("{\"school\":\"flame\",\"slot\":\"strike\",\"rules\":[{\"event\":\"hit\",\"conditions\":[{\"type\":\"chance\",\"p\":2}]}]}"),
                "chance вне 0..1 не загружается");
        h.assertFalse(parseFails("{\"school\":\"storm\",\"slot\":\"strike\",\"rules\":[{\"event\":\"strike\",\"conditions\":[{\"type\":\"every_nth\",\"n\":3}],\"effects\":[{\"type\":\"lightning\",\"damage\":8}]}]}"),
                "верный дар загружается");

        // раскладки
        String ok = "{\"size\":21,\"wall_height\":5,\"pillar_height\":5,\"pillars\":[[5,5]],\"spawns\":[[8,8]],\"entry\":[0,8]}";
        RoomLayout l = RoomLayout.parse("t:ok", com.google.gson.JsonParser.parseString(ok).getAsJsonObject());
        h.assertTrue(ArenaBuilder.fullBox(BlockPos.ZERO, l).maxY >= l.pillarHeight() + 2, "фонарь на колонне внутри объёма очистки");
        h.assertTrue(layoutFails("{\"size\":21,\"pillars\":[[30,0]],\"spawns\":[[1,1]]}"), "колонна за стеной отклонена");
        h.assertTrue(layoutFails("{\"size\":21,\"wall_height\":5,\"pillar_height\":9,\"spawns\":[[1,1]]}"), "колонна выше стен отклонена");
        h.assertTrue(layoutFails("{\"size\":21,\"spawns\":[[1,1]],\"entry\":[0,10]}"), "вход в стене отклонён");
        h.assertTrue(layoutFails("{\"size\":21,\"spawns\":[]}"), "без спавнов отклонено");
        h.assertTrue(layoutFails("{\"size\":39,\"spawns\":[[1,1]]}"), "слишком большая комната отклонена");
        h.succeed();
    }

    private static boolean parseFails(String json) {
        try {
            com.razlom.boon.BoonDef.parse("t:t", com.google.gson.JsonParser.parseString(json).getAsJsonObject());
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    private static boolean layoutFails(String json) {
        try {
            RoomLayout.parse("t:t", com.google.gson.JsonParser.parseString(json).getAsJsonObject());
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    // ------------------------------------------------------------------ ревью 2: дальность поиска целей по фигуре

    @GameTest(template = T, batch = "logic")
    public static void farShapeFindsTargets(GameTestHelper h) {
        CoalImp imp = h.spawn(ModRegistry.COAL_IMP.get(), new BlockPos(4, 1, 4));
        Vec3 c = imp.position().add(14, 0, 0);
        AttackShape ring = new AttackShape.Circle(c.x, imp.getY(), c.z, 15f);
        h.assertTrue(com.razlom.combat.CombatState.enemiesIn(h.getLevel(), ring, c).contains(imp),
                "радиус 15 находит врага в 14 блоках (раньше поиск был ограничен ±12)");
        imp.discard();
        h.succeed();
    }

    private RazlomTests() {}
}
