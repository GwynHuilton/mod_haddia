package com.razlom.gametest;

import com.razlom.Razlom;
import com.razlom.RazlomConfig;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.entity.EnemyCore;
import com.razlom.entity.SlagGrabber;
import com.razlom.registry.ModRegistry;
import com.razlom.run.RoomLayout;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(Razlom.MODID)
@net.neoforged.neoforge.gametest.PrefixGameTestTemplate(false)
public final class SlagGrabberTests {
    private static SlagGrabber spawn(Run run, Vec3 c) {
        SlagGrabber b = ModRegistry.SLAG_GRABBER.get().create(run.level());
        b.core().runId = run.id(); b.applyConfigStats(); b.core().cooldown = 0;
        b.moveTo(c.x, c.y, c.z, 0, 0); b.yBodyRot = 0; b.yHeadRot = 0;
        run.level().addFreshEntity(b); return b;
    }
    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel(); p.setGameMode(GameType.SURVIVAL); return p;
    }
    private static void move(ServerPlayer p, Vec3 c) { p.teleportTo(c.x, c.y, c.z); p.setDeltaMovement(Vec3.ZERO); }

    @GameTest(template = "empty", timeoutTicks = 260, batch = "slag_warning")
    public static void warningDirectionAndOpenCore(GameTestHelper h) {
        ServerPlayer p = player(h); Run run = RunManager.startRunUnchecked(p); Vec3 c = run.arenaCenter();
        SlagGrabber[] b = new SlagGrabber[1]; AttackShape[] shape = new AttackShape[1]; float[] hp = new float[1];
        h.startSequence().thenExecuteAfter(65, () -> move(p, c.add(0, 0, 3.4)))
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> { b[0] = spawn(run,c); hp[0] = p.getHealth(); })
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase() == EnemyCore.WINDUP, "понятный замах"))
                .thenExecute(() -> { shape[0] = b[0].core().shape; move(p,c.add(3.4,0,0)); })
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(b[0].core().phase() == EnemyCore.WINDUP && p.getHealth() == hp[0], "урона во время предупреждения нет");
                    h.assertTrue(b[0].core().shape == shape[0] && Math.abs(b[0].getYRot()) < 0.01, "форма и направление не доводятся за игроком");
                })
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase() == EnemyCore.RECOVER, "после удара перегрев"))
                .thenExecute(() -> h.assertTrue(p.getHealth() == hp[0], "уклонение в сторону спасает"))
                .thenWaitUntil(() -> h.assertTrue(b[0].coreExposed(), "створки открыли ядро"))
                .thenExecute(() -> {
                    float dealt = Damage.playerHits(p,b[0],10,Damage.Kind.STRIKE,p.position(),false,true,0,0);
                    h.assertTrue(Math.abs(dealt - 10 * RazlomConfig.SLAG_CORE_MULT.get()) < .01, "ядро реально получает усиленный урон");
                    b[0].core().setPhase(EnemyCore.MOVE,0);
                    dealt = Damage.playerHits(p,b[0],10,Damage.Kind.STRIKE,p.position(),false,true,0,0);
                    h.assertTrue(Math.abs(dealt - 5 * RazlomConfig.SLAG_CLOSED_MULT.get()) < .01, "закрытая броня ослабляет урон");
                    RunManager.endRun(run,RunManager.EndReason.DEATH);
                    h.assertTrue(b[0].bossViewers() == 0, "полоса очищена после завершения забега");
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 500, batch = "slag_damage")
    public static void slamAndWideSweepHitOnce(GameTestHelper h) {
        ServerPlayer p = player(h); Run run = RunManager.startRunUnchecked(p); Vec3 c = run.arenaCenter();
        SlagGrabber[] b = new SlagGrabber[1]; float[] hp = new float[1];
        h.startSequence().thenExecuteAfter(65, () -> move(p,c.add(0,0,3.2)))
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> { b[0]=spawn(run,c); hp[0]=p.getHealth(); })
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase() == EnemyCore.ACTIVE,"прямой удар состоялся"))
                .thenExecute(() -> h.assertTrue(Math.abs(hp[0]-p.getHealth()-RazlomConfig.SLAG_SLAM_DAMAGE.get()*Run.damageForRoom(1))<.01,"реальный урон прямого удара"))
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase() == EnemyCore.RECOVER,"открыто окно ответа"))
                .thenExecute(() -> {
                    h.assertTrue(Math.abs(hp[0]-p.getHealth()-RazlomConfig.SLAG_SLAM_DAMAGE.get()*Run.damageForRoom(1))<.01,"один удар не наносит повторный урон");
                    run.heal(p,100); move(p,c.add(0,0,3.2)); hp[0]=p.getHealth();
                    b[0].core().setPhase(EnemyCore.MOVE,0); b[0].core().cooldown=0;
                })
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase()==EnemyCore.WINDUP && b[0].attackKind()==SlagGrabber.SWEEP,"у бокового удара свой замах"))
                .thenExecute(() -> {
                    h.assertTrue(b[0].core().shape instanceof AttackShape.Arc a && a.arcDeg()>120,"широкий сектор отличается от прямого удара");
                    move(p,c.add(Math.sin(Math.toRadians(65))*3,0,Math.cos(Math.toRadians(65))*3));
                })
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase()==EnemyCore.ACTIVE,"боковой удар состоялся"))
                .thenExecute(() -> {
                    h.assertTrue(Math.abs(hp[0]-p.getHealth()-RazlomConfig.SLAG_SWEEP_DAMAGE.get()*Run.damageForRoom(1))<.01,"боковой удар попадает сбоку в свой сектор");
                    RunManager.endRun(run,RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 320, batch = "slag_combo")
    public static void overloadComboKeepsFullOpening(GameTestHelper h) {
        ServerPlayer p=player(h),other=player(h); Run run=RunManager.startRunUnchecked(p);Vec3 c=run.arenaCenter();
        p.getAbilities().invulnerable=true;
        SlagGrabber[] b=new SlagGrabber[1];long[] began=new long[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(),"арена готова"))
                .thenExecute(() -> { move(p,c.add(0,0,3.2));move(other,c.add(2,0,3.2));b[0]=spawn(run,c);b[0].setHealth(b[0].getMaxHealth()*.49f); })
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase()==EnemyCore.WINDUP && b[0].attackKind()==SlagGrabber.SLAM,"первый замах комбо"))
                .thenExecute(() -> {
                    h.assertTrue(b[0].overloaded(),"вторая фаза ниже половины HP");
                    h.assertTrue(Math.abs(b[0].getAttributeValue(Attributes.MOVEMENT_SPEED)-SlagGrabber.chaseSpeed(true))<.001,"движение активнее");
                    b[0].startSeenByPlayer(other);
                    h.assertTrue(b[0].bossViewers()==1,"полоса только у владельца забега");
                })
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase()==EnemyCore.ACTIVE,"первый удар"))
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase()==EnemyCore.WINDUP && b[0].attackKind()==SlagGrabber.SWEEP,"второй удар тоже предупреждён"))
                .thenExecute(() -> {
                    h.assertFalse(b[0].coreExposed(),"между ударами нет ложного окна ядра");
                    h.assertTrue(Math.abs(b[0].getYRot())<.01,"комбо не разворачивается мгновенно");
                })
                .thenExecuteAfter(5, () -> h.assertTrue(b[0].core().phase()==EnemyCore.WINDUP,"второй замах не мгновенный"))
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase()==EnemyCore.RECOVER,"после двух ударов перегрев"))
                .thenExecute(() -> began[0]=run.level().getGameTime())
                .thenExecuteAfter(20, () -> h.assertTrue(b[0].core().phase()==EnemyCore.RECOVER && b[0].coreExposed(),"во второй фазе сохранено заметное окно контратаки"))
                .thenWaitUntil(() -> h.assertTrue(b[0].core().phase()==EnemyCore.MOVE,"перегрев завершён"))
                .thenExecute(() -> {
                    h.assertTrue(run.level().getGameTime()-began[0]>=RazlomConfig.ticks(RazlomConfig.SLAG_OVERHEAT),"полная длительность перегрева сохранена");
                    var tag=new net.minecraft.nbt.CompoundTag();b[0].saveWithoutId(tag);
                    SlagGrabber loaded=ModRegistry.SLAG_GRABBER.get().create(run.level());loaded.load(tag);
                    h.assertTrue(loaded.overloaded(),"перегрузка сохраняется в NBT");
                    RunManager.endRun(run,RunManager.EndReason.DEATH);
                    h.assertTrue(b[0].bossViewers()==0,"полоса исчезла при очистке");
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 250, batch = "slag_armor_eruption")
    public static void spamDoesNotInterruptEruption(GameTestHelper h) {
        ServerPlayer p = player(h);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        SlagGrabber[] boss = new SlagGrabber[1];
        float[] health = new float[1];

        h.startSequence().thenExecuteAfter(65, () -> move(p, c.add(0, 0, 3.2)))
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена загружена"))
                .thenExecute(() -> {
                    boss[0] = spawn(run, c);
                    boss[0].setHealth(boss[0].getMaxHealth() * 0.45f);
                    health[0] = p.getHealth();
                })
                .thenWaitUntil(() -> h.assertTrue(boss[0].core().phase() == EnemyCore.WINDUP && boss[0].attackKind() == SlagGrabber.SLAM, "замах перегрузки"))
                .thenExecute(() -> move(p, c.add(0, 0, 5.25)))
                .thenExecuteFor(6, () -> {
                    Damage.playerHits(p, boss[0], 6, Damage.Kind.STRIKE, p.position(), false, true, 1.0, 8);
                    h.assertTrue(boss[0].core().hitStop() == 0, "удары не сбивают замах под бронёй");
                })
                .thenWaitUntil(() -> h.assertTrue(boss[0].core().phase() == EnemyCore.ACTIVE || boss[0].core().phase() == EnemyCore.RECOVER, "удар состоялся"))
                .thenExecute(() -> h.assertTrue(p.getHealth() == health[0], "игрок вне зоны прямого удара"))
                .thenExecuteAfter(8, () -> h.assertTrue(p.getHealth() == health[0], "выброс даёт время уйти"))
                .thenWaitUntil(() -> h.assertTrue(p.getHealth() < health[0], "шлаковый выброс достал за пределами взмаха"))
                .thenExecute(() -> {
                    h.assertTrue(Math.abs(health[0] - p.getHealth() - SlagGrabber.ERUPTION_DAMAGE * Run.damageForRoom(1)) < 0.01,
                            "попал только выброс шлака");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1500, batch = "slag_three_phases")
    public static void foundryPhasesValvesAndCleanup(GameTestHelper h) {
        ServerPlayer p = player(h);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:arena_01"));
        p.getAbilities().invulnerable = true;
        RunManager.advance(run, 0);
        RunManager.advance(run, 0);
        h.assertTrue("razlom:columbarium".equals(run.layout().id()), "маршрут через Колумбарий");
        run.onWaveCleared(2, true);
        int[] exit = run.exits().get(1);
        var portal = run.center().offset(exit[0], 1, exit[1]);
        run.level().getBlockState(portal).entityInside(run.level(), portal, p);
        h.assertTrue("razlom:slag_foundry".equals(run.layout().id()) && run.pendingReward() == Run.Reward.RARE_BOON,
                "зал достижим через дверь Колумбария");
        var center = run.center();
        var c = run.arenaCenter();
        var original = run.level().getBlockState(center);
        var column = center.offset(-7, 1, -4);
        var mold = center.offset(0, 1, -15);
        var lit = com.razlom.block.ArenaControlBlock.LIT;
        SlagGrabber[] slot = new SlagGrabber[1];
        long[] opened = new long[1];
        var valves = run.layout().extra().hazards().stream().filter(hazard -> hazard.type().equals("valve")).toList();
        h.assertTrue(valves.size() == 4, "четыре паровых клапана");

        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && !run.waves().aliveEntities().isEmpty(), "босс появился"))
                .thenExecute(() -> {
                    slot[0] = (SlagGrabber) run.waves().aliveEntities().getFirst();
                    h.assertTrue(slot[0].getMaxHealth() == RazlomConfig.SLAG_FOUNDRY_HEALTH.get().floatValue()
                            && slot[0].getMaxHealth() == 900 && slot[0].foundryPhase() == 1, "900 HP без скрытого множителя");
                    move(p, c);
                })
                .thenWaitUntil(() -> h.assertTrue(triggerCount(run, "slag_pool") > 0, "второй перелив дошёл до центра"))
                .thenExecute(() -> {
                    p.getAbilities().invulnerable = false;
                    move(p, c);
                })
                .thenWaitUntil(() -> h.assertTrue(run.telemetry().report().rooms().getLast().damageBySource().keySet()
                        .stream().anyMatch(name -> name.startsWith("hazard:slag_floor")), "стояние в центре опасно"))
                .thenExecute(() -> {
                    p.getAbilities().invulnerable = true;
                    move(p, c.add(0, 0, 12));
                })
                .thenWaitUntil(() -> h.assertTrue(slot[0].coreExposed() && slot[0].incomingDamageMultiplier() == 2,
                        "после третьего перелива ядро открывается"))
                .thenExecute(() -> slot[0].setHealth(540))
                .thenWaitUntil(() -> h.assertTrue(slot[0].foundryPhase() == 2, "достигнуты Отливки"))
                .thenExecute(() -> {
                    h.assertTrue(run.level().getBlockState(mold).getValue(com.razlom.block.DecorAnchorBlock.OPEN), "изложница раскрылась");
                    h.assertTrue(run.level().getBlockState(center.offset(-5, 0, 0)).is(net.minecraft.world.level.block.Blocks.SHROOMLIGHT)
                            && run.level().getBlockState(center.offset(-5, 0, 9)).is(net.minecraft.world.level.block.Blocks.POLISHED_DEEPSLATE),
                            "каналы и мостики");
                })
                .thenWaitUntil(() -> h.assertTrue(!run.level().getEntitiesOfClass(com.razlom.entity.Founder.class, run.arenaInner(),
                        mob -> mob.getPersistentData().getBoolean("RazlomSlagSummon")).isEmpty(), "болваны появились"))
                .thenExecute(() -> {
                    var casting = run.level().getEntitiesOfClass(com.razlom.entity.Founder.class, run.arenaInner(),
                            mob -> mob.getPersistentData().getBoolean("RazlomSlagSummon")).getFirst();
                    casting.setNoAi(true);
                    casting.teleportTo(column.getX() + 0.5, column.getY(), column.getZ() + 0.5);
                    move(p, c.add(0, 0, 12));
                })
                .thenWaitUntil(() -> h.assertTrue(run.level().getBlockState(column).is(net.minecraft.world.level.block.Blocks.CHISELED_POLISHED_BLACKSTONE),
                        "через 12 секунд болван застыл"))
                .thenExecute(() -> {
                    Vec3 point = Vec3.atBottomCenterOf(column);
                    move(p, point.add(0, 0, 2.25));
                    run.hazards().onStrike(p, new AttackShape.Circle(p.getX(), p.getY(), p.getZ(), 3));
                    h.assertTrue(run.level().isEmptyBlock(column) && triggerCount(run, "slag_shards") > 0, "финишер разбивает отливку");
                    useValves(run, p, slot[0], valves.getFirst());
                })
                .thenWaitUntil(() -> h.assertTrue(slot[0].tempered(), "первый клапан закалил ядро"))
                .thenExecute(() -> {
                    h.assertTrue(slot[0].incomingDamageMultiplier() == 2.5f, "множитель закалки 2,5");
                    h.assertTrue(slot[0].core().phaseDuration() == 120, "окно 6 секунд");
                    useValves(run, p, slot[0], valves.get(1));
                })
                .thenWaitUntil(() -> h.assertTrue(triggerCount(run, "slag_quench") >= 2, "вторая закалка"))
                .thenExecute(() -> {
                    var clogged = valves.get(2).pos();
                    h.assertFalse(run.level().getBlockState(center.offset(clogged[0], 1, clogged[1])).getValue(lit), "босс заткнул третий клапан");
                    slot[0].setNoAi(false);
                    slot[0].setHealth(250);
                })
                .thenWaitUntil(() -> h.assertTrue(slot[0].foundryPhase() == 3, "достигнут Расплав"))
                .thenExecute(() -> {
                    h.assertFalse(run.level().getBlockState(center).equals(original), "центр залит шлаком");
                    move(p, c.add(10, 0, 8));
                })
                .thenWaitUntil(() -> h.assertTrue(triggerCount(run, "slag_leap") > 0 || triggerCount(run, "slag_lob") >= 4, "серия выстрелов и прыжок"))
                .thenWaitUntil(() -> {
                    int flooded = 0;
                    for (int x : new int[]{-10, 0, 10}) for (int z : new int[]{-8, 8}) {
                        if (!run.level().getBlockState(center.offset(x, 0, z)).is(net.minecraft.world.level.block.Blocks.POLISHED_BLACKSTONE_BRICKS)) flooded++;
                    }
                    h.assertTrue(flooded > 0, "платформа утонула после предупреждения");
                })
                .thenExecute(() -> {
                    var remaining = valves.stream().filter(v -> run.level().getBlockState(center.offset(v.pos()[0], 1, v.pos()[1]))
                            .getValue(lit)).toList();
                    h.assertTrue(remaining.size() == 1, "остался ровно один клапан");
                    useValves(run, p, slot[0], remaining.getFirst());
                })
                .thenWaitUntil(() -> h.assertTrue(triggerCount(run, "slag_quench") >= 3 && slot[0].tempered(), "финальная закалка"))
                .thenExecute(() -> {
                    h.assertTrue(slot[0].core().phaseDuration() == 160, "финальное окно 8 секунд");
                    opened[0] = run.stats().gold;
                    Damage.playerHits(p, slot[0], 10000, Damage.Kind.STRIKE, p.position(), false, true, 0, 0);
                })
                .thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "бой завершён"))
                .thenExecute(() -> {
                    h.assertTrue(run.stats().gold == opened[0] + 80 && run.level().getBlockState(center).equals(original),
                            "наградные 80 золота и исходный пол");
                    for (int[] door : run.exits()) h.assertTrue(run.level().getBlockState(center.offset(door[0], 1, door[1]))
                            .is(ModRegistry.RIFT_PORTAL.get()), "оба выхода открылись");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static int triggerCount(Run run, String key) {
        return run.telemetry().report().rooms().getLast().environmentTriggersByWave().values().stream()
                .mapToInt(triggers -> triggers.getOrDefault(key, 0)).sum();
    }

    private static void useValves(Run run, ServerPlayer p, SlagGrabber boss, com.razlom.run.RoomExtra.Hazard valve) {
        var direction = net.minecraft.core.Direction.byName(valve.dir());
        var control = run.center().offset(valve.pos()[0], 1, valve.pos()[1]);
        Vec3 target = Vec3.atBottomCenterOf(control.relative(direction, 4));
        Vec3 step = Vec3.atBottomCenterOf(control.relative(direction.getOpposite(), 2));
        boss.setNoAi(true);
        boss.teleportTo(target.x, target.y, target.z);
        boss.setDeltaMovement(Vec3.ZERO);
        move(p, step);
        run.hazards().onStrike(p, new AttackShape.Circle(step.x, step.y, step.z, 3));
    }

    @GameTest(template = "empty", timeoutTicks = 440, batch = "slag_rush")
    public static void slagRushCommitsToWarnedLine(GameTestHelper h) {
        ServerPlayer p = player(h);
        Run run = RunManager.startRunUnchecked(p);
        Vec3 c = run.arenaCenter();
        SlagGrabber[] slot = new SlagGrabber[1];
        float[] hp = new float[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> {
                    move(p, c.add(0, 0, 7));
                    hp[0] = p.getHealth();
                    slot[0] = spawn(run, c);
                    slot[0].setHealth(slot[0].getMaxHealth() * RazlomConfig.SLAG_THRESHOLD.get().floatValue() * 0.9f);
                })
                .thenWaitUntil(() -> h.assertTrue(slot[0].attackKind() == SlagGrabber.RUSH
                        && slot[0].core().phase() == EnemyCore.WINDUP && slot[0].core().shape instanceof AttackShape.Line,
                        "на отход отвечает размеченным рывком"))
                .thenExecute(() -> move(p, c.add(4, 0, 7)))
                .thenWaitUntil(() -> h.assertTrue(slot[0].core().phase() == EnemyCore.RECOVER, "рывок закончился"))
                .thenExecute(() -> {
                    h.assertTrue(slot[0].getZ() > c.z + 5 && Math.abs(slot[0].getX() - c.x) < 1,
                            "босс физически прошёл по первоначальному направлению");
                    h.assertTrue(p.getHealth() == hp[0], "боковое уклонение спасает");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static void advanceWithEliteChance(Run run) {
        run.rollDoors(false);
        // Для этого seed первые три возможных броска проходят порог 0,35 после выбора раскладки.
        run.level().getRandom().setSeed(4104);
        RunManager.advance(run, 0);
    }
    private static void finalWave(Run run) {
        run.waves().aliveEntities().forEach(net.minecraft.world.entity.Entity::discard);
        while (run.waves().wave() < run.waves().waveCount() - 1) run.waves().startNextWave(0);
    }

    @GameTest(template = "empty", timeoutTicks = 500, batch = "slag_foundry_route")
    public static void eliteOnlyFoundryFromRoomThreeOnce(GameTestHelper h) {
        ServerPlayer p = player(h);
        Run run = RunManager.startRunUnchecked(p, RoomLayout.Loader.get("razlom:foundry"));
        p.getAbilities().invulnerable = true;
        h.assertTrue(RoomLayout.Loader.get("razlom:arena_01").extra().encounter().stream().noneMatch(w->w.enemies().containsKey("slag_grabber")),"первая арена не заменена");
        h.startSequence().thenWaitUntil(()->h.assertTrue(run.areaReady(),"первая Литейная готова"))
                .thenExecute(()->finalWave(run))
                .thenWaitUntil(()->h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size()==run.waves().plannedCount(run.waves().wave()),"на ранней Литейной обычный финал"))
                .thenExecute(()->{advanceWithEliteChance(run);advanceWithEliteChance(run);})
                .thenWaitUntil(()->h.assertTrue(run.areaReady() && run.waves().wave() >= 0,"третья комната готова"))
                .thenExecute(()->{h.assertTrue(run.stats().rooms==3 && run.layout().extra().theme().equals("foundry_hall"),"вернулись в Литейную в комнате 3");h.assertTrue(run.waves().plannedCount(run.waves().waveCount() - 1) == 1, "назначена отдельная волна Шлакохвата");finalWave(run);})
                .thenWaitUntil(()->h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size()==1,"элитный финал состоит из мини-босса"))
                .thenExecute(()->{
                    h.assertTrue(run.waves().aliveEntities().get(0) instanceof SlagGrabber,"реально создан slag_grabber");
                    var b=run.waves().aliveEntities().get(0);h.assertTrue(run.level().noCollision(b,b.getBoundingBox()),"босс появляется в свободном центре");
                    advanceWithEliteChance(run);advanceWithEliteChance(run);
                })
                .thenWaitUntil(()->h.assertTrue(run.areaReady() && run.waves().wave() >= 0,"пятая комната готова"))
                .thenExecute(()->finalWave(run))
                .thenWaitUntil(()->h.assertTrue(run.waves().fighting() && run.waves().aliveEntities().size()==run.waves().plannedCount(run.waves().wave()),"в пятой комнате усиленная обычная волна без повторного босса"))
                .thenExecute(()->{
                    h.assertTrue(run.waves().aliveEntities().stream().noneMatch(e->e instanceof SlagGrabber),"не больше одного случайного Шлакохвата за забег");
                    RunManager.endRun(run,RunManager.EndReason.DEATH);
                }).thenSucceed();
    }
}
