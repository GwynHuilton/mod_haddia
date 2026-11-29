package com.razlom.run;

import com.razlom.RazlomConfig;
import com.razlom.boon.BoonDef;
import com.razlom.boon.BoonEvent;
import com.razlom.boon.BoonEvents;
import com.razlom.boon.BoonOffers;
import com.razlom.boon.Loadout;
import com.razlom.combat.CombatState;
import com.razlom.entity.BoonOrb;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Один забег одного игрока. Вся логика — на сервере. */
public final class Run implements WaveController.Host {
    public enum Phase { ARENA, CLEARED }

    public static final class Stats {
        public long startTick;
        public int kills, rooms, gold, embers, ingots;
    }

    /** Лечение в забеге идёт только через {@link #heal}: само здоровье не восстанавливается. */
    public static boolean healing;

    private final MinecraftServer server;
    private final long id;
    private final UUID playerId;
    /** Участок сетки и комната меняются при переходе через выход ({@link #enterRoom}). */
    public int slot;
    private BlockPos center;
    private RoomLayout layout;
    private AABB fullBox, innerBox;
    private Hazards hazards;
    @Nullable private PressCrypt pressCrypt;
    private boolean pressLootChoice;
    private int pressBoonPicks;
    private int healingOrbsSpawned;
    private boolean respiteGranted;
    private final Loadout loadout = new Loadout();
    private final CombatState combat;
    private final Stats stats = new Stats();
    private final RunTelemetry telemetry;
    private WaveController waves;
    private EliteEffects eliteEffects;

    public EliteEffects eliteEffects() { return eliteEffects; }

    @Override public void recordElite(net.minecraft.world.entity.Mob mob, int mask) { telemetry.elite(mob, mask); }
    public static double healthForRoom(int room) { return RazlomConfig.ENEMY_HEALTH_SCALE.get() * (1 + 0.16 * roomSteps(room)); }
    public static double damageForRoom(int room) { return RazlomConfig.ENEMY_DAMAGE_SCALE.get() * (1 + 0.11 * roomSteps(room)); }
    public static double attackTempoForRoom(int room) { return 1.12 + 0.09 * roomSteps(room); }

    private static int roomSteps(int room) {
        return Math.max(0, Math.min(FLOOR_ROOMS, room) - 1);
    }

    public boolean canSpawnHealingOrb() { return healingOrbsSpawned < 2; }

    public void recordHealingOrb() { healingOrbsSpawned++; }

    private static boolean tempoTuned(net.minecraft.world.entity.Mob mob) {
        var type = mob.getType();
        return type == ModRegistry.SLAG_DROPLET.get() || type == ModRegistry.FURNACE_HOUND.get()
                || type == ModRegistry.URN_BEARER.get() || type == ModRegistry.NICHE_KEEPER.get()
                || type == ModRegistry.COAL_IMP.get() || type == ModRegistry.SPARK_MAGE.get()
                || type == ModRegistry.FOUNDER.get() || type == ModRegistry.ELITE_FOUNDER.get();
    }

    @Override public double enemyHealthMultiplier(net.minecraft.world.entity.Mob mob) {
        if (mob instanceof com.razlom.entity.SlagGrabber && hazards.slagStage() != null) return 1;
        return healthForRoom(stats.rooms) / (tempoTuned(mob) ? 1.25 : 1);
    }

    public static double damageForRoom(int room, net.minecraft.world.entity.Mob mob) {
        return damageForRoom(room) / (tempoTuned(mob) ? 1.2 : 1);
    }

    @Override public int overlapAt() {
        if (SlagBridge.matches(layout)) return 0;
        return modifier == Modifier.ALARM ? 4 : 2;
    }
    @Override public int fieldLimit() {
        int limit = RazlomConfig.MAX_ENEMIES.get();
        return isInferno(layout) ? Math.min(12, limit + 2) : Math.min(10, limit);
    }
    @Override public Vec3 spawnFocus() {
        ServerPlayer player = player();
        return player == null ? null : player.position();
    }
    private long nextSoulAttackTick;
    private Vec3 previousPlayerPosition;
    private Vec3 observedMotion = Vec3.ZERO;

    /** Упреждение по наблюдаемому движению. Цель фиксируется каждым врагом в начале замаха. */
    public Vec3 interceptPosition(ServerPlayer player, int leadTicks, double limit) {
        Vec3 lead = observedMotion.scale(leadTicks);
        if (lead.lengthSqr() > limit * limit) lead = lead.normalize().scale(limit);
        Vec3 pos = player.position().add(lead);
        var box = innerBox.deflate(0.75, 0, 0.75);
        return new Vec3(net.minecraft.util.Mth.clamp(pos.x, box.minX, box.maxX), pos.y,
                net.minecraft.util.Mth.clamp(pos.z, box.minZ, box.maxZ));
    }

    private void observeMovement(ServerPlayer player) {
        Vec3 pos = player.position();
        Vec3 step = previousPlayerPosition == null ? Vec3.ZERO : pos.subtract(previousPlayerPosition).multiply(1, 0, 1);
        if (step.lengthSqr() > 1 || step.dot(observedMotion) < 0) observedMotion = Vec3.ZERO;
        else observedMotion = observedMotion.lerp(step, 0.45);
        previousPlayerPosition = pos;
    }
    public static final int MAX_ATTACKING_SOULS = 2, SOUL_ATTACK_SPACING = 4;

    /** Лимит одновременных прыжков растёт по этажу. Старты разнесены на четыре тика. */
    public boolean trySoulAttack(com.razlom.entity.CoalImp soul) {
        long now = level().getGameTime();
        if (phase != Phase.ARENA || soul.core().runId != id || soul.level() != level()
                || !soul.isAlive() || soul.core().phase() != com.razlom.entity.EnemyCore.MOVE || now < nextSoulAttackTick) return false;
        long attacking = level().getEntitiesOfClass(com.razlom.entity.CoalImp.class, innerBox.inflate(4),
                s -> s.isAlive() && s.core().runId == id && (s.core().phase() == com.razlom.entity.EnemyCore.WINDUP
                        || s.core().phase() == com.razlom.entity.EnemyCore.ACTIVE)).size();
        int slots = MAX_ATTACKING_SOULS + (stats.rooms >= 2 ? 1 : 0) + (stats.rooms >= 4 ? 1 : 0);
        if (attacking >= slots) return false;
        nextSoulAttackTick = now + SOUL_ATTACK_SPACING;
        return true;
    }

