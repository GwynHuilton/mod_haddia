package com.razlom.net;

import com.razlom.combat.AttackShape;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import com.razlom.Razlom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** Все пакеты мода. Клиент передаёт только ввод, сервер решает и рассылает результат. */
public final class Messages {

    // ---------------- клиент → сервер ----------------

    public record Attack() implements CustomPacketPayload {
        public static final Type<Attack> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "attack"));
        public static final StreamCodec<FriendlyByteBuf, Attack> CODEC = StreamCodec.of((b, m) -> write(m, b), Attack::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Attack m, FriendlyByteBuf b) {}
        public static Attack read(FriendlyByteBuf b) { return new Attack(); }
        public static void handle(Attack m, ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null) run.combat().requestAttack(p);
        }
    }

    public record Special(float yaw) implements CustomPacketPayload {
        public static final Type<Special> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "special"));
        public static final StreamCodec<FriendlyByteBuf, Special> CODEC = StreamCodec.of((b, m) -> write(m, b), Special::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Special m, FriendlyByteBuf b) { b.writeFloat(m.yaw); }
        public static Special read(FriendlyByteBuf b) { return new Special(b.readFloat()); }
        public static void handle(Special m, ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null) run.combat().requestSpecial(p, m.yaw);
        }
    }

    public record Dash(float dx, float dz) implements CustomPacketPayload {
        public static final Type<Dash> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "dash"));
        public static final StreamCodec<FriendlyByteBuf, Dash> CODEC = StreamCodec.of((b, m) -> write(m, b), Dash::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Dash m, FriendlyByteBuf b) { b.writeFloat(m.dx); b.writeFloat(m.dz); }
        public static Dash read(FriendlyByteBuf b) { return new Dash(b.readFloat(), b.readFloat()); }
        public static void handle(Dash m, ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null) run.combat().requestDash(p, m.dx, m.dz);
            else Net.toPlayer(p, new DashReject(0));
        }
    }

    public record ClassChoice(net.minecraft.core.BlockPos rack, long runId, int classIndex) implements CustomPacketPayload {
        public static final Type<ClassChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "class_choice"));
        public static final StreamCodec<FriendlyByteBuf, ClassChoice> CODEC = StreamCodec.of(
                (b, m) -> { b.writeBlockPos(m.rack); b.writeLong(m.runId); b.writeVarInt(m.classIndex); },
                b -> new ClassChoice(b.readBlockPos(), b.readLong(), b.readVarInt()));
        @Override public Type<ClassChoice> type() { return TYPE; }
    }

    public record ClassPick(net.minecraft.core.BlockPos rack, long runId, int index) implements CustomPacketPayload {
        public static final Type<ClassPick> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "class_pick"));
        public static final StreamCodec<FriendlyByteBuf, ClassPick> CODEC = StreamCodec.of(
                (b, m) -> { b.writeBlockPos(m.rack); b.writeLong(m.runId); b.writeVarInt(m.index); },
                b -> new ClassPick(b.readBlockPos(), b.readLong(), b.readVarInt()));
        @Override public Type<ClassPick> type() { return TYPE; }
        public static void handle(ClassPick m, ServerPlayer p) {
            if (m.runId == 0) {
                com.razlom.run.RiftClass.choose(p, m.rack, m.index);
                return;
            }
            var run = RunManager.get(p);
            if (run != null && run.id() == m.runId) run.chooseBranch(p, m.index);
        }
    }

    public record PickBoon(int index, int revision) implements CustomPacketPayload {
        public static final Type<PickBoon> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "pick_boon"));
        public static final StreamCodec<FriendlyByteBuf, PickBoon> CODEC = StreamCodec.of((b, m) -> write(m, b), PickBoon::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(PickBoon m, FriendlyByteBuf b) { b.writeVarInt(m.index); b.writeVarInt(m.revision); }
        public static PickBoon read(FriendlyByteBuf b) { return new PickBoon(b.readVarInt(), b.readVarInt()); }
        public static void handle(PickBoon m, ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null && run.offerRevision() == m.revision) run.pickBoon(p, m.index);
        }
    }

    /** 0 — рерол, 1 — обмен на золото, 2 — отказ. Версия защищает от устаревшего/двойного клика. */
    public record BoonAction(int action, int revision) implements CustomPacketPayload {
        public static final Type<BoonAction> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "boon_action"));
        public static final StreamCodec<FriendlyByteBuf, BoonAction> CODEC = StreamCodec.of(
                (b, m) -> { b.writeVarInt(m.action); b.writeVarInt(m.revision); }, b -> new BoonAction(b.readVarInt(), b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void handle(BoonAction m, ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null) run.boonAction(p, m.action, m.revision);
        }
    }

    public record BoonMenu(int revision, boolean open) implements CustomPacketPayload {
        public static final Type<BoonMenu> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "boon_menu"));
        public static final StreamCodec<FriendlyByteBuf, BoonMenu> CODEC = StreamCodec.of(
                (b, m) -> { b.writeVarInt(m.revision); b.writeBoolean(m.open); },
                b -> new BoonMenu(b.readVarInt(), b.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void handle(BoonMenu m, ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null) run.trackBoonMenu(m.revision, m.open);
        }
    }

    // ---------------- сервер → клиент ----------------

    /** Числа, нужные клиенту для предсказания (берутся из серверного конфига). */
    public record Tuning(int minInterval, int window, int dashCharges, int dashRecharge, int dashTicks, float dashDistance,
                         int dashStrikeWindow, int throwCooldown) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(minInterval); b.writeVarInt(window); b.writeVarInt(dashCharges); b.writeVarInt(dashRecharge);
            b.writeVarInt(dashTicks); b.writeFloat(dashDistance); b.writeVarInt(dashStrikeWindow); b.writeVarInt(throwCooldown);
        }
        static Tuning read(FriendlyByteBuf b) {
            return new Tuning(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readFloat(),
                    b.readVarInt(), b.readVarInt());
        }
    }

    public record RunState(boolean inRun, Tuning tuning) implements CustomPacketPayload {
        public static final Type<RunState> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "run_state"));
        public static final StreamCodec<FriendlyByteBuf, RunState> CODEC = StreamCodec.of((b, m) -> write(m, b), RunState::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(RunState m, FriendlyByteBuf b) { b.writeBoolean(m.inRun); m.tuning.write(b); }
        public static RunState read(FriendlyByteBuf b) { return new RunState(b.readBoolean(), Tuning.read(b)); }
    }

    public record BoonIcon(String id, byte rarity, byte slot, String icon, int level, double multiplier) {
        public BoonIcon(String id, byte rarity, byte slot, String icon) { this(id, rarity, slot, icon, 1, 1 + 0.3 * rarity); }
    }

    public record Hud(int dashCharges, int dashProgress, int specialReadyIn, boolean hammerFlying, int wave, int waves,
                      int enemiesLeft, int gold, List<BoonIcon> boons, String modifier, int room, int totalRooms, int roomRerolls) implements CustomPacketPayload {
        public Hud(int dc, int dp, int sr, boolean hf, int w, int ws, int el, int g, List<BoonIcon> boons, String mod, int room, int total) {
            this(dc, dp, sr, hf, w, ws, el, g, boons, mod, room, total, 1);
        }
        public static final Type<Hud> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "hud"));
        public static final StreamCodec<FriendlyByteBuf, Hud> CODEC = StreamCodec.of((b, m) -> write(m, b), Hud::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Hud m, FriendlyByteBuf b) {
            b.writeVarInt(m.dashCharges); b.writeVarInt(m.dashProgress); b.writeVarInt(m.specialReadyIn);
            b.writeBoolean(m.hammerFlying); b.writeVarInt(m.wave); b.writeVarInt(m.waves); b.writeVarInt(m.enemiesLeft);
            b.writeVarInt(m.gold);
            b.writeVarInt(m.boons.size());
            for (BoonIcon i : m.boons) { b.writeUtf(i.id); b.writeByte(i.rarity); b.writeByte(i.slot); b.writeUtf(i.icon); b.writeVarInt(i.level); b.writeDouble(i.multiplier); }
            b.writeUtf(m.modifier);
            b.writeVarInt(m.room); b.writeVarInt(m.totalRooms);
            b.writeVarInt(m.roomRerolls);
        }
        public static Hud read(FriendlyByteBuf b) {
            int dc = b.readVarInt(), dp = b.readVarInt(), sr = b.readVarInt();
            boolean hf = b.readBoolean();
            int w = b.readVarInt(), ws = b.readVarInt(), el = b.readVarInt(), g = b.readVarInt();
            int n = b.readVarInt();
            List<BoonIcon> list = new ArrayList<>();
            for (int i = 0; i < n; i++) list.add(new BoonIcon(b.readUtf(), b.readByte(), b.readByte(), b.readUtf(), b.readVarInt(), b.readDouble()));
            return new Hud(dc, dp, sr, hf, w, ws, el, g, list, b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt());
        }
    }

    /** Удар игрока: для анимации у других игроков, частиц-дуги и поправки предсказания у самого игрока. */
    public record Strike(int entityId, byte weapon, byte step, boolean dashStrike, boolean finisher, float yaw) implements CustomPacketPayload {
        public static final Type<Strike> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "strike"));
        public static final StreamCodec<FriendlyByteBuf, Strike> CODEC = StreamCodec.of((b, m) -> write(m, b), Strike::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Strike m, FriendlyByteBuf b) {
            b.writeVarInt(m.entityId); b.writeByte(m.weapon); b.writeByte(m.step); b.writeBoolean(m.dashStrike);
            b.writeBoolean(m.finisher); b.writeFloat(m.yaw);
        }
        public static Strike read(FriendlyByteBuf b) {
            return new Strike(b.readVarInt(), b.readByte(), b.readByte(), b.readBoolean(), b.readBoolean(), b.readFloat());
        }
    }

    public static final byte STYLE_SPARKS = 0, STYLE_FIRE = 1, STYLE_RUNE = 2, STYLE_WARD = 3, STYLE_MEMORY = 4;

    /** Телеграф атаки врага: та же фигура, что проверяет урон на сервере. */
    public record Telegraph(int sourceId, byte style, int duration, AttackShape shape) implements CustomPacketPayload {
        public static final Type<Telegraph> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "telegraph"));
        public static final StreamCodec<FriendlyByteBuf, Telegraph> CODEC = StreamCodec.of((b, m) -> write(m, b), Telegraph::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Telegraph m, FriendlyByteBuf b) {
            b.writeVarInt(m.sourceId); b.writeByte(m.style); b.writeVarInt(m.duration); m.shape.write(b);
        }
        public static Telegraph read(FriendlyByteBuf b) {
            return new Telegraph(b.readVarInt(), b.readByte(), b.readVarInt(), AttackShape.read(b));
        }
    }

    public static final byte FX_HIT = 0, FX_SLAM = 1, FX_LIGHTNING = 2, FX_FIRE_TRAIL = 3, FX_SPAWN = 4, FX_SHAKE = 5,
            FX_BURST = 6, FX_SHIELD = 7, FX_TELEPORT = 8, FX_IMP_LEAP = 9,
            /** Хит-стоп задержал замах: x — id врага, param — на сколько тиков. */
            FX_TELEGRAPH_DELAY = 10, FX_GUARD_POSE = 11;

    /** Визуальный эффект; клиент рисует частицы с учётом своего конфига. */
    public record Fx(byte kind, double x, double y, double z, double x2, double y2, double z2, float param) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "fx"));
        public static final StreamCodec<FriendlyByteBuf, Fx> CODEC = StreamCodec.of((b, m) -> write(m, b), Fx::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static Fx at(byte kind, double x, double y, double z, float param) {
            return new Fx(kind, x, y, z, x, y, z, param);
        }
        public static void write(Fx m, FriendlyByteBuf b) {
            b.writeByte(m.kind); b.writeDouble(m.x); b.writeDouble(m.y); b.writeDouble(m.z);
            b.writeDouble(m.x2); b.writeDouble(m.y2); b.writeDouble(m.z2); b.writeFloat(m.param);
        }
        public static Fx read(FriendlyByteBuf b) {
            return new Fx(b.readByte(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(),
                    b.readDouble(), b.readFloat());
        }
    }

    public record OfferEntry(String id, byte rarity, String replaces, String icon, byte slot, byte school, int level,
                             double multiplier, boolean upgrade, String weaponTitleKey) {
        public OfferEntry(String id, byte rarity, String replaces, String icon, byte slot, byte school) {
            this(id, rarity, replaces, icon, slot, school, 1, 1 + 0.3 * rarity, false, "");
        }
    }

    public record BoonOffer(List<OfferEntry> entries, int revision, int rerolls, int skipGold) implements CustomPacketPayload {
        public static final Type<BoonOffer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "boon_offer"));
        public static final StreamCodec<FriendlyByteBuf, BoonOffer> CODEC = StreamCodec.of((b, m) -> write(m, b), BoonOffer::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(BoonOffer m, FriendlyByteBuf b) {
            b.writeVarInt(m.entries.size());
            for (OfferEntry e : m.entries) {
                b.writeUtf(e.id); b.writeByte(e.rarity); b.writeUtf(e.replaces); b.writeUtf(e.icon); b.writeByte(e.slot); b.writeByte(e.school);
                b.writeVarInt(e.level); b.writeDouble(e.multiplier); b.writeBoolean(e.upgrade); b.writeUtf(e.weaponTitleKey);
            }
            b.writeVarInt(m.revision); b.writeVarInt(m.rerolls); b.writeVarInt(m.skipGold);
        }
        public static BoonOffer read(FriendlyByteBuf b) {
            int n = b.readVarInt();
            List<OfferEntry> list = new ArrayList<>();
            for (int i = 0; i < n; i++) list.add(new OfferEntry(b.readUtf(), b.readByte(), b.readUtf(), b.readUtf(), b.readByte(), b.readByte(), b.readVarInt(), b.readDouble(), b.readBoolean(), b.readUtf()));
            return new BoonOffer(list, b.readVarInt(), b.readVarInt(), b.readVarInt());
        }
    }

    public record LootOffer(long runId, int room, com.razlom.run.WeaponLoot.View current,
                            com.razlom.run.WeaponLoot.View found, List<String> dormantBoonKeys, boolean twoBoons) implements CustomPacketPayload {
        public LootOffer(long runId, int room, com.razlom.run.WeaponLoot.View current,
                         com.razlom.run.WeaponLoot.View found, List<String> dormantBoonKeys) {
            this(runId, room, current, found, dormantBoonKeys, false);
        }

        public static final Type<LootOffer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "loot_offer"));
        public static final StreamCodec<FriendlyByteBuf, LootOffer> CODEC = StreamCodec.of(
                (buf, offer) -> {
                    buf.writeLong(offer.runId);
                    buf.writeVarInt(offer.room);
                    offer.current.write(buf);
                    offer.found.write(buf);
                    buf.writeCollection(offer.dormantBoonKeys, (b, key) -> b.writeUtf(key));
                    buf.writeBoolean(offer.twoBoons);
                },
                buf -> new LootOffer(buf.readLong(), buf.readVarInt(), com.razlom.run.WeaponLoot.View.read(buf),
                        com.razlom.run.WeaponLoot.View.read(buf), buf.readList(FriendlyByteBuf::readUtf), buf.readBoolean()));
        @Override public Type<LootOffer> type() { return TYPE; }
    }

    public record ChooseLoot(long runId, int room, boolean equip) implements CustomPacketPayload {
        public static final Type<ChooseLoot> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "choose_loot"));
        public static final StreamCodec<FriendlyByteBuf, ChooseLoot> CODEC = StreamCodec.of(
                (buf, choice) -> {
                    buf.writeLong(choice.runId);
                    buf.writeVarInt(choice.room);
                    buf.writeBoolean(choice.equip);
                },
                buf -> new ChooseLoot(buf.readLong(), buf.readVarInt(), buf.readBoolean()));
        @Override public Type<ChooseLoot> type() { return TYPE; }

        public static void handle(ChooseLoot choice, ServerPlayer player) {
            var run = RunManager.get(player);
            if (run != null && run.id() == choice.runId) run.chooseLoot(player, choice.room, choice.equip);
        }
    }

    public record Summary(boolean victory, int seconds, int rooms, int kills, int gold, int embers, int ingots) implements CustomPacketPayload {
        public static final Type<Summary> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "summary"));
        public static final StreamCodec<FriendlyByteBuf, Summary> CODEC = StreamCodec.of((b, m) -> write(m, b), Summary::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Summary m, FriendlyByteBuf b) {
            b.writeBoolean(m.victory); b.writeVarInt(m.seconds); b.writeVarInt(m.rooms); b.writeVarInt(m.kills);
            b.writeVarInt(m.gold); b.writeVarInt(m.embers); b.writeVarInt(m.ingots);
        }
        public static Summary read(FriendlyByteBuf b) {
            return new Summary(b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readVarInt());
        }
    }

    /** Сервер отклонил рывок: клиент сбрасывает предсказание (позицию сервер уже вернул телепортом). */
    public record DashReject(int charges) implements CustomPacketPayload {
        public static final Type<DashReject> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "dash_reject"));
        public static final StreamCodec<FriendlyByteBuf, DashReject> CODEC = StreamCodec.of((b, m) -> write(m, b), DashReject::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(DashReject m, FriendlyByteBuf b) { b.writeVarInt(m.charges); }
        public static DashReject read(FriendlyByteBuf b) { return new DashReject(b.readVarInt()); }
    }

    /** Заставка Двора Маски: положение разлома для камеры. */
    public record Intro(double cx, double cy, double cz) implements CustomPacketPayload {
        public static final Type<Intro> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "intro"));
        public static final StreamCodec<FriendlyByteBuf, Intro> CODEC = StreamCodec.of((b, m) -> write(m, b), Intro::read);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public static void write(Intro m, FriendlyByteBuf b) {
            b.writeDouble(m.cx); b.writeDouble(m.cy); b.writeDouble(m.cz);
        }
        public static Intro read(FriendlyByteBuf b) {
            return new Intro(b.readDouble(), b.readDouble(), b.readDouble());
        }
    }

    private Messages() {}
}
