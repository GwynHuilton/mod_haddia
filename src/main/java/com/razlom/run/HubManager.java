package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.world.NecropolisHub;
import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Хаб: площадка с огнём, порталом, стойкой оружия и Горном. Ставится при первом входе в мир типа «Разлом». */
public final class HubManager {
    public static final BlockPos CENTER = new BlockPos(0, 64, 0);
    /** Точка появления во дворе перед маской. */
    public static final BlockPos SPAWN = NecropolisHub.SPAWN;
    public static final ResourceKey<Biome> RIFT_BIOME = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "rift"));

    /** Мир создан с типом «Разлом» — генератор использует наш пустой биом. */
    public static boolean isRazlomWorld(MinecraftServer server) {
        return server.overworld().getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream()
                .anyMatch(h -> h.is(RIFT_BIOME));
    }

    /** Только щель маски запускает забег; оставшийся портал арены не запускает новый. */
    public static boolean isMaskEntrance(net.minecraft.world.level.Level level, BlockPos pos) {
        BlockPos portal = NecropolisHub.MASK_PORTAL;
        return level instanceof ServerLevel sl && sl == sl.getServer().overworld()
                && pos.getX() == portal.getX() && pos.getZ() == portal.getZ()
                && pos.getY() >= portal.getY() && pos.getY() <= portal.getY() + 6;
    }

    public static void onServerStarted(MinecraftServer server) {
        if (!isRazlomWorld(server)) return;
        ServerLevel level = server.overworld();
        GameRules rules = server.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        rules.getRule(GameRules.RULE_DO_PATROL_SPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DO_TRADER_SPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DOINSOMNIA).set(false, server);
        rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
        level.setDayTime(18000);
        level.setWeatherParameters(1_000_000, 0, false, false);
        RunData data = RunData.get(server);
        if (!data.hubBuilt) {
            build(level);
            data.hubBuilt = true;
            data.setDirty();
            Razlom.LOG.info("Razlom: hub built");
        } else if (data.hubSafetyVersion < 2) {
            NecropolisHub.buildApproaches(level);
        }
        if (data.hubSafetyVersion < 1) {
            buildSafety(level);
        }
        if (data.hubSafetyVersion < 2) {
            data.hubSafetyVersion = 2;
            data.setDirty();
        }
        ensureArrival(level);
        level.setDefaultSpawnPos(SPAWN, 180f); // лицом к маске
    }

    /** Показ при подключении со стартовой площадки Двора Маски. */
    static void queueArrivalIntro(ServerPlayer p) {
        if (p.serverLevel() != p.server.overworld() || !isRazlomWorld(p.server)
                || p.isSpectator() || RunManager.get(p) != null
                || p.position().distanceToSqr(Vec3.atBottomCenterOf(SPAWN)) > 9) return;
        Vec3 target = Vec3.atBottomCenterOf(NecropolisHub.MASK_PORTAL);
        Net.toPlayer(p, new Messages.Intro(target.x, target.y, target.z));
    }

    public static void sendToHub(ServerPlayer p) {
        ServerLevel level = p.server.overworld();
        ensureArrival(level);
        p.stopRiding();
        p.teleportTo(level, SPAWN.getX() + 0.5, SPAWN.getY(), SPAWN.getZ() + 0.5, 180f, 0f);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.clearFire();
        if (isRazlomWorld(p.server)) p.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, SPAWN, 180f, true, false);
    }

    /** Исправляет точку возврата и в старых мирах с устаревшей отметкой HubBuilt. */
    public static void ensureArrival(ServerLevel level) {
        level.getChunkAt(SPAWN);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            BlockPos floor = SPAWN.offset(x, -1, z);
            level.setBlock(floor, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), ArenaBuilder.FLAGS);
            for (int y = 1; y <= 3; y++) level.setBlock(floor.above(y), Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
        }
    }

    /** Невидимая оболочка включает двор, боковые станции и верх лестницы. */
    public static void buildSafety(ServerLevel level) {
        for (int x = -30; x <= 30; x++) for (int z = -20; z <= 32; z++) {
            boolean edge = Math.abs(x) == 30 || z == -20 || z == 32;
            for (int y = 62; y <= 96; y++) {
                if (!edge && y != 62 && y != 96) continue;
                BlockPos b = new BlockPos(x, y, z);
                if (level.getBlockState(b).getCollisionShape(level, b).isEmpty())
                    level.setBlock(b, Blocks.BARRIER.defaultBlockState(), ArenaBuilder.FLAGS);
            }
        }
    }

    public static void protectPlayer(ServerPlayer p) {
        if (RunManager.get(p) != null || !p.isAlive() || p.isSpectator() || !isRazlomWorld(p.server)) return;
        if (p.serverLevel() != p.server.overworld() || unsafeHubPosition(p.position())) sendToHub(p);
    }

    public static boolean unsafeHubPosition(Vec3 pos) {
        return pos.y < 64 || pos.y >= 97 || pos.x <= -30 || pos.x >= 31 || pos.z <= -20 || pos.z >= 33;
    }

    /** Молот при первом входе. */
    public static void onFirstJoin(ServerPlayer p) {
        CompoundTag pd = p.getPersistentData();
        if (pd.getBoolean("razlom_welcomed")) return;
        pd.putBoolean("razlom_welcomed", true);
        p.getInventory().add(new ItemStack(ModRegistry.HAMMER.get()));
        sendToHub(p);
    }

    /** Хаб — «Двор Маски» некрополя (STYLE_NECROPOLIS.md). */
    static void build(ServerLevel level) {
        com.razlom.world.NecropolisHub.build(level);
    }

    private static void label(ServerLevel level, double x, double y, double z, String key) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:text_display");
        tag.putString("text", "{\"translate\":\"" + key + "\",\"color\":\"gold\"}");
        tag.putString("billboard", "center");
        tag.putString("alignment", "center");
        Entity e = EntityType.loadEntityRecursive(tag, level, ent -> {
            ent.moveTo(x, y, z, 0, 0);
            return ent;
        });
        if (e != null) level.addFreshEntity(e);
    }

    private HubManager() {}
}