    /** Награда за выходом: видна над дверью, выдаётся после зачистки следующей комнаты. */
    public enum Reward {
        BOON("boon", "minecraft:soul_lantern"), GOLD("gold", "minecraft:raw_gold"),
        /** Пекло: дар не ниже редкого и двойное золото. */
        INFERNO("inferno", "minecraft:fire_charge"), RARE_BOON("rare_boon", "minecraft:amethyst_shard"),
        ITEM("item", "minecraft:iron_sword");
        public final String key, item;
        Reward(String key, String item) { this.key = key; this.item = item; }
    }

    /** Модификатор комнаты (ROOMS_DESIGN, раздел 5). Клиент узнаёт его из пакета Hud. */
    public enum Modifier {
        ALARM("alarm"), RAGE("rage"), SILENCE("silence"), CURSED_URNS("cursed_urns"), SMOLDER("smolder"),
        /** Задымление: клиентский туман с 8 блоков (ClientEvents.fogDistance). */
        SMOKE("smoke");
        public final String key;
        Modifier(String key) { this.key = key; }
    }

    /** Выход: награда за ним, модификатор следующей комнаты, ведёт ли в Пекло. */
    public record Door(Reward reward, @Nullable Modifier mod, boolean inferno, @Nullable String destination) {}

    /** Комнат на этаже в демо: после стольких комнат любой выход ведёт к победе. */
    public static final int FLOOR_ROOMS = 6;
    /** С какой комнаты встречаются модификаторы на дверях. */
    public static final int HARD_FROM = 3;
    /** Самая ранняя комната Пекла (дверь появляется в предыдущей). */
    public static final int INFERNO_FROM = 4;
    public static final double INFERNO_CHANCE = 0.4, MODIFIER_CHANCE = 0.3, INFERNO_BUDGET = 1.6;
    public static final String INFERNO_ID = "razlom:inferno";
    @Nullable private Reward pendingReward;
    @Nullable private WeaponLoot lootOffer;
    private long lootPromptReady;
    @Nullable private Modifier modifier;
    /** Награда усилена (+50%: золото ×1,5, дар не ниже редкого) — комната с модификатором. */
    private boolean boosted;
    /** Пекло уже предлагалось на этом этаже. */
    private boolean infernoOffered;
    /** В какой комнате предложено (перебросить двери той же комнаты можно). */
    private int infernoRoom = -1;
    private List<Door> doors = List.of();
    private Phase phase = Phase.ARENA;

    @Nullable private List<BoonOffers.Option> offer;
    @Nullable private UUID orbId;
    private int offerCooldown;
    /** Взведено, когда игрок вне зоны сферы: окно выбора открывается только при новом подходе. */
    private boolean offerArmed = true;
    public static final double ORB_ZONE = 1.5, ORB_LEAVE = 2.5;
    private boolean offerShown;
    private int offerRevision, rerollsLeft;
    private boolean slagEncountered;
    private int rareOptions;
    public int offerRevision() { return offerRevision; }
    public int rerollsLeft() { return rerollsLeft; }
    public static final int SKIP_BOON_GOLD = 20;
    /** Насколько далеко от сферы ещё можно подтвердить выбор (блоков). */
    public static final double PICK_RANGE = 3.0;
    private int startWaveIn = -1;
    private RiftClass combatClass = RiftClass.HAMMER;
    private WeaponLoot equipment = WeaponLoot.starter(WeaponId.RIFT_HAMMER);
    @Nullable private RiftClass.Branch branch;
    private boolean choosingBranch;
    /**
     * Сущности комнаты (сфера дара, значки над дверями) ставятся, только когда участок «ожил»:
     * поставленные раньше в только что загруженные чанки пропадают.
     */
    private boolean orbPending, iconsPending;

    public RoomLayout layout() {
        return layout;
    }

    Run(MinecraftServer server, long id, ServerPlayer player, int slot, BlockPos center, RoomLayout layout) {
        this.server = server;
        this.id = id;
        this.playerId = player.getUUID();
        this.combat = new CombatState(this);
        this.telemetry = new RunTelemetry(this);
        this.stats.startTick = server.overworld().getGameTime();
        enterRoom(slot, center, layout, null);
    }

    /** Новая комната забега (первая или после выхода). Блоки уже построены. */
    void enterRoom(int slot, BlockPos center, RoomLayout layout, @Nullable Door via) {
        nextSoulAttackTick = 0;
        previousPlayerPosition = null;
        observedMotion = Vec3.ZERO;
        rerollsLeft = 1;
        this.slot = slot;
        this.center = center;
        this.layout = layout;
        this.fullBox = ArenaBuilder.fullBox(center, layout);
        this.innerBox = ArenaBuilder.innerBox(center, layout);
        int room = stats.rooms + 1;
        var enc = layout.extra().encounterForRoom(room);
        if (room == 1 && "razlom:arena_01".equals(layout.id()) && enc.size() == 3) {
            enc = List.of(enc.getFirst(), enc.getLast());
        }
        boolean inferno = isInferno(layout);
        this.pendingReward = inferno ? Reward.INFERNO : via == null ? null : via.reward();
        this.lootOffer = null;
        this.lootPromptReady = 0;
        this.modifier = via == null ? null : via.mod();
        // отладка: -Drazlom.debugMod=<ключ> — этот модификатор в каждой комнате
        String dbg = System.getProperty("razlom.debugMod");
        if (dbg != null) for (Modifier m : Modifier.values()) if (m.key.equals(dbg)) modifier = m;
        this.boosted = modifier != null;
        if (inferno) {
            infernoOffered = true;
            // в Пекле модификатор обязателен
            if (modifier == null) modifier = Modifier.values()[level().getRandom().nextInt(Modifier.values().length)];
        }
        List<java.util.Map<String, Integer>> waveMaps = enc.isEmpty() ? WaveController.parseWaves(RazlomConfig.waves())
                : enc.stream().map(RoomExtra.Wave::enemies).toList();
        if (!inferno && !slagEncountered && stats.rooms + 1 >= 3 && "foundry_hall".equals(layout.extra().theme())
                && !waveMaps.isEmpty() && RazlomConfig.SLAG_ENCOUNTERS.get()
                && level().getRandom().nextDouble() < RazlomConfig.SLAG_ENCOUNTER_CHANCE.get()) {
            waveMaps = new ArrayList<>(waveMaps);
            waveMaps.set(waveMaps.size() - 1, java.util.Map.of("slag_grabber", 1));
        }
        if (waveMaps.stream().anyMatch(w -> w.containsKey("slag_grabber"))) slagEncountered = true;
        int tier = room == 1 ? ThreatBudget.debugEntryTier(layout) : room;
        if (!enc.isEmpty() && layout.id().startsWith("razlom:")) {
            waveMaps = ThreatBudget.fit(waveMaps, ThreatBudget.target(tier, inferno));
        }
        this.waves = new WaveController(this, waveMaps);
        waves.planElites(tier, inferno, net.minecraft.util.RandomSource.create(id ^ (0x9E3779B97F4A7C15L * room)));
        eliteEffects = new EliteEffects(this);
        if (!enc.isEmpty()) this.waves.withPatterns(enc.stream().map(RoomExtra.Wave::pattern).toList());
        this.pressCrypt = PressCrypt.matches(layout) ? new PressCrypt(this) : null;
        this.pressLootChoice = false;
        this.pressBoonPicks = 0;
        this.hazards = new Hazards(this, center, layout);
        this.healingOrbsSpawned = 0;
        this.respiteGranted = false;
        this.phase = Phase.ARENA;
        this.offer = null;
        this.orbId = null;
        this.offerShown = false;
        this.startWaveIn = -1;
        this.orbPending = this.iconsPending = false;
        this.stats.rooms++;
        rollDoorRewards();
    }

