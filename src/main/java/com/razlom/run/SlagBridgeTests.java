package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.block.DecorAnchorBlock;
import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class SlagBridgeTests {
    @GameTest(template = "empty", timeoutTicks = 520, batch = "slag_bridge")
    public static void bridgeSpawnsBothEndsAndCollapsesUnderEnemies(GameTestHelper h) {
        var layout = RoomLayout.Loader.get(SlagBridge.ID);
        h.assertTrue(layout != null && !layout.extra().start() && layout.extra().encounter().size() == 3,
                "мост имеет три волны и не входит в пул стартовых комнат");
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var run = RunManager.startRunUnchecked(player, layout);
        var center = run.center();
        var eastDeck = center.offset(3, 0, 1);
        var westDeck = center.offset(-3, 0, 1);
        var slag = center.offset(6, SlagBridge.FLOOR_Y, 0);
        h.assertTrue(run.level().getBlockState(center.offset(5, 0, 0)).isAir() && !run.level().isEmptyBlock(slag),
                "шлаковая яма открыта вдоль моста");
        h.assertTrue(run.level().getBlockState(center.offset(3, 1, 0)).is(Blocks.CRACKED_DEEPSLATE_BRICKS)
                && run.level().getBlockState(center.offset(-3, 1, 0)).is(Blocks.CRACKED_DEEPSLATE_BRICKS),
                "две треснувшие опоры");
        h.assertTrue(run.level().getBlockState(center.offset(3, 1, -1)).is(Blocks.STONECUTTER)
                && run.level().getBlockState(center.offset(7, 5, 4)).is(Blocks.WAXED_EXPOSED_CUT_COPPER)
                && run.level().getBlockState(center.offset(5, SlagBridge.FLOOR_Y + 1, 0)).is(Blocks.ORANGE_STAINED_GLASS),
                "пила, медная труба и светящаяся жила шлака на месте");
        for (var spawn : run.spawnPoints()) {
            var box = ModRegistry.COAL_IMP.get().getDimensions().makeBoundingBox(spawn);
            h.assertTrue(!run.level().getBlockCollisions(null, box).iterator().hasNext(),
                    "площадки около труб свободны для спавна: " + spawn);
        }
        int interval = run.combat().runTuning().minInterval();
        var victim = new Mob[1];
        run.waves().startNextWave(0);
        h.startSequence().thenWaitUntil(() -> {
                    var enemies = run.waves().aliveEntities();
                    double middle = run.arenaCenter().z;
                    h.assertTrue(enemies.stream().anyMatch(e -> e.getZ() < middle - 5)
                            && enemies.stream().anyMatch(e -> e.getZ() > middle + 5), "первая волна вышла с обоих концов");
                })
                .thenExecute(() -> {
                    for (var enemy : run.waves().aliveEntities()) ((Mob) enemy).setNoAi(true);
                    move(player, run, run.arenaCenter().add(2.4, 0, 0), -90);
                    run.combat().requestAttack(player);
                    h.assertTrue(!run.hazards().pendingBridgeCollapse(), "обычный удар не подрубает опору");
                })
                .thenExecuteAfter(interval, () -> run.combat().requestAttack(player))
                .thenExecuteAfter(interval, () -> {
                    run.combat().requestAttack(player);
                    h.assertTrue(run.hazards().pendingBridgeCollapse() && !run.level().isEmptyBlock(eastDeck),
                            "финишер начал предупреждение до обрушения");
                    var enemy = ModRegistry.COAL_IMP.get().create(run.level());
                    enemy.core().runId = run.id();
                    enemy.setNoAi(true);
                    enemy.moveTo(eastDeck.getX() + .5, eastDeck.getY() + 1, eastDeck.getZ() + .5, 0, 0);
                    run.level().addFreshEntity(enemy);
                    victim[0] = enemy;
                })
                .thenWaitUntil(() -> h.assertTrue(run.level().isEmptyBlock(eastDeck)
                        && !victim[0].isAlive() && run.stats().gold > 0, "падение засчитано окружению"))
                .thenWaitUntil(() -> h.assertTrue(player.tickCount >= 65,
                        "закончилась ванильная защита после входа"))
                .thenExecute(() -> {
                    h.assertTrue(run.level().isEmptyBlock(eastDeck.below()) && !run.level().isEmptyBlock(westDeck)
                            && !run.level().isEmptyBlock(center.offset(0, 0, 1))
                            && run.level().isEmptyBlock(center.offset(3, 1, -1)), "пила упала вместе с краем, проход цел");
                    player.setHealth(player.getMaxHealth());
                    player.invulnerableTime = 0;
                    move(player, run, Vec3.atBottomCenterOf(slag.above()), 180);
                })
                .thenWaitUntil(() -> h.assertTrue(player.getY() >= run.arenaCenter().y && player.getHealth() < player.getMaxHealth(),
                        "шлаковая яма возвращает игрока на площадку с уроном"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH))
                .thenWaitUntil(() -> h.assertTrue(run.level().isEmptyBlock(slag), "дно ямы очищено вместе с ареной"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 460, batch = "slag_bridge_mold")
    public static void castingMoldSpillsSlagAlongTheWalkway(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var run = RunManager.startRunUnchecked(player, RoomLayout.Loader.get(SlagBridge.ID));
        var center = run.center();
        var control = center.offset(0, 1, 2);
        var mold = ArenaDevice.moldAnchor(control);
        h.assertTrue(run.level().getBlockState(mold).is(ModRegistry.DECOR_ANCHOR.get())
                && "casting_mold".equals(DecorAnchorBlock.model(run.level().getBlockState(mold)).id),
                "над настилом висит модель изложницы");
        var targets = new Mob[2];
        run.waves().startNextWave(0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady() && !run.waves().aliveEntities().isEmpty()
                && run.level().isPositionEntityTicking(center.offset(0, 1, -4)), "арена и северный чанк загружены"))
                .thenExecute(() -> {
                    for (var enemy : run.waves().aliveEntities()) ((Mob) enemy).setNoAi(true);
                    move(player, run, run.arenaCenter().add(0, 0, 4), 180);
                    targets[0] = target(run, 0, -4);
                    targets[1] = target(run, 2, -4);
                    run.hazards().onSweep(player, new AABB(control), false);
                    h.assertTrue(!run.level().getBlockState(mold).getValue(DecorAnchorBlock.OPEN),
                            "возвратный путь молота не открывает изложницу");
                    run.hazards().onSweep(player, new AABB(control), true);
                    h.assertTrue(run.level().getBlockState(mold).getValue(DecorAnchorBlock.OPEN),
                            "бросок открыл изложницу и начал предупреждение");
                })
                .thenWaitUntil(() -> h.assertTrue(targets[0].getHealth() < targets[0].getMaxHealth(),
                        "шлаковая полоса обожгла цель на оси"))
                .thenExecute(() -> h.assertTrue(targets[1].getHealth() == targets[1].getMaxHealth(),
                        "враг сбоку от полосы не пострадал"))
                .thenWaitUntil(() -> h.assertTrue(!run.level().getBlockState(mold).getValue(DecorAnchorBlock.OPEN),
                        "изложница закрылась после выброса"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH))
                .thenWaitUntil(() -> h.assertTrue(run.level().isEmptyBlock(mold)
                        && run.level().isEmptyBlock(center.offset(0, 8, 2)), "подвес и модель очистились"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 460, batch = "slag_bridge_vista")
    public static void seeNecropolisFromDeckAndLandings(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var run = RunManager.startRunUnchecked(player, RoomLayout.Loader.get(SlagBridge.ID));
        var level = run.level();
        var center = run.center();
        for (int side : new int[]{-1, 1}) {
            h.assertTrue(level.getBlockState(center.offset(side * 8, 2, 1)).is(Blocks.BARRIER)
                    && !level.getBlockState(center.offset(side * 8, 2, 1))
                            .getCollisionShape(level, center.offset(side * 8, 2, 1)).isEmpty(),
                    "невидимая преграда удерживает игрока у бокового пролёта");
            h.assertTrue(level.isEmptyBlock(center.offset(side * 14, -2, 4))
                    && level.getBlockState(center.offset(side * 14, 0, 4)).is(Blocks.WAXED_WEATHERED_CUT_COPPER),
                    "просвет под нижним акведуком");
        }
        for (int[] sight : new int[][]{
                {1, -22, 0}, {-11, -20, -11}, {11, -19, 11},
                {1, 23, 0}, {-11, 19, -11}, {11, 21, 11}
        }) {
            var window = center.offset(sight[1], 2, sight[2]);
            h.assertTrue(level.getBlockState(window).is(Blocks.ORANGE_STAINED_GLASS)
                    && level.getBlockState(window.offset(Integer.signum(sight[1]), 0, 0)).is(Blocks.SHROOMLIGHT),
                    "за пролётом видно освещённое окно");
            assertSight(h, run, sight[0], window);
        }

        var chimney = center.offset(-28, 13, 4);
        var belfry = center.offset(26, 14, 0);
        var gutter = center.offset(14, 0, 4);
        var farWall = center.offset(SlagBridgeVista.EDGE_X, 13, 3);
        var spire = center.offset(28, SlagBridgeVista.TOP_Y, 0);
        var bell = center.offset(28, 10, 0);
        assertSight(h, run, 1, chimney);
        assertSight(h, run, 1, belfry);
        assertSight(h, run, 1, bell);
        h.assertTrue(level.getBlockState(bell).is(Blocks.BELL)
                && level.getBlockState(chimney.above(2)).is(Blocks.CAMPFIRE)
                && level.getBlockState(spire).is(Blocks.LIGHTNING_ROD)
                && level.getBlockState(farWall).is(Blocks.WAXED_OXIDIZED_CUT_COPPER),
                "труба и крыша колокольни видны за окнами террас");

        RunManager.endRun(run, RunManager.EndReason.DEATH);
        h.succeedWhen(() -> h.assertTrue(level.isEmptyBlock(chimney.above(2))
                && level.isEmptyBlock(spire) && level.isEmptyBlock(farWall) && level.isEmptyBlock(gutter),
                "очистка комнаты убрала дальние крыши, трубы и акведук"));
    }

    @GameTest(template = "empty", timeoutTicks = 700, batch = "final_wave")
    public static void finalWavesSpawnAndComplete(GameTestHelper h) {
        var runs = new java.util.ArrayList<Run>();
        for (String room : new String[]{"slag_bridge", "foundry_reverse", "columbarium"}) {
            var player = h.makeMockServerPlayerInLevel();
            player.setGameMode(GameType.SURVIVAL);
            var run = RunManager.startRunUnchecked(player, RoomLayout.Loader.get("razlom:" + room));
            run.waves().startEncounter();
            runs.add(run);
        }
        var lastWaveSpawned = new java.util.HashSet<Long>();
        h.succeedWhen(() -> {
            for (var run : runs) {
                var waves = run.waves();
                if (waves.hasCurrentWaveEnemies()) {
                    if (waves.isLastWave()) lastWaveSpawned.add(run.id());
                    waves.aliveEntities().forEach(net.minecraft.world.entity.Entity::discard);
                }
            }
            h.assertTrue(lastWaveSpawned.size() == runs.size()
                    && runs.stream().allMatch(run -> run.phase() == Run.Phase.CLEARED),
                    "последняя волна каждого зала появилась и открыла выходы: "
                            + runs.stream().map(run -> run.layout().id() + "=" + run.waves().wave() + "/"
                            + run.waves().state() + "/" + run.waves().aliveCount()).toList());
            for (var run : runs) RunManager.endRun(run, RunManager.EndReason.DEATH);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 340, batch = "final_wave_spawn")
    public static void bossUsesAlternateSpawnWhenEntranceIsBlocked(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var fixture = RoomLayout.parse("test:blocked_boss_entrance", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-3]],
                 "encounter":[{"pattern":"plain","enemies":{"name_keeper":1}}]}
                """).getAsJsonObject());
        var run = RunManager.startRunUnchecked(player, fixture);
        var anchor = run.spawnPoints().getFirst();
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                run.level().setBlock(BlockPos.containing(anchor.add(x, 0, z)), Blocks.BLACKSTONE.defaultBlockState(),
                        ArenaBuilder.FLAGS);
            }
        }
        run.waves().startEncounter();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.waves().fighting()
                        && run.waves().aliveEntities().size() == 1, "босс появился, несмотря на перекрытый вход"))
                .thenExecute(() -> {
                    var boss = run.waves().aliveEntities().getFirst();
                    h.assertTrue(boss instanceof com.razlom.entity.NameKeeper && boss.distanceToSqr(anchor) > 16,
                            "босс вышел через запасную точку за пределами заблокированного входа");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 950, batch = "slag_bridge_route")
    public static void bridgeCanBeEnteredClearedAndLeftThroughPortals(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var run = RunManager.startRunUnchecked(player, RoomLayout.Loader.get("razlom:columbarium"));
        player.getAbilities().invulnerable = true;
        run.stats().rooms = 3;
        for (int i = 0; i < 32; i++) {
            run.rollDoors(false);
            h.assertTrue(run.doors().stream().filter(door -> SlagBridge.ID.equals(door.destination()))
                    .noneMatch(door -> door.mod() == Run.Modifier.SMOKE || door.mod() == Run.Modifier.ALARM),
                    "модификаторы сохраняют вид на город и порядок волн");
        }
        int toBridge = java.util.stream.IntStream.range(0, run.doors().size())
                .filter(index -> SlagBridge.ID.equals(run.doors().get(index).destination()))
                .findFirst().orElseThrow();
        boolean itemReward = run.doors().get(toBridge).reward() == Run.Reward.ITEM;
        run.onWaveCleared(2, true);
        takePortal(run, player, toBridge);

        var level = run.level();
        var bridge = run.center();
        h.assertTrue(SlagBridge.matches(run.layout()) && run.stats().rooms == 4
                && run.entryPos().equals(ArenaBuilder.standPos(bridge, 0, 15))
                && player.position().distanceToSqr(run.entryPos()) < 0.01, "портал ведёт на южную площадку");
        for (int[] door : run.exits()) {
            h.assertTrue(!level.getBlockState(bridge.offset(door[0], 1, door[1])).is(ModRegistry.RIFT_PORTAL.get())
                    && !level.getBlockState(bridge.offset(door[0], 5, door[1])).is(Blocks.SEA_LANTERN),
                    "северные ворота закрыты и не горят во время боя");
        }
        var eye = bridge.above(2);
        var guide = bridge.offset(2, 1, 6);
        var sequence = h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(
                        level.getBrightness(net.minecraft.world.level.LightLayer.SKY, eye) < 15
                                && level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, guide) >= 8,
                        "свод ослабил дневной свет, а решётки освещают маршрут"));
        for (int wave = 0; wave < 3; wave++) {
            int index = wave;
            sequence.thenWaitUntil(() -> h.assertTrue(run.waves().wave() == index && run.waves().fighting(),
                            "волна " + (index + 1) + " вышла целиком через обычное прохождение"))
                    .thenExecute(() -> {
                        var enemies = run.waves().aliveEntities();
                        h.assertTrue(enemies.size() == run.waves().plannedCount(index), "появился полный состав волны");
                        if (index < 2) {
                            double mid = run.arenaCenter().z;
                            h.assertTrue(enemies.stream().anyMatch(e -> e.getZ() < mid - 5)
                                    && enemies.stream().anyMatch(e -> e.getZ() > mid + 5),
                                    "враги зашли с обоих концов");
                        } else {
                            h.assertTrue(enemies.stream().anyMatch(e -> e.getType() == ModRegistry.ELITE_FOUNDER.get())
                                    && enemies.stream().filter(e -> e.getType() == ModRegistry.URN_BEARER.get()).count() == 2,
                                    "вышли литейщик и два урноноса");
                        }
                        enemies.forEach(e -> ((Mob) e).setNoAi(true));
                        enemies.stream().skip(1).forEach(net.minecraft.world.entity.Entity::discard);
                    }).thenExecuteAfter(5, () -> {
                        h.assertTrue(run.waves().wave() == index && run.phase() == Run.Phase.ARENA,
                                "последний враг удерживает текущую волну");
                        run.waves().aliveEntities().forEach(net.minecraft.world.entity.Entity::discard);
                    });
        }
        sequence.thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "мост зачищен"))
                .thenExecute(() -> {
                    for (int[] door : run.exits()) {
                        h.assertTrue(level.getBlockState(bridge.offset(door[0], 1, door[1])).is(ModRegistry.RIFT_PORTAL.get())
                                && level.getBlockState(bridge.offset(door[0], 5, door[1])).is(Blocks.SEA_LANTERN),
                                "оба выхода открылись и загорелись");
                    }
                    for (int z = -15; z <= 15; z++) {
                        var point = ArenaBuilder.standPos(bridge, -1, z);
                        var floor = BlockPos.containing(point).below();
                        h.assertTrue(level.getBlockState(floor).isFaceSturdy(level, floor, net.minecraft.core.Direction.UP)
                                && !level.getBlockCollisions(player, player.getDimensions(player.getPose()).makeBoundingBox(point))
                                        .iterator().hasNext(), "проход мимо изложницы свободен на z=" + z);
                    }
                    int normal = run.doors().getFirst().inferno() ? 1 : 0;
                    if (itemReward) {
                        h.assertTrue(run.lootOffer() != null, "мост выдал предмет за зачистку");
                        takePortal(run, player, normal);
                        h.assertTrue(run.stats().rooms == 4, "портал дождался решения по предмету");
                        run.chooseLoot(player, 4, false);
                    }
                    takePortal(run, player, normal);
                    h.assertTrue(run.stats().rooms == 5 && !SlagBridge.matches(run.layout()), "портал ведёт в пятую комнату");
                })
                .thenWaitUntil(() -> h.assertTrue(level.isEmptyBlock(bridge.above(10))
                        && level.isEmptyBlock(bridge.offset(2, -1, 6)), "свод и светильники удалены при выходе"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH))
                .thenSucceed();
    }

    private static void takePortal(Run run, ServerPlayer player, int index) {
        int[] door = run.exits().get(index);
        var portal = run.center().offset(door[0], 1, door[1]);
        move(player, run, Vec3.atBottomCenterOf(portal), 180);
        run.level().getBlockState(portal).entityInside(run.level(), portal, player);
    }

    private static void assertSight(GameTestHelper h, Run run, int z, BlockPos target) {
        var eye = ArenaBuilder.standPos(run.center(), 0, z).add(0, 1.62, 0);
        var hit = run.level().clip(new ClipContext(eye, Vec3.atCenterOf(target), ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, CollisionContext.empty()) {
            @Override
            public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
                return state.is(Blocks.BARRIER) ? Shapes.empty() : super.getBlockShape(state, level, pos);
            }
        });
        h.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(target),
                "обзор с z=" + z + " до " + target + " перекрыт в " + hit.getBlockPos()
                        + " блоком " + run.level().getBlockState(hit.getBlockPos()).getBlock());
    }

    private static Mob target(Run run, int x, int z) {
        var enemy = ModRegistry.COAL_IMP.get().create(run.level());
        enemy.core().runId = run.id();
        enemy.setNoAi(true);
        var pos = ArenaBuilder.standPos(run.center(), x, z);
        enemy.moveTo(pos.x, pos.y, pos.z, 0, 0);
        run.level().addFreshEntity(enemy);
        return enemy;
    }

    private static void move(ServerPlayer player, Run run, Vec3 pos, float yaw) {
        player.teleportTo(run.level(), pos.x, pos.y, pos.z, yaw, 0);
        player.setDeltaMovement(Vec3.ZERO);
    }
}
