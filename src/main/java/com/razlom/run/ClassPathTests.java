package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.boon.BoonDef;
import com.razlom.boon.BoonOffers;
import com.razlom.boon.Loadout;
import com.razlom.net.Messages;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class ClassPathTests {
    @GameTest(template = "empty", timeoutTicks = 360, batch = "class_branches")
    public static void twoArchersChooseIndependentBranches(GameTestHelper h) {
        var first = player(h);
        var second = player(h);
        first.getPersistentData().putString("RazlomClass", "ARCHER");
        second.getPersistentData().putString("RazlomClass", "ARCHER");
        ArcherBow.LONG.save(second);
        var fixture = RoomLayout.parse("test:classes", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6],[5,4],[-5,4]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":2,"archer":1}}]}
                """).getAsJsonObject());
        Run archer = RunManager.startRun(first, fixture, true);
        Run teammate = RunManager.startRun(second, fixture, true);
        h.assertTrue(first.getMainHandItem().is(Items.BOW)
                && second.getMainHandItem().is(com.razlom.registry.ModRegistry.LONG_BOW.get()), "выданы разные луки");
        h.assertTrue(archer.archerBow() == ArcherBow.SHORT && teammate.archerBow() == ArcherBow.LONG
                && RiftClass.fromWeapon(second.getMainHandItem()) == RiftClass.ARCHER, "оба оружия относятся к Лучнику");
        h.assertTrue(archer.combat().runTuning().minInterval() < teammate.combat().runTuning().minInterval(),
                "сервер сообщает клиентам разные интервалы выстрела");
        h.assertTrue(archer.choosingBranch() && teammate.choosingBranch() && archer.waves().wave() < 0
                && archer.offerDebug(first).contains("orb=none"), "сначала ветка, затем сфера");
        Messages.ClassPick.handle(new Messages.ClassPick(net.minecraft.core.BlockPos.ZERO, teammate.id(), 0), first);
        h.assertTrue(archer.choosingBranch() && teammate.choosingBranch(), "чужой выбор недоступен");
        archer.chooseBranch(first, 1);
        teammate.chooseBranch(second, 2);
        archer.chooseBranch(first, 0);
        h.assertTrue(archer.branch() == RiftClass.Branch.POISON && teammate.branch() == RiftClass.Branch.FROST, "разные ветки и защита от повторного выбора");
        h.assertTrue(!RiftClass.HAMMER.branches().stream().flatMap(branch -> branch.schools().stream())
                .anyMatch(Set.of(BoonDef.School.SUMMON, BoonDef.School.LIGHT, BoonDef.School.POISON)::contains), "запрет трёх школ для молота");
        for (var type : RiftClass.values()) for (var branch : type.branches()) {
            var offer = BoonOffers.rollFiltered(new Loadout(), branch.schools(), RandomSource.create(55), Set.of());
            h.assertTrue(offer.size() == 3 && offer.stream().allMatch(option -> branch.schools().contains(option.def().school())),
                    type + " / " + branch + " выдаёт три подходящих дара");
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(archer.areaReady() && teammate.areaReady(), "две арены загружены"))
                .thenWaitUntil(() -> h.assertTrue(!archer.offerDebug(first).contains("orb=none"), "сфера появилась после ветки"))
                .thenExecute(() -> move(first, archer.arenaCenter(), 180))
                .thenWaitUntil(() -> h.assertTrue(archer.offerDebug(first).contains("shown=true"), "открылся первый выбор даров"))
                .thenExecute(() -> {
                    archer.pickBoon(first, 0);
                    h.assertTrue(archer.loadout().all().stream().allMatch(owned -> owned.def().school() == BoonDef.School.POISON)
                            && !archer.loadout().all().isEmpty(), "сервер выдал дар яда");
                    archer.waves().startNextWave(0);
                })
                .thenWaitUntil(() -> h.assertTrue(archer.waves().fighting() && !archer.waves().aliveEntities().isEmpty(), "бой идёт"))
                .thenExecute(() -> {
                    var target = (net.minecraft.world.entity.Mob) archer.waves().aliveEntities().getFirst();
                    archer.waves().aliveEntities().stream().filter(mob -> mob != target).forEach(net.minecraft.world.entity.Entity::discard);
                    Vec3 center = archer.arenaCenter();
                    target.setNoAi(true);
                    target.moveTo(center.x, center.y, center.z - 8, 0, 0);
                    move(first, center, 180);
                    float hp = target.getHealth();
                    var wall = archer.center().offset(0, 2, -4);
                    archer.level().setBlock(wall, Blocks.BASALT.defaultBlockState(), ArenaBuilder.FLAGS);
                    archer.combat().requestAttack(first);
                    h.assertTrue(target.getHealth() == hp, "стрела не проходит через стену");
                    archer.level().removeBlock(wall, false);
                    archer.combat().requestSpecial(first, 180);
                    h.assertTrue(target.getHealth() < hp, "лучник бьёт на расстоянии");
                    RunManager.endRun(archer, RunManager.EndReason.DEATH);
                    RunManager.endRun(teammate, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "class_cards")
    public static void bothBowsKeepAllArcherBranches(GameTestHelper h) {
        var first = player(h);
        var second = player(h);
        first.getPersistentData().putString("RazlomClass", "ARCHER");
        second.getPersistentData().putString("RazlomClass", "ARCHER");
        ArcherBow.LONG.save(second);
        var fixture = RoomLayout.Loader.fallback();
        var shortbow = new Run(first.server, 1, first, 0, net.minecraft.core.BlockPos.ZERO, fixture);
        var longbow = new Run(second.server, 2, second, 0, net.minecraft.core.BlockPos.ZERO, fixture);
        h.assertTrue(ArcherBow.SHORT.reach() < ArcherBow.LONG.reach()
                && ArcherBow.SHORT.aimWidth() > ArcherBow.LONG.aimWidth(), "длинный лук стреляет дальше и требует точности");
        for (int index = 0; index < RiftClass.ARCHER.branches().size(); index++) {
            var branch = RiftClass.ARCHER.branches().get(index);
            shortbow.prepareClass(first);
            longbow.prepareClass(second);
            shortbow.chooseBranch(first, index);
            longbow.chooseBranch(second, index);
            h.assertTrue(shortbow.branch() == branch && longbow.branch() == branch, "оба лука поддерживают ветку " + branch);
            var shortOffers = BoonOffers.rollForClass(shortbow.loadout(), shortbow.branch().schools(),
                    shortbow.combatClass(), RandomSource.create(110), Set.of());
            var longOffers = BoonOffers.rollForClass(longbow.loadout(), longbow.branch().schools(),
                    longbow.combatClass(), RandomSource.create(110), Set.of());
            h.assertTrue(shortOffers.size() == 3 && shortOffers.stream().map(o -> o.def().id()).toList()
                    .equals(longOffers.stream().map(o -> o.def().id()).toList()), "одинаковые дары для ветки " + branch);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "class_cards")
    public static void cardsStayInTheirClassAndBranch(GameTestHelper h) {
        var cases = java.util.Map.of(
                RiftClass.HAMMER, RiftClass.Branch.STORM, RiftClass.ARCHER, RiftClass.Branch.STORM,
                RiftClass.SWORD, RiftClass.Branch.LIGHT, RiftClass.MAGE, RiftClass.Branch.SUMMON);
        for (var entry : cases.entrySet()) {
            var type = entry.getKey();
            var branch = entry.getValue();
            var loadout = new Loadout();
            var first = BoonOffers.rollForClass(loadout, branch.schools(), type, RandomSource.create(110), Set.of());
            var signature = first.getFirst().def();
            h.assertTrue(signature.classes().equals(Set.of(type)) && branch.schools().contains(signature.school()),
                    "подходящая карта класса " + type);
            h.assertTrue(first.stream().allMatch(option -> option.def().availableFor(type)
                    && branch.schools().contains(option.def().school())), "пул соответствует классу и ветке");
            var rejected = first.stream().map(option -> option.def().id()).collect(java.util.stream.Collectors.toSet());
            var reroll = BoonOffers.rollForClass(loadout, branch.schools(), type, RandomSource.create(120), rejected);
            h.assertTrue(reroll.stream().allMatch(option -> option.def().availableFor(type)
                    && branch.schools().contains(option.def().school())), "рерол сохраняет ограничения");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "class_cards")
    public static void newCardsAppearOnlyForTheirClassAndBranch(GameTestHelper h) {
        record Card(String name, RiftClass type, RiftClass.Branch branch) {}
        var cards = java.util.List.of(
                new Card("ice_anvil", RiftClass.HAMMER, RiftClass.Branch.FROST),
                new Card("soul_recall", RiftClass.HAMMER, RiftClass.Branch.SOUL),
                new Card("radiant_parry", RiftClass.SWORD, RiftClass.Branch.LIGHT),
                new Card("grave_circle", RiftClass.SWORD, RiftClass.Branch.DECAY),
                new Card("venom_fletching", RiftClass.ARCHER, RiftClass.Branch.POISON),
                new Card("rime_escape", RiftClass.ARCHER, RiftClass.Branch.FROST),
                new Card("cinder_focus", RiftClass.MAGE, RiftClass.Branch.FLAME),
                new Card("spatial_aegis", RiftClass.MAGE, RiftClass.Branch.SPACE));
        for (var card : cards) {
            String id = "razlom:" + card.name();
            var def = com.razlom.boon.BoonRegistry.get(id);
            h.assertTrue(def != null && def.classes().equals(Set.of(card.type()))
                    && card.branch().schools().contains(def.school()), "классовая карта зарегистрирована: " + id);
            var exclude = com.razlom.boon.BoonRegistry.all().stream()
                    .filter(other -> !other.classes().isEmpty() && !other.id().equals(id))
                    .map(BoonDef::id).collect(java.util.stream.Collectors.toSet());
            var offer = BoonOffers.rollForClass(new Loadout(), card.branch().schools(), card.type(),
                    RandomSource.create(110), exclude);
            h.assertTrue(!offer.isEmpty() && offer.getFirst().def().id().equals(id), "карта выпадает в своей ветке: " + id);
            for (var other : RiftClass.values()) {
                if (other == card.type()) continue;
                h.assertTrue(!def.availableFor(other), "чужому классу карта недоступна: " + id);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "class_cards")
    public static void weaponCardsRespectWeaponBranchAndReplacement(GameTestHelper h) {
        var all = com.razlom.boon.BoonRegistry.all();
        for (var weapon : WeaponId.values()) {
            var cards = all.stream().filter(def -> def.weapon() == weapon).toList();
            h.assertTrue(cards.size() == 1, "у оружия есть свой дар: " + weapon);
            var card = cards.getFirst();
            var schools = Set.of(card.school());
            h.assertTrue(weapon.type().branches().stream().anyMatch(branch -> branch.schools().contains(card.school())),
                    "дар доступен хотя бы в одной ветке: " + card.id());
            var otherSlotCard = all.stream().filter(def -> def.weapon() == null && def.slot() == card.slot()
                    && def.availableFor(weapon.type())).findFirst().orElseThrow();
            var loadout = new Loadout();
            loadout.add(otherSlotCard, com.razlom.boon.BoonRarity.COMMON);
            var offers = BoonOffers.rollForWeapon(loadout, schools, weapon.type(), weapon, RandomSource.create(42), Set.of());
            h.assertTrue(offers.getFirst().def().equals(card) && offers.getFirst().replaces().def().equals(otherSlotCard),
                    "свой дар предложен с указанием заменяемого: " + card.id());
            for (var other : WeaponId.values()) {
                if (other == weapon) continue;
                var wrong = BoonOffers.rollForWeapon(new Loadout(), schools, other.type(), other, RandomSource.create(42), Set.of());
                h.assertTrue(wrong.stream().noneMatch(offer -> offer.def().equals(card)), "чужое оружие не получает " + card.id());
            }
            var reroll = BoonOffers.rollForWeapon(loadout, schools, weapon.type(), weapon,
                    RandomSource.create(42), Set.of(card.id()));
            h.assertTrue(reroll.stream().noneMatch(offer -> offer.def().equals(card)), "есть свежие варианты на реролле: " + card.id());
            var differentBranch = BoonOffers.rollForWeapon(loadout, Set.of(BoonDef.School.DUO), weapon.type(), weapon,
                    RandomSource.create(42), Set.of());
            h.assertTrue(differentBranch.stream().noneMatch(offer -> offer.def().equals(card)), "чужая школа не выдаёт " + card.id());
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "bow_tempo")
    public static void shortbowAppliesVenomSoonerInTheSameRoom(GameTestHelper h) {
        var first = player(h);
        var second = player(h);
        first.getPersistentData().putString("RazlomClass", "ARCHER");
        second.getPersistentData().putString("RazlomClass", "ARCHER");
        ArcherBow.LONG.save(second);
        var layout = RoomLayout.parse("test:bow_tempo", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":1}}]}
                """).getAsJsonObject());
        var shortRun = RunManager.startRun(first, layout, true);
        var longRun = RunManager.startRun(second, layout, true);
        var venom = com.razlom.boon.BoonRegistry.get("razlom:venom_fletching");
        for (var run : java.util.List.of(shortRun, longRun)) {
            run.chooseBranch(run.player(), RiftClass.ARCHER.branches().indexOf(RiftClass.Branch.POISON));
            run.loadout().add(venom, com.razlom.boon.BoonRarity.COMMON);
            run.waves().startNextWave(0);
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(shortRun.areaReady() && longRun.areaReady()
                && !shortRun.waves().aliveEntities().isEmpty() && !longRun.waves().aliveEntities().isEmpty(), "цели появились"))
                .thenExecute(() -> {
                    for (var run : java.util.List.of(shortRun, longRun)) {
                        var target = bowTarget(run);
                        target.setNoAi(true);
                        target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(120);
                        target.setHealth(120);
                        shootBowAtTarget(run);
                    }
                })
                .thenExecuteAfter(ArcherBow.SHORT.interval(), () -> shootBowAtTarget(shortRun))
                .thenExecuteAfter(ArcherBow.SHORT.interval(), () -> shootBowAtTarget(shortRun))
                .thenExecuteAfter(ArcherBow.LONG.interval() - 2 * ArcherBow.SHORT.interval(), () -> shootBowAtTarget(longRun))
                .thenExecuteAfter(20, () -> {
                    float shortDirect = ArcherBow.SHORT.damage(false) * 2 + ArcherBow.SHORT.damage(true);
                    float longDirect = ArcherBow.LONG.damage(false) * 2;
                    h.assertTrue(bowTarget(shortRun).getHealth() < 120 - shortDirect,
                            "три коротких выстрела успели наложить яд");
                    h.assertTrue(Math.abs(bowTarget(longRun).getHealth() - (120 - longDirect)) < .01,
                            "два длинных выстрела ещё не наложили яд");
                    RunManager.endRun(shortRun, RunManager.EndReason.DEATH);
                    RunManager.endRun(longRun, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static net.minecraft.world.entity.Mob bowTarget(Run run) {
        return (net.minecraft.world.entity.Mob) run.waves().aliveEntities().getFirst();
    }

    private static void shootBowAtTarget(Run run) {
        Vec3 center = run.arenaCenter();
        bowTarget(run).moveTo(center.x, center.y, center.z, 0, 0);
        var archer = run.player();
        archer.teleportTo(run.level(), center.x, center.y, center.z + 6, 180, 9);
        run.combat().requestAttack(archer);
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "weapon_boon_effects")
    public static void emberStaffIgnitesTargetsBeforeCinderExplosion(GameTestHelper h) {
        var mage = player(h);
        mage.getPersistentData().putString("RazlomClass", "MAGE");
        var layout = RoomLayout.parse("test:ember_staff", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":1}}]}
                """).getAsJsonObject());
        var run = RunManager.startRun(mage, layout, true);
        run.chooseBranch(mage, RiftClass.MAGE.branches().indexOf(RiftClass.Branch.FLAME));
        run.loadout().add(com.razlom.boon.BoonRegistry.get("razlom:cinder_focus"), com.razlom.boon.BoonRarity.COMMON);
        run.waves().startNextWave(0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady() && !run.waves().aliveEntities().isEmpty(), "цель появилась"))
                .thenExecute(() -> {
                    var target = (com.razlom.entity.CoalImp) run.waves().aliveEntities().getFirst();
                    target.setNoAi(true);
                    target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(60);
                    target.setHealth(60);
                    Vec3 center = run.arenaCenter();
                    target.moveTo(center.x, center.y, center.z, 0, 0);
                    mage.teleportTo(run.level(), center.x, center.y, center.z + 6, 180, 9);
                    h.assertTrue(target.core().burnStacks() == 0, "цель ещё не горит");
                    run.combat().requestAttack(mage);
                    h.assertTrue(target.core().burnStacks() == 1, "Жаровня сама подожгла цель");
                    float before = target.getHealth();
                    run.combat().requestSpecial(mage, 180);
                    h.assertTrue(before - target.getHealth() > 7 && target.core().burnStacks() > 1,
                            "огненное заклинание взорвало горящую цель");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "weapon_boon_effects")
    public static void hammerBoonTargetsFirstEnemyThatTakesDamage(GameTestHelper h) {
        var hammer = player(h);
        var run = RunManager.startRunUnchecked(hammer);
        var marker = BoonDef.parse("test:hammer_target", com.google.gson.JsonParser.parseString("""
                {"school":"flame","slot":"strike","rules":[{"event":"strike","effects":[{"type":"add_burn","stacks":1}]}]}
                """).getAsJsonObject());
        run.loadout().add(marker, com.razlom.boon.BoonRarity.COMMON);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> {
                    var center = run.arenaCenter();
                    move(hammer, center, 180);
                    var guard = com.razlom.registry.ModRegistry.ELITE_FOUNDER.get().create(run.level());
                    var imp = com.razlom.registry.ModRegistry.COAL_IMP.get().create(run.level());
                    guard.setNoAi(true);
                    imp.setNoAi(true);
                    guard.core().runId = run.id();
                    imp.core().runId = run.id();
                    guard.moveTo(center.x, center.y, center.z - 1.75, 0, 0);
                    imp.moveTo(center.x + 1.25, center.y, center.z - 1.85, 0, 0);
                    run.level().addFreshEntity(guard);
                    run.level().addFreshEntity(imp);
                    var arc = new com.razlom.combat.AttackShape.Arc(center.x, center.y, center.z, 180, 120, 3.5f);
                    h.assertTrue(com.razlom.combat.CombatState.enemiesIn(run.level(), arc, center).getFirst() == guard
                            && guard.directionalMultiplier(hammer.position(), false) == 0, "щит блокирует удар по первой цели");
                    run.combat().requestAttack(hammer);
                    h.assertTrue(guard.core().burnStacks() == 0 && imp.core().burnStacks() == 1, "дар сработал по задетой цели");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "hammer_weapon")
    public static void lightHammerSwingsFasterAndReturns(GameTestHelper h) {
        var first = player(h);
        var second = player(h);
        first.getPersistentData().putString("RazlomClass", "HAMMER");
        second.getPersistentData().putString("RazlomClass", "HAMMER");
        HammerWeapon.LIGHT.save(second);
        var layout = RoomLayout.parse("test:hammer_weapon", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6],[5,4],[-5,4]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":2}}]}
                """).getAsJsonObject());
        var standard = RunManager.startRun(first, layout, true);
        var light = RunManager.startRun(second, layout, true);
        h.assertTrue(first.getMainHandItem().is(HammerWeapon.STANDARD.item())
                && second.getMainHandItem().is(HammerWeapon.LIGHT.item()), "игроки получили выбранные молоты");
        int standardTicks = standard.combat().runTuning().minInterval();
        h.assertTrue(light.combat().runTuning().minInterval() < standardTicks, "лёгкий молот быстрее");
        int soul = RiftClass.HAMMER.branches().indexOf(RiftClass.Branch.SOUL);
        standard.chooseBranch(first, soul);
        light.chooseBranch(second, soul);
        standard.waves().startNextWave(0);
        light.waves().startNextWave(0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(standard.areaReady() && light.areaReady()
                && standard.waves().aliveEntities().size() == 2 && light.waves().aliveEntities().size() == 2,
                "на каждой арене появились две цели"))
                .thenExecute(() -> {
                    float standardDamage = testHammerSwingAndThrow(h, standard, first);
                    float lightDamage = testHammerSwingAndThrow(h, light, second);
                    h.assertTrue(lightDamage > 0 && lightDamage < standardDamage, "лёгкий молот наносит меньше урона за удар");
                })
                .thenWaitUntil(() -> h.assertTrue(!standard.combat().hammerFlying() && !light.combat().hammerFlying(),
                        "оба молота вернулись"))
                .thenExecute(() -> {
                    h.assertTrue(first.getHealth() > 13 && second.getHealth() > 13,
                            "Возврат души сработал у обоих молотов");
                    RunManager.endRun(standard, RunManager.EndReason.DEATH);
                    RunManager.endRun(light, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static float testHammerSwingAndThrow(GameTestHelper h, Run run, ServerPlayer player) {
        Vec3 center = run.arenaCenter();
        var targets = run.waves().aliveEntities().stream().map(net.minecraft.world.entity.Mob.class::cast).toList();
        var near = targets.getFirst();
        var far = targets.getLast();
        for (var target : targets) {
            target.setNoAi(true);
            target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
            target.setHealth(100);
        }
        near.moveTo(center.x, center.y, center.z - 1.8, 0, 0);
        far.moveTo(center.x, center.y, center.z - 3.2, 0, 0);
        move(player, center, 180);
        run.combat().requestAttack(player);
        float damage = 100 - near.getHealth();
        boolean light = run.hammerWeapon() == HammerWeapon.LIGHT;
        h.assertTrue((far.getHealth() == 100) == light, "цель на краю достаёт только обычный молот");
        player.setHealth(13);
        player.getFoodData().setFoodLevel(6);
        run.loadout().add(com.razlom.boon.BoonRegistry.get("razlom:soul_recall"), com.razlom.boon.BoonRarity.COMMON);
        run.combat().requestSpecial(player, 180);
        h.assertTrue(run.combat().hammerFlying() && run.level().getEntitiesOfClass(com.razlom.entity.ThrownHammer.class,
                run.arenaInner(), thrown -> thrown.isLightHammer() == light).size() == 1, "модель соответствует брошенному молоту");
        return damage;
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "sword_weapon")
    public static void heavySwordSwingsWiderAndKeepsGuard(GameTestHelper h) {
        var first = player(h);
        var second = player(h);
        first.getPersistentData().putString("RazlomClass", "SWORD");
        second.getPersistentData().putString("RazlomClass", "SWORD");
        SwordWeapon.HEAVY.save(second);
        var layout = RoomLayout.parse("test:sword_weapon", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6],[5,4],[-5,4]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":2}}]}
                """).getAsJsonObject());
        var standard = RunManager.startRun(first, layout, true);
        var heavy = RunManager.startRun(second, layout, true);
        h.assertTrue(first.getMainHandItem().is(Items.IRON_SWORD)
                && second.getMainHandItem().is(SwordWeapon.HEAVY.item())
                && RiftClass.fromWeapon(second.getMainHandItem()) == RiftClass.SWORD
                && first.getOffhandItem().is(Items.SHIELD) && second.getOffhandItem().is(Items.SHIELD),
                "оба варианта выданы со щитом");
        var standardTuning = standard.combat().runTuning();
        var heavyTuning = heavy.combat().runTuning();
        h.assertTrue(heavyTuning.minInterval() == standardTuning.minInterval() + 6
                && heavyTuning.window() == standardTuning.window() + 6, "тяжёлый меч увеличивает интервал и окно комбо");
        standard.chooseBranch(first, 0);
        heavy.chooseBranch(second, 0);
        h.assertTrue(standard.branch() == RiftClass.Branch.LIGHT && heavy.branch() == RiftClass.Branch.LIGHT,
                "оба меча поддерживают Свет");
        standard.waves().startNextWave(0);
        heavy.waves().startNextWave(0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(standard.areaReady() && heavy.areaReady()
                && standard.waves().aliveEntities().size() == 2 && heavy.waves().aliveEntities().size() == 2,
                "на каждой арене появились две цели"))
                .thenExecute(() -> {
                    float standardDamage = testSwordHitAndGuard(h, standard, first);
                    float heavyDamage = testSwordHitAndGuard(h, heavy, second);
                    h.assertTrue(standardDamage > 0 && heavyDamage > standardDamage, "тяжёлый меч наносит больше урона");
                    RunManager.endRun(standard, RunManager.EndReason.DEATH);
                    RunManager.endRun(heavy, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    private static float testSwordHitAndGuard(GameTestHelper h, Run run, ServerPlayer player) {
        Vec3 center = run.arenaCenter();
        var targets = run.waves().aliveEntities().stream().map(net.minecraft.world.entity.Mob.class::cast).toList();
        var front = targets.getFirst();
        var flank = targets.getLast();
        for (var target : targets) {
            target.setNoAi(true);
            target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(60);
            target.setHealth(60);
        }
        front.moveTo(center.x, center.y, center.z - 2, 0, 0);
        flank.moveTo(center.x + 3.1, center.y, center.z - 1.45, 0, 0);
        move(player, center, 180);
        run.combat().requestAttack(player);
        float damage = 60 - front.getHealth();
        boolean wideHit = flank.getHealth() < 60;
        h.assertTrue(wideHit == (run.swordWeapon() == SwordWeapon.HEAVY),
                "боковая цель попала только под широкий взмах");
        run.combat().requestAttack(player);
        h.assertTrue(front.getHealth() == 60 - damage, "повторное нажатие не сбрасывает интервал");
        run.loadout().add(com.razlom.boon.BoonRegistry.get("razlom:radiant_parry"), com.razlom.boon.BoonRarity.COMMON);
        h.assertTrue(run.combat().classAbilities().guarded(player, front.position(), front, 8) == 8,
                "до активации щит не снижает урон");
        run.combat().requestSpecial(player, 180);
        h.assertTrue(run.combat().classAbilities().guarded(player, center.add(0, 0, 2), null, 8) == 8,
                "щит не прикрывает спину");
        float beforeGuard = front.getHealth();
        h.assertTrue(run.combat().classAbilities().guarded(player, front.position(), front, 8) == 2
                && front.getHealth() < beforeGuard, "защита и Светлый ответ работают с обоими мечами");
        return damage;
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "mage_staff")
    public static void bindingStaffTradesDamageForControl(GameTestHelper h) {
        var spellbinder = player(h);
        var binder = player(h);
        spellbinder.getPersistentData().putString("RazlomClass", "MAGE");
        binder.getPersistentData().putString("RazlomClass", "MAGE");
        MageStaff.BINDING.save(binder);
        var layout = RoomLayout.parse("test:mage_staff", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6],[5,4],[-5,4]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":2}}]}
                """).getAsJsonObject());
        var standard = RunManager.startRun(spellbinder, layout, true);
        var binding = RunManager.startRun(binder, layout, true);
        h.assertTrue(standard.mageStaff() == MageStaff.SPELLBINDER && binding.mageStaff() == MageStaff.BINDING
                && binder.getMainHandItem().is(MageStaff.BINDING.item())
                && RiftClass.fromWeapon(binder.getMainHandItem()) == RiftClass.MAGE, "игроки получили выбранные посохи");
        var branch = RiftClass.Branch.SPACE;
        int branchIndex = RiftClass.MAGE.branches().indexOf(branch);
        standard.chooseBranch(spellbinder, branchIndex);
        binding.chooseBranch(binder, branchIndex);
        h.assertTrue(standard.branch() == branch && binding.branch() == branch, "оба посоха выбрали Пространство");
        standard.waves().startNextWave(0);
        binding.waves().startNextWave(0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(standard.areaReady() && binding.areaReady()
                && standard.waves().aliveEntities().size() == 2 && binding.waves().aliveEntities().size() == 2,
                "на каждой арене появились две цели"))
                .thenExecute(() -> {
                    float standardDamage = testStaffHit(h, standard, spellbinder, false);
                    float bindingDamage = testStaffHit(h, binding, binder, true);
                    h.assertTrue(bindingDamage > 0 && bindingDamage < standardDamage, "посох оков наносит меньше прямого урона");
                    for (var run : java.util.List.of(standard, binding)) {
                        var mage = run.player();
                        run.loadout().add(com.razlom.boon.BoonRegistry.get("razlom:spatial_aegis"),
                                com.razlom.boon.BoonRarity.COMMON);
                        run.combat().requestSpecial(mage, 180);
                        h.assertTrue(mage.getAbsorptionAmount() == 3, "дар Пространства сработал у " + run.mageStaff());
                        RunManager.endRun(run, RunManager.EndReason.DEATH);
                    }
                }).thenSucceed();
    }

    private static float testStaffHit(GameTestHelper h, Run run, ServerPlayer player, boolean control) {
        Vec3 center = run.arenaCenter();
        var targets = run.waves().aliveEntities().stream().map(net.minecraft.world.entity.Mob.class::cast).toList();
        var primary = targets.getFirst();
        var adjacent = targets.getLast();
        primary.setNoAi(true);
        adjacent.setNoAi(true);
        primary.moveTo(center.x, center.y, center.z, 0, 0);
        adjacent.moveTo(center.x + 2.2, center.y, center.z, 0, 0);
        player.teleportTo(run.level(), center.x, center.y, center.z + 6, 180, 9);
        player.setDeltaMovement(Vec3.ZERO);
        float primaryHp = primary.getHealth();
        float adjacentHp = adjacent.getHealth();
        run.combat().requestAttack(player);
        var slow = net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN;
        h.assertTrue((adjacent.getHealth() < adjacentHp) == control && primary.hasEffect(slow) == control
                && adjacent.hasEffect(slow) == control, "урон и замедление по площади у " + run.mageStaff());
        return primaryHp - primary.getHealth();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "class_magic")
    public static void spellbinderStaffCastsSpatialAegis(GameTestHelper h) {
        var player = player(h);
        player.getPersistentData().putString("RazlomClass", "MAGE");
        Run run = RunManager.startRun(player, RoomLayout.Loader.fallback(), true);
        h.assertTrue(player.getMainHandItem().is(com.razlom.registry.ModRegistry.SPELLBINDER_STAFF.get())
                && RiftClass.fromWeapon(player.getMainHandItem()) == RiftClass.MAGE, "маг получил посох");
        run.chooseBranch(player, RiftClass.MAGE.branches().indexOf(RiftClass.Branch.SPACE));
        run.loadout().add(com.razlom.boon.BoonRegistry.get("razlom:spatial_aegis"), com.razlom.boon.BoonRarity.COMMON);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(run.areaReady(), "арена готова"))
                .thenExecute(() -> {
                    run.combat().requestSpecial(player, 180);
                    h.assertTrue(player.getAbsorptionAmount() == 3, "заклинание Пространства дало щит");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "class_magic")
    public static void mageCanSummonAndControlEnemies(GameTestHelper h) {
        var player = player(h);
        player.getPersistentData().putString("RazlomClass", "MAGE");
        var fixture = RoomLayout.parse("test:mage", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6],[5,4],[-5,4]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":2,"archer":1}}]}
                """).getAsJsonObject());
        Run run = RunManager.startRun(player, fixture, true);
        player.getAbilities().invulnerable = true;
        run.chooseBranch(player, 0);
        run.waves().startNextWave(0);
        var target = new net.minecraft.world.entity.Mob[1];
        var initialHealth = new float[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady() && run.waves().fighting()
                        && !run.waves().aliveEntities().isEmpty(), "цели появились"))
                .thenExecute(() -> {
                    Vec3 center = run.arenaCenter();
                    move(player, center.add(0, 0, 5), 180);
                    target[0] = (net.minecraft.world.entity.Mob) run.waves().aliveEntities().getFirst();
                    target[0].setNoAi(true);
                    target[0].getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(120);
                    target[0].setHealth(120);
                    target[0].moveTo(center.x, center.y, center.z, 0, 0);
                    run.waves().aliveEntities().stream().filter(mob -> mob != target[0]).forEach(net.minecraft.world.entity.Entity::discard);
                    run.combat().requestSpecial(player, 180);
                    h.assertTrue(!run.level().getEntitiesOfClass(net.minecraft.world.entity.animal.Wolf.class,
                            run.arenaInner(), ally -> ally.getPersistentData().getLong("RazlomRun") == run.id()).isEmpty(),
                            "ПКМ в ветке Призыва вызвала волка");
                    var abilities = run.combat().classAbilities();
                    abilities.portal(player, target[0].position(), 1);
                    h.assertTrue(target[0].getScale() < 1, "портал изменил форму врага");
                    initialHealth[0] = target[0].getHealth();
                    abilities.field(target[0].position(), 1);
                })
                .thenWaitUntil(() -> h.assertTrue(target[0].getHealth() < initialHealth[0], "поле и призыв работают в бою"))
                .thenExecute(() -> {
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                    h.assertTrue(run.level().getEntitiesOfClass(net.minecraft.world.entity.animal.Wolf.class, run.arenaInner()).isEmpty(),
                            "союзник удалён при очистке участка");
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 480, batch = "summon_kill")
    public static void summonedAllyKillCanSummonAnother(GameTestHelper h) {
        var player = player(h);
        player.getPersistentData().putString("RazlomClass", "MAGE");
        var fixture = RoomLayout.parse("test:summon_kill", com.google.gson.JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6],[5,4],[-5,4]],
                 "encounter":[{"pattern":"plain","enemies":{"imp":2,"archer":1}}]}
                """).getAsJsonObject());
        Run run = RunManager.startRun(player, fixture, true);
        player.getAbilities().invulnerable = true;
        run.chooseBranch(player, 0);
        run.loadout().add(com.razlom.boon.BoonRegistry.get("razlom:summon_command"), com.razlom.boon.BoonRarity.COMMON);
        run.waves().startNextWave(0);
        var victim = new net.minecraft.world.entity.Mob[1];
        var second = new net.minecraft.world.entity.Mob[1];
        var skeleton = new net.minecraft.world.entity.monster.Skeleton[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady() && run.waves().fighting()
                        && run.waves().aliveEntities().size() >= 2, "две цели на арене"))
                .thenExecute(() -> {
                    Vec3 center = run.arenaCenter();
                    move(player, center.add(0, 0, 8), 180);
                    var enemies = run.waves().aliveEntities();
                    victim[0] = (net.minecraft.world.entity.Mob) enemies.get(0);
                    second[0] = (net.minecraft.world.entity.Mob) enemies.get(1);
                    for (var enemy : enemies.subList(2, enemies.size())) enemy.discard();
                    victim[0].setNoAi(true);
                    victim[0].setHealth(1);
                    victim[0].moveTo(center.x, center.y, center.z, 0, 0);
                    second[0].setNoAi(true);
                    second[0].moveTo(center.x + 7, center.y, center.z, 0, 0);
                    run.combat().classAbilities().summon(player, center);
                    h.assertTrue(run.level().getEntitiesOfClass(net.minecraft.world.entity.animal.Wolf.class,
                            run.arenaInner(), ally -> ally.getPersistentData().getLong("RazlomRun") == run.id()).size() == 1,
                            "первым призван волк");
                })
                .thenWaitUntil(() -> h.assertFalse(victim[0].isAlive(), "волк добил врага"))
                .thenExecute(() -> {
                    var summoned = run.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Skeleton.class,
                            run.arenaInner(), ally -> ally.getPersistentData().getLong("RazlomRun") == run.id());
                    h.assertTrue(summoned.size() == 1 && run.stats().kills == 1, "дар вызвал скелета за добивание");
                    h.assertTrue(second[0].getHealth() == second[0].getMaxHealth(), "скелет не атакует в тик появления");
                    skeleton[0] = summoned.getFirst();
                })
                .thenWaitUntil(() -> h.assertTrue(second[0].getHealth() < second[0].getMaxHealth(), "новый союзник вступил в бой"))
                .thenExecute(() -> {
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                    h.assertTrue(skeleton[0].isRemoved(), "союзник исчез после забега");
                }).thenSucceed();
    }

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer result = h.makeMockServerPlayerInLevel();
        result.setGameMode(GameType.SURVIVAL);
        return result;
    }

    private static void move(ServerPlayer player, Vec3 point, float yaw) {
        player.teleportTo(player.serverLevel(), point.x, point.y, point.z, yaw, 0);
        player.setDeltaMovement(Vec3.ZERO);
    }
}