    public Hazards hazards() { return hazards; }
    @Nullable PressCrypt pressCrypt() { return pressCrypt; }
    public RunTelemetry telemetry() { return telemetry; }

    public void trackBoonMenu(int revision, boolean open) {
        if (revision == offerRevision && offerShown && offer != null) telemetry.setBoonMenu(open);
    }
    @Nullable public Reward pendingReward() { return pendingReward; }
    @Nullable public Modifier modifier() { return modifier; }
    /** Отладка (/razlom mod): сменить модификатор текущей комнаты. */
    public void setModifier(@Nullable Modifier m) { this.modifier = m; }
    public List<Door> doors() { return doors; }
    public List<Reward> doorRewards() { return doors.stream().map(Door::reward).toList(); }

    public static boolean isInferno(RoomLayout l) {
        return "inferno".equals(l.extra().type());
    }

    /** Выходы комнаты: двери из раскладки или (если их нет) портал в центре. */
    public List<int[]> exits() {
        List<int[]> d = layout.extra().doors();
        return d.isEmpty() ? List.of(new int[]{0, 0}) : d;
    }

    /** Последний ли это выход забега (дальше — победа). */
    public boolean finalExit() {
        return stats.rooms >= FLOOR_ROOMS || (layout.extra().next().isEmpty()
                && layout.extra().routes().values().stream().noneMatch(route -> route.available(stats.rooms + 1)));
    }

    /**
     * Двери: награды разные, пока хватает видов. С комнаты HARD_FROM: на двери может висеть модификатор
     * (награда +50%). С INFERNO_FROM одна из двух или более дверей может вести в Пекло (раз за этаж).
     */
    private void rollDoorRewards() {
        rollDoors(level().getRandom().nextDouble() < INFERNO_CHANCE);
    }

    /** forceInferno — для тестов и отладки: Пекло за одной из дверей, если это вообще возможно. */
    public void rollDoors(boolean wantInferno) {
        if (finalExit()) {
            doors = List.of();
            return;
        }
        var rnd = level().getRandom();
        int n = exits().size();
        List<Reward> pool = new ArrayList<>(List.of(Reward.BOON, Reward.GOLD));
        if (n > 1) pool.add(Reward.ITEM);
        java.util.Collections.shuffle(pool, new java.util.Random(rnd.nextLong()));
        boolean hard = stats.rooms + 1 >= HARD_FROM;
        var routes = layout.extra().routes();
        boolean toBridge = stats.rooms + 1 == SlagBridge.DEPTH && layout.id().startsWith("razlom:")
                && "combat".equals(layout.extra().type()) && RoomLayout.Loader.get(SlagBridge.ID) != null;
        boolean toPressCrypt = layout.extra().next().equals(List.of(PressCrypt.ID));
        var modifiers = toPressCrypt ? List.of(Modifier.RAGE, Modifier.SILENCE) : java.util.Arrays.stream(Modifier.values())
                .filter(modifier -> !toBridge || (modifier != Modifier.SMOKE && modifier != Modifier.ALARM)).toList();
        List<Integer> freeDoors = java.util.stream.IntStream.range(0, n)
                .filter(i -> !routes.containsKey(i) || !routes.get(i).available(stats.rooms + 1))
                .boxed().toList();
        boolean optionalBoss = routes.values().stream().anyMatch(route -> {
            RoomLayout destination = RoomLayout.Loader.get(route.room());
            return destination != null && route.available(stats.rooms + 1) && "boss".equals(destination.extra().type());
        });
        int infernoDoor = !optionalBoss && stats.rooms + 1 >= INFERNO_FROM && n >= 2 && !freeDoors.isEmpty()
                && (!infernoOffered || infernoRoom == stats.rooms) && !isInferno(layout) && wantInferno
                && RoomLayout.Loader.get(INFERNO_ID) != null ? freeDoors.get(rnd.nextInt(freeDoors.size())) : -1;
        List<Reward> otherRewards = pool.stream().filter(reward -> routes.values().stream()
                .noneMatch(route -> route.reward() == reward && route.available(stats.rooms + 1))).toList();
        if (!otherRewards.isEmpty()) pool = otherRewards;
        List<Door> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (i == infernoDoor) {
                list.add(new Door(Reward.INFERNO, null, true, INFERNO_ID));
                continue;
            }
            RoomExtra.Route route = routes.get(i);
            if (route != null && route.available(stats.rooms + 1)) {
                list.add(new Door(route.reward(), null, false, route.room()));
                continue;
            }
            Modifier mod = hard && rnd.nextDouble() < MODIFIER_CHANCE ? modifiers.get(rnd.nextInt(modifiers.size())) : null;
            String destination = toBridge ? SlagBridge.ID : null;
            list.add(new Door(pool.get(i % pool.size()), mod, false, destination));
        }
        if (infernoDoor >= 0) {
            infernoOffered = true;
            infernoRoom = stats.rooms;
        }
        doors = List.copyOf(list);
    }

    /** Значки наград над дверями (item_display, без клиентского кода). Удаляются вместе с сущностями комнаты. */
    private void showDoorRewards() {
        List<int[]> ex = exits();
        for (int i = 0; i < doors.size(); i++) {
            int[] d = ex.get(i);
            boolean center0 = layout.extra().doors().isEmpty();
            // над дверью в стене: выше перемычки (её верх — на 6 блоков над полом) и на шаг в комнату
            double y = center.getY() + (center0 ? 3.6 : 6.7);
            double ox = 0, oz = 0;
            if (!center0) {
                if (Math.abs(d[1]) >= Math.abs(d[0])) oz = -Math.signum(d[1]) * 1.2; else ox = -Math.signum(d[0]) * 1.2;
            }
            try {
                net.minecraft.nbt.CompoundTag t = net.minecraft.nbt.TagParser.parseTag(
                        "{billboard:\"center\",brightness:{sky:15,block:15},transformation:{translation:[0f,0f,0f],"
                                + "left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],scale:[2.2f,2.2f,2.2f]}}");
                var stack = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .get(net.minecraft.resources.ResourceLocation.parse(doors.get(i).reward().item)));
                t.put("item", stack.save(level().registryAccess()));
                var disp = net.minecraft.world.entity.EntityType.ITEM_DISPLAY.create(level());
                if (disp == null) continue;
                disp.load(t);
                disp.setPos(center.getX() + d[0] + 0.5 + ox, y, center.getZ() + d[1] + 0.5 + oz);
                level().addFreshEntity(disp);
                // подпись: Пекло и/или модификатор — второй значок двери
                Door door = doors.get(i);
                Component label = null;
                if (door.inferno()) {
                    label = Component.translatable("razlom.door.inferno")
                            .withStyle(style -> style.withColor(0xFF5A2C).withBold(true));
                } else if (door.destination() != null) {
                    String roomKey = "razlom.room." + door.destination().replace(':', '.');
                    label = Component.translatableWithFallback(roomKey, door.destination()).withStyle(ChatFormatting.AQUA);
                }
                if (door.mod() != null) {
                    var modifierLabel = Component.translatable("razlom.mod." + door.mod().key)
                            .withStyle(style -> style.withColor(0xFFB060));
                    label = label == null ? modifierLabel : label.copy().append("\n").append(modifierLabel);
                }
                if (door.reward() == Reward.ITEM) {
                    var itemLabel = Component.translatable("razlom.door.item").withStyle(ChatFormatting.AQUA);
                    label = label == null ? itemLabel : itemLabel.append("\n").append(label);
                }
                if (label != null) {
                    var text = net.minecraft.world.entity.EntityType.TEXT_DISPLAY.create(level());
                    if (text != null) {
                        net.minecraft.nbt.CompoundTag tt = net.minecraft.nbt.TagParser.parseTag("{billboard:\"center\",brightness:{sky:15,block:15}}");
                        tt.putString("text", Component.Serializer.toJson(label, level().registryAccess()));
                        tt.putString("alignment", "center");
                        text.load(tt);
                        text.setPos(center.getX() + d[0] + 0.5 + ox, y + 0.9, center.getZ() + d[1] + 0.5 + oz);
                        level().addFreshEntity(text);
                    }
                }
                if (door.inferno()) paintInfernoDoor(d);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public long id() { return id; }
    public UUID playerId() { return playerId; }
    public RiftClass combatClass() { return combatClass; }
    public ArcherBow archerBow() { return weaponId().bow(); }
    public MageStaff mageStaff() { return weaponId().staff(); }
    public SwordWeapon swordWeapon() { return weaponId().sword(); }
    public HammerWeapon hammerWeapon() { return weaponId().hammer(); }
    public WeaponId weaponId() { return equipment.weapon(); }
    public WeaponLoot equipment() { return equipment; }

    @Nullable WeaponLoot lootOffer() { return lootOffer; }

    boolean promptLoot(ServerPlayer player) {
        if (lootOffer == null) {
            if (pressBoonPicks <= 0) return false;
            player.displayClientMessage(Component.translatable("razlom.crypt.collect"), true);
            return true;
        }
        long now = level().getGameTime();
        if (now >= lootPromptReady) {
            lootPromptReady = now + 10;
            var disabled = loadout.all().stream()
                    .map(Loadout.Owned::def)
                    .filter(def -> def.weapon() == weaponId() && def.weapon() != lootOffer.weapon())
                    .map(def -> def.nameKey()).toList();
            Net.toPlayer(player, new Messages.LootOffer(id, stats.rooms, equipment.view(), lootOffer.view(), disabled, pressLootChoice));
        }
        return true;
    }

    public void chooseLoot(ServerPlayer player, int room, boolean equip) {
        if (lootOffer == null || room != stats.rooms || phase != Phase.CLEARED || !player.isAlive()
                || player.serverLevel() != level() || !playerId.equals(player.getUUID())) return;
        WeaponLoot found = lootOffer;
        lootOffer = null;
        boolean twoBoons = pressLootChoice && !equip;
        pressLootChoice = false;
        if (equip) {
            equipment = found;
            combat.discardBufferedAttack();
            combatClass.equip(player, this);
            player.displayClientMessage(Component.translatable("razlom.loot.equipped",
                    equipment.title()), true);
        }
        Net.toPlayer(player, new Messages.RunState(true, combat.runTuning()));
        if (twoBoons) {
            pressBoonPicks = 2;
            spawnOrb(1);
        }
    }
    @Nullable public RiftClass.Branch branch() { return branch; }
    public boolean choosingBranch() { return choosingBranch; }

    void prepareClass(ServerPlayer player) {
        combatClass = RiftClass.selected(player);
        equipment = WeaponLoot.starter(switch (combatClass) {
            case HAMMER -> HammerWeapon.selected(player) == HammerWeapon.LIGHT ? WeaponId.LIGHT_HAMMER : WeaponId.RIFT_HAMMER;
            case SWORD -> SwordWeapon.selected(player) == SwordWeapon.HEAVY ? WeaponId.HEAVY_SWORD : WeaponId.SWORD_AND_SHIELD;
            case ARCHER -> ArcherBow.selected(player) == ArcherBow.LONG ? WeaponId.LONG_BOW : WeaponId.SHORT_BOW;
            case MAGE -> MageStaff.selected(player) == MageStaff.BINDING ? WeaponId.BINDING_STAFF : WeaponId.SPELLBINDER_STAFF;
        });
        choosingBranch = true;
    }

    public void chooseBranch(ServerPlayer player, int index) {
        if (!choosingBranch || !player.isAlive() || player.serverLevel() != level() || !playerId.equals(player.getUUID()) || stats.rooms != 1
                || index < 0 || index >= combatClass.branches().size()) return;
        branch = combatClass.branches().get(index);
        choosingBranch = false;
        requestStarterBoon(player);
    }

    private void requestStarterBoon(ServerPlayer player) {
        orbPending = true;
        player.displayClientMessage(Component.translatable("razlom.msg.take_boon"), true);
    }

    private List<BoonOffers.Option> rollBoons(java.util.Set<String> exclude) {
        return BoonOffers.rollForWeapon(loadout, branch == null ? null : branch.schools(), branch == null ? null : combatClass,
                branch == null ? null : weaponId(), level().getRandom(), exclude);
    }

    public Loadout loadout() { return loadout; }
    public CombatState combat() { return combat; }
    public Stats stats() { return stats; }
    public WaveController waves() { return waves; }
    @Override public boolean pendingImpact() { return hazards.hasCarriedBlast() || hazards.pendingBridgeCollapse() || pressCrypt != null && pressCrypt.keepsWaveOpen(); }

    @Override
    public boolean allowSupportAt(Vec3 point) {
        return innerBox.deflate(0.65, 0, 0.65).contains(point.x, arenaCenter().y + 0.2, point.z)
                && (!SlagBridge.matches(layout) || SlagBridge.supportsSpawn(level(), center, point));
    }

    public AABB arenaInner() { return innerBox; }
    public AABB arenaFull() { return fullBox; }
    public Phase phase() { return phase; }
    public BlockPos center() { return center; }

    public Vec3 arenaCenter() {
        return ArenaBuilder.standPos(center, 0, 0);
    }

    public Vec3 entryPos() {
        return ArenaBuilder.standPos(center, layout.entry()[0], layout.entry()[1]);
    }

    @Nullable
    public ServerPlayer player() {
        return server.getPlayerList().getPlayer(playerId);
    }

    /** Дверь Пекла: рамка из обсидиана, бирюзовая трещина — светящиеся медные лампы по оси. */
    private void paintInfernoDoor(int[] d) {
        boolean alongX = Math.abs(d[1]) >= Math.abs(d[0]);
        for (int w = -2; w <= 2; w++) for (int y = 1; y <= 5; y++) {
            BlockPos b = center.offset(d[0] + (alongX ? w : 0), y, d[1] + (alongX ? 0 : w));
            var st = level().getBlockState(b);
            if (st.isAir() || st.is(net.minecraft.world.level.block.Blocks.IRON_BARS) || st.is(net.minecraft.world.level.block.Blocks.BARRIER)) continue;
            boolean crack = w == 0 && y >= 4;
            level().setBlock(b, crack ? net.minecraft.world.level.block.Blocks.WAXED_OXIDIZED_COPPER_BULB.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.CopperBulbBlock.LIT, true)
                    : net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState(), ArenaBuilder.FLAGS);
        }
    }

    /** Чанки комнаты загружены вместе с сущностями (после постройки нового участка это занимает несколько тиков). */
    @Override
    public boolean areaReady() {
        return level().isPositionEntityTicking(center.above());
    }

    // --- WaveController.Host ---
    @Override
    public ServerLevel level() {
        return server.overworld();
    }

    @Override
    public long runId() {
        return id;
    }

    /** Точка арки, шагнутая на 3 блока внутрь комнаты (арка в стене, перед ней модель ниши/печи). */
    private int[] archInside(int[] a) {
        int h = layout.half();
        int x = a[0], z = a[1];
        if (Math.abs(z) >= h) z -= Integer.signum(z) * 3;
        if (Math.abs(x) >= h) x -= Integer.signum(x) * 3;
        return new int[]{x, z};
    }

    @Override
    public List<Vec3> spawnPoints(String pattern, String enemy) {
        if ("slag_grabber".equals(enemy)) return List.of(ArenaBuilder.standPos(center, 0, -4));
        List<int[]> spawns = layout.spawns();
        int[] en = layout.entry();
        java.util.Comparator<int[]> byEntry = java.util.Comparator.comparingDouble(p -> Math.hypot(p[0] - en[0], p[1] - en[1]));
        List<int[]> pick = switch (pattern) {
            case "bridge_north" -> spawns.stream().filter(p -> p[1] < 0).toList();
            case "bridge_south" -> spawns.stream().filter(p -> p[1] > 0).toList();
            case "west" -> spawns.stream().filter(p -> p[0] < 0).toList();
            case "east" -> spawns.stream().filter(p -> p[0] > 0).toList();
            // клещи: из арок (или крайних точек), если арок нет — все точки
            case "pincer" -> layout.extra().arches().isEmpty() ? spawns : layout.extra().arches().stream().map(this::archInside).toList();
            // рой: арки и все точки
            case "swarm" -> {
                List<int[]> all = new ArrayList<>(spawns);
                layout.extra().arches().forEach(a -> all.add(archInside(a)));
                yield all;
            }
            // засада: ближние к входу — за спиной игрока
            case "ambush" -> spawns.stream().sorted(byEntry).limit(3).toList();
            case "crossfire" -> {
                if (!"archer".equals(enemy) && !"volley_archer".equals(enemy)) yield spawns.stream().sorted(byEntry).limit(3).toList();
                var byFlank = java.util.Comparator.<int[]>comparingInt(p -> Math.abs(p[0])).reversed().thenComparing(byEntry);
                List<int[]> flanks = new ArrayList<>();
                for (int side : new int[]{-1, 1}) {
                    spawns.stream().filter(p -> p[0] * side > 0).min(byFlank).ifPresent(flanks::add);
                }
                yield flanks;
            }
            case "guarded_crossfire" -> {
                boolean ranged = switch (enemy) {
                    case "mage", "archer", "frost_archer", "volley_archer", "grave_ringer", "ember_acolyte", "urn_bearer", "niche_keeper" -> true;
                    default -> false;
                };
                var byDepth = ranged ? byEntry.reversed() : byEntry;
                List<int[]> staging = new ArrayList<>();
                for (int side : new int[]{-1, 1}) {
                    spawns.stream().filter(p -> p[0] * side > 0).sorted(byDepth)
                            .limit(ranged ? 2 : 3).forEach(staging::add);
                }
                yield staging;
            }
            case "flank_hunt" -> {
                if ("mage".equals(enemy) || "frost_archer".equals(enemy) || "volley_archer".equals(enemy)) {
                    yield spawns.stream().sorted(byEntry.reversed()).limit(3).toList();
                }
                if ("founder".equals(enemy) || "elite_founder".equals(enemy) || "grave_warden".equals(enemy)) {
                    var centerPoints = spawns.stream().filter(p -> Math.abs(p[0]) <= 3)
                            .sorted(byEntry.reversed()).limit(2).toList();
                    yield centerPoints.isEmpty() ? spawns : centerPoints;
                }
                var player = player();
                double x = player == null ? 0 : player.getX() - center.getX() - 0.5;
                double z = player == null ? en[1] : player.getZ() - center.getZ() - 0.5;
                var flanks = spawns.stream().filter(p -> Math.abs(p[0]) >= 6
                                && Math.hypot(p[0] - x, p[1] - z) >= 5)
                        .sorted(java.util.Comparator.comparingDouble(p -> Math.hypot(p[0] - x, p[1] - z)))
                        .limit(4).toList();
                yield flanks.isEmpty() ? spawns : flanks;
            }
            // прикрытие: литейщики — ближняя половина, маги — дальняя треть, бесы — где угодно
            case "cover" -> {
                List<int[]> sorted = spawns.stream().sorted(byEntry).toList();
                int n = sorted.size();
                yield switch (enemy) {
                    case "founder", "grave_warden" -> sorted.subList(0, Math.max(1, n / 2));
                    case "mage", "archer", "grave_ringer", "frost_archer", "chain_hunter", "ember_acolyte", "urn_bearer", "niche_keeper" -> sorted.subList(Math.min(n - 1, n - Math.max(1, n / 3)), n);
                    default -> sorted;
                };
            }
            default -> spawns;
        };
        List<Vec3> list = new ArrayList<>();
        for (int[] p : pick) list.add(ArenaBuilder.standPos(center, p[0], p[1]));
        return list;
    }

    @Override
    public List<Vec3> spawnPoints() {
        List<Vec3> list = new ArrayList<>();
        for (int[] p : layout.spawns()) list.add(ArenaBuilder.standPos(center, p[0], p[1]));
        return list;
    }

    @Override
    public void fx(Messages.Fx fx) {
        ServerPlayer p = player();
        if (p != null) Net.toTrackingAndSelf(p, fx);
    }

    @Override
    public void onWaveCleared(int wave, boolean last) {
        ServerPlayer p = player();
        if (p == null) return;
        if (last) {
            startWaveIn = -1;
            phase = Phase.CLEARED;
            telemetry.cleared();
            hazards.finishSlagStage();
            grantReward(p);
            placeExits();
            // Треснувшая маска всегда предупреждает о Пекле
            if (doors.stream().anyMatch(Door::inferno)) Guardian.speakKey(p, "inferno_door");
            p.displayClientMessage(Component.translatable(finalExit() ? "razlom.msg.cleared" : "razlom.msg.cleared_exits")
                    .withStyle(ChatFormatting.GOLD), false);
            level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1f);
        } else {
            int[] healingPoint = layout.extra().healingPoint();
            if (!respiteGranted && healingPoint != null && wave == 1) {
                respiteGranted = com.razlom.entity.HealingOrb.tryRespite(this,
                        ArenaBuilder.standPos(center, healingPoint[0], healingPoint[1]));
            }
            if (!RazlomConfig.HEAL_ORBS.get() && modifier != Modifier.SILENCE && wave == 1) {
                heal(p, (float) RazlomConfig.HEAL_BETWEEN_WAVES.get().doubleValue());
            }
        }
        combat.markHudDirty();
    }

    // --- жизненный цикл ---

    /** Вход в комнату: стартовый дар, затем первая волна. */
    /** Вход в комнату: в первой — стартовый дар, затем первая волна; в следующих волна идёт сама. */
    void begin(ServerPlayer p) {
        telemetry.begin(p);
        combat.resetForRoom();
        BoonEvents.fire(p, BoonEvent.ROOM_ENTER, null, p.position());
        if (stats.rooms == 1) {
            if (choosingBranch) Net.toPlayer(p, new Messages.ClassChoice(BlockPos.ZERO, id, combatClass.ordinal()));
            else requestStarterBoon(p);
        } else {
            startWaveIn = Math.min(30, RazlomConfig.ticks(RazlomConfig.WAVE_DELAY));
            p.displayClientMessage(Component.translatable("razlom.msg.room", stats.rooms), true);
        }
        iconsPending = true;
        if (modifier != null) p.displayClientMessage(Component.translatable("razlom.msg.modifier",
                Component.translatable("razlom.mod." + modifier.key), Component.translatable("razlom.mod." + modifier.key + ".desc"))
                .withStyle(ChatFormatting.RED), false);
        if (isInferno(layout)) Guardian.speakKey(p, "inferno_room");
        else Guardian.speak(p, layout);
    }

    void tick() {
        ServerPlayer p = player();
        if (p == null) return;
        // голод отключён: держим полную шкалу; лечение от сытости отменяется в ServerEvents
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setExhaustion(0);
        p.setSprinting(false);
        if (p.getY() < center.getY() - 6) {
            Vec3 e = arenaCenter();
            p.teleportTo(level(), e.x, e.y, e.z, p.getYRot(), p.getXRot());
            p.fallDistance = 0; // возврат на арену не должен убивать накопленным падением
        }

        observeMovement(p);
        telemetry.sample(p);
        combat.tick(p);
        if (RunManager.get(p) != this) return;
        waves.tick();
        eliteEffects.tick(p);
        if (RunManager.get(p) != this) return;
        if ((orbPending || iconsPending) && areaReady()) {
            if (orbPending) spawnOrb();
            if (iconsPending) showDoorRewards();
            orbPending = iconsPending = false;
        }
        hazards.tick(p, phase == Phase.ARENA && waves.encounterActive());
        if (pressCrypt != null && RunManager.get(p) == this) pressCrypt.tick(p);
        // Задымление: клубы гари над полом (сервер — их видят все в комнате)
        if (modifier == Modifier.SMOKE && level().getGameTime() % 3 == 0) {
            var r = level().getRandom();
            double x = innerBox.minX + r.nextDouble() * (innerBox.maxX - innerBox.minX);
            double z = innerBox.minZ + r.nextDouble() * (innerBox.maxZ - innerBox.minZ);
            level().sendParticles(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, x, innerBox.minY + 0.2, z, 1, 0.3, 0, 0.3, 0.01);
        }
        if (startWaveIn >= 0 && areaReady() && startWaveIn-- == 0) waves.startEncounter();
        if (offerCooldown > 0) offerCooldown--;
        Entity orb = orbId == null ? null : level().getEntity(orbId);
        if (orb != null) {
            double d2 = p.distanceToSqr(orb);
            if (d2 > ORB_LEAVE * ORB_LEAVE) {
                offerArmed = true;
            } else if (offerArmed && offerCooldown == 0 && d2 < ORB_ZONE * ORB_ZONE) {
                offerArmed = false;
                sendOffer(p);
                offerCooldown = 10;
            }
        }
    }

    private void spawnOrb() {
        spawnOrb(0);
    }

    private void spawnOrb(int guaranteedRare) {
        var options = withRareOptions(rollBoons(java.util.Set.of()), guaranteedRare);
        if (options.isEmpty()) {
            pressBoonPicks = 0;
            if (phase == Phase.ARENA && waves.wave() < 0) startWaveIn = 0;
            else if (player() != null) giveGold(player(), SKIP_BOON_GOLD);
            return;
        }
        BoonOrb orb = new BoonOrb(ModRegistry.BOON_ORB.get(), level());
        orb.runId = id;
        Vec3 position = phase == Phase.CLEARED && layout.extra().doors().isEmpty() ? entryPos() : arenaCenter();
        orb.setPos(position.x, position.y + 0.6, position.z);
        level().addFreshEntity(orb);
        orbId = orb.getUUID();
        rareOptions = guaranteedRare;
        offer = options;
        offerRevision++;
        offerShown = false;
        offerArmed = true;
    }

    private List<BoonOffers.Option> withRareOptions(List<BoonOffers.Option> rolled) {
        return withRareOptions(rolled, rareOptions);
    }

    private List<BoonOffers.Option> withRareOptions(List<BoonOffers.Option> rolled, int rareCount) {
        if (rareCount == 0) return rolled;
        var upgraded = new ArrayList<>(rolled);
        for (int i = 0; i < Math.min(rareCount, upgraded.size()); i++) {
            var option = upgraded.get(i);
            if (option.rarity().ordinal() < com.razlom.boon.BoonRarity.RARE.ordinal()) {
                upgraded.set(i, new BoonOffers.Option(option.def(), com.razlom.boon.BoonRarity.RARE, option.replaces()));
            }
        }
        return upgraded;
    }

    private void sendOffer(ServerPlayer p) {
        if (offer == null || offer.isEmpty()) {
            // все дары уже взяты — просто продолжаем
            consumeOrb(p);
            return;
        }
        List<Messages.OfferEntry> entries = new ArrayList<>();
        for (BoonOffers.Option o : offer) {
            boolean upgrade = loadout.has(o.def().id());
            int level = upgrade ? Math.min(Loadout.MAX_LEVEL, loadout.get(o.def().id()).level() + 1) : 1;
            entries.add(new Messages.OfferEntry(o.def().id(), (byte) o.rarity().ordinal(),
                    upgrade || o.replaces() == null ? "" : o.replaces().def().id(), o.def().icon(),
                    (byte) o.def().slot().ordinal(), (byte) o.def().school().ordinal(), level, Loadout.power(o.rarity(), level),
                    upgrade, o.def().weapon() == null ? "" : o.def().weapon().titleKey()));
        }
        offerShown = true;
        Net.toPlayer(p, new Messages.BoonOffer(entries, offerRevision, rerollsLeft, SKIP_BOON_GOLD));
    }

    /** Те же проверки близости и актуальности, что при взятии дара; сервер решает все награды. */
    public void boonAction(ServerPlayer p, int action, int revision) {
        if (revision != offerRevision || !offerShown || offer == null || offer.isEmpty() || !p.isAlive()
                || !playerId.equals(p.getUUID()) || action < 0 || action > 2) return;
        Entity orb = orbId == null ? null : level().getEntity(orbId);
        if (orb == null || p.serverLevel() != level() || p.distanceToSqr(orb) > PICK_RANGE * PICK_RANGE) return;
        if (action == 0) {
            if (rerollsLeft <= 0) return;
            var previous = offer.stream().map(o -> o.def().id()).collect(java.util.stream.Collectors.toSet());
            var rolled = rollBoons(previous);
            if (rolled.isEmpty()) return;
            offer = withRareOptions(rolled);
            rerollsLeft--;
            offerRevision++;
            sendOffer(p);
            sendHud(p);
        } else {
            consumeOrb(p); // сначала погашаем предложение: повторный пакет не выдаст золото снова
            if (action == 1) giveGold(p, SKIP_BOON_GOLD);
            sendHud(p);
        }
    }

    /** Для тестов и отладки: показан ли выбор и расстояние до сферы. */
    public String offerDebug(ServerPlayer p) {
        Entity orb = orbId == null ? null : level().getEntity(orbId);
        return "offer=" + (offer == null ? "null" : offer.size()) + " shown=" + offerShown
                + " orb=" + (orb == null ? "none" : String.format("%.2f", Math.sqrt(p.distanceToSqr(orb))));
    }

    public void pickBoon(ServerPlayer p, int index) {
        if (offer == null || !offerShown || index < 0 || index >= offer.size()) return;
        Entity orbEntity = orbId == null ? null : level().getEntity(orbId);
        if (orbEntity == null || p.serverLevel() != level() || p.distanceToSqr(orbEntity) > PICK_RANGE * PICK_RANGE) {
            p.displayClientMessage(Component.translatable("razlom.msg.too_far"), true);
            return;
        }
        BoonOffers.Option o = offer.get(index);
        boolean upgrade = loadout.has(o.def().id());
        Loadout.Owned old = loadout.add(o.def(), o.rarity());
        Component name = Component.translatable(o.def().nameKey()).withStyle(s -> s.withColor(o.rarity().color()));
        if (upgrade) {
            p.displayClientMessage(Component.translatable("razlom.msg.boon_upgraded", name, loadout.get(o.def().id()).level(), Loadout.MAX_LEVEL), true);
        } else if (old != null) {
            p.displayClientMessage(Component.translatable("razlom.msg.boon_replaced", name, Component.translatable(old.def().nameKey())), true);
        } else {
            p.displayClientMessage(Component.translatable("razlom.msg.boon_taken", name), true);
        }
        level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.2f);
        consumeOrb(p);
        sendHud(p);
    }

    private void consumeOrb(ServerPlayer p) {
        discardOffer(p);
        if (pressBoonPicks > 0 && --pressBoonPicks > 0) spawnOrb(1);
        if (phase == Phase.ARENA && waves.wave() < 0) startWaveIn = 0;
    }

    private void discardOffer(ServerPlayer p) {
        telemetry.setBoonMenu(false);
        if (offerShown) Net.toPlayer(p, new Messages.BoonOffer(List.of(), offerRevision, 0, 0));
        offer = null;
        offerShown = false;
        if (orbId != null) {
            Entity orb = level().getEntity(orbId);
            if (orb != null) orb.discard();
            orbId = null;
        }
        combat.markHudDirty();
    }

    /** Награда, выбранная дверью прошлой комнаты, — после зачистки этой. */
    private void grantReward(ServerPlayer p) {
        Reward r = pendingReward;
        pendingReward = null;
        discardOffer(p);
        boolean bossHall = hazards.slagStage() != null;
        int guaranteedRare = bossHall || r == Reward.RARE_BOON || r == Reward.INFERNO || r == Reward.BOON && boosted
                ? Integer.MAX_VALUE : r == Reward.BOON ? 1 : 0;
        if (pressCrypt != null && pressCrypt.succeeded()) {
            pressLootChoice = true;
            offerWeaponLoot(p, WeaponLoot.legendary(LegendaryWeapon.forClass(combatClass)));
        } else if (r == Reward.ITEM) {
            offerWeaponLoot(p, WeaponLoot.roll(combatClass, boosted, level().getRandom()));
        } else {
            spawnOrb(guaranteedRare);
        }
        if (bossHall) {
            giveGold(p, 80);
            p.sendSystemMessage(Component.translatable("razlom.boss.slag.reward"));
        }
        if (r == Reward.GOLD || r == Reward.INFERNO) {
            int gold = 30 + level().getRandom().nextInt(16);
            giveGold(p, r == Reward.INFERNO ? gold * 2 : (int) Math.round(gold * (boosted ? 1.5 : 1.0)));
        }
    }

    void offerWeaponLoot(ServerPlayer player, WeaponLoot found) {
        if (phase != Phase.CLEARED || found.weapon().type() != combatClass) {
            throw new IllegalArgumentException("Предмет выдаётся после зачистки и должен подходить классу");
        }
        lootOffer = found;
        promptLoot(player);
        player.displayClientMessage(Component.translatable("razlom.loot.ready"), true);
    }

    void giveGold(ServerPlayer p, int g) {
        stats.gold += g;
        p.displayClientMessage(Component.translatable("razlom.msg.reward_gold", g).withStyle(ChatFormatting.GOLD), true);
        level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1f, 0.6f);
    }

    /**
     * Открыть выходы. Без дверей — портал 1×2 в центре. Дверь — проём 3×3 у точки [x, z]: портал ставится
     * в пустые клетки и на место решёток (iron_bars) в этой точке и на блок дальше в сторону стены.
     */
    private void placeExits() {
        var portal = ModRegistry.RIFT_PORTAL.get().defaultBlockState();
        if (layout.extra().doors().isEmpty()) {
            BlockPos c = center.above();
            level().setBlock(c, portal, ArenaBuilder.FLAGS);
            level().setBlock(c.above(), portal, ArenaBuilder.FLAGS);
            return;
        }
        for (int[] d : layout.extra().doors()) {
            ArenaBuilder.openDoor(level(), center, layout, d);
        }
    }

    /** Игрок вошёл в портал выхода: ближайшая дверь решает, куда и с какой наградой. */
    public void onPortal(ServerPlayer p, BlockPos pos) {
        if (phase != Phase.CLEARED) return;
        List<int[]> ex = exits();
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < ex.size(); i++) {
            double dx = center.getX() + ex.get(i)[0] - pos.getX(), dz = center.getZ() + ex.get(i)[1] - pos.getZ();
            if (dx * dx + dz * dz < bd) { bd = dx * dx + dz * dz; best = i; }
        }
        RunManager.advance(this, best);
    }

    @Nullable
    Door door(int i) {
        return i >= 0 && i < doors.size() ? doors.get(i) : null;
    }

    /** Лечение в забеге (обходит запрет на восстановление). */
    public void heal(ServerPlayer p, float amount) {
        if (eliteEffects.suppressesHealing(p)) return;
        healing = true;
        try {
            p.heal(amount);
        } finally {
            healing = false;
        }
    }

    public void sendHud(ServerPlayer p) {
        long now = level().getGameTime();
        List<Messages.BoonIcon> icons = new ArrayList<>();
        for (Loadout.Owned o : loadout.all()) {
            icons.add(new Messages.BoonIcon(o.def().id(), (byte) o.rarity().ordinal(), (byte) o.def().slot().ordinal(), o.def().icon(), o.level(), o.multiplier()));
        }
        Net.toPlayer(p, new Messages.Hud(combat.dash().charges(), combat.dash().progress(), combat.specialReadyIn(now),
                combat.hammerFlying(), Math.max(0, waves.wave() + 1), waves.waveCount(), waves.aliveCount(), stats.gold, icons,
                modifier == null ? "" : modifier.key, stats.rooms, FLOOR_ROOMS, rerollsLeft));
    }

    /** Удалить все сущности забега в комнате. */
    void removeEntities() {
        combat.classAbilities().clear();
        for (Entity e : level().getEntitiesOfClass(Entity.class, fullBox.inflate(4), e -> !(e instanceof ServerPlayer))) {
            e.discard();
        }
    }
}
