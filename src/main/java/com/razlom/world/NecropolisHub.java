package com.razlom.world;

import com.razlom.block.HubStationBlock;
import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * «Двор Маски» — стартовая комната некрополя по концепту (STYLE_NECROPOLIS.md, MOCKUP_FIXES.md).
 * Двор 35×31 на уступе, маска-врата 13×14 с рельефом, город террасами за ней, акведук, замок с колоколом.
 * Строится один раз при создании мира. Север — направление взгляда игрока на маску.
 */
public final class NecropolisHub {
    public static final int Y = 64;                  // уровень мостовой
    public static final BlockPos MASK_PORTAL = new BlockPos(0, Y + 1, -14);
    public static final BlockPos SPAWN = MASK_PORTAL.south(7);
    private static final int FLAGS = Block.UPDATE_CLIENTS;
    private static final int FOG_FLOOR = 34;         // ниже — только туман

    private final ServerLevel level;
    private final RandomSource rnd;
    private final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

    private NecropolisHub(ServerLevel level) {
        this.level = level;
        this.rnd = RandomSource.create(0x5A2B10C1L);
    }

    public static void build(ServerLevel level) {
        NecropolisHub b = new NecropolisHub(level);
        b.courtyard();
        b.maskWall();
        b.mask();
        b.sides();
        buildApproaches(level);
        b.foreground();
        b.city();
        b.aqueduct();
        b.castle();
        b.lowerQuarter();
    }

    /** Цвет пола ведёт от площадки появления к разлому и двум станциям. */
    public static void buildApproaches(ServerLevel level) {
        NecropolisHub b = new NecropolisHub(level);
        for (int z = -13; z <= 13; z++) {
            for (int x = -1; x <= 1; x++) {
                b.set(x, Y, z, (z < -9 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_DEEPSLATE).defaultBlockState());
            }
        }
        for (int side : new int[]{-1, 1}) {
            for (int x = 3; x <= 20; x++) {
                Block material = side < 0 ? Blocks.WAXED_WEATHERED_CUT_COPPER : Blocks.WAXED_OXIDIZED_CUT_COPPER;
                if (x % 4 == 0) material = Blocks.CHISELED_DEEPSLATE;
                b.set(side * x, Y, -7, material.defaultBlockState());
            }
            b.set(side * 5, Y + 1, -10, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
            b.set(side * 5, Y + 2, -10, Blocks.SOUL_LANTERN.defaultBlockState());
        }
    }

    // =================================================================== базовые операции

    private void set(int x, int y, int z, BlockState s) {
        level.setBlock(m.set(x, y, z), s, FLAGS);
    }

    private void setUpd(int x, int y, int z, BlockState s) {
        level.setBlock(m.set(x, y, z), s, Block.UPDATE_ALL);
    }

    private interface Mat { BlockState at(int x, int y, int z); }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Mat mat) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set(x, y, z, mat.at(x, y, z));
    }

    private static double hash(int x, int y, int z) {
        long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L ^ 0x9E3779B97F4A7C15L;
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** Гладкий шум для пятен (патина, ржавчина, кладка). */
    private static double noise(double x, double y, double z, double s) {
        x /= s; y /= s; z /= s;
        int xi = Mth.floor(x), yi = Mth.floor(y), zi = Mth.floor(z);
        double fx = x - xi, fy = y - yi, fz = z - zi;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy); fz = fz * fz * (3 - 2 * fz);
        double r = 0;
        for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 2; dy++) for (int dz = 0; dz < 2; dz++) {
            double w = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
            r += w * hash(xi + dx, yi + dy, zi + dz);
        }
        return r;
    }

    /** Кладка стен: пятнами, низ темнее. */
    private BlockState stone(int x, int y, int z, int baseY) {
        double n = noise(x, y, z, 5);
        double h = hash(x, y, z);
        if (y - baseY < 2) return h < 0.5 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE_TILES.defaultBlockState();
        if (h < 0.12) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
        if (n < 0.38) return Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        if (n > 0.72) return Blocks.TUFF_BRICKS.defaultBlockState();
        return Blocks.DEEPSLATE_BRICKS.defaultBlockState();
    }

    private int copperStage(int x, int y, int z) {
        double n = noise(x + 100, y * 1.6, z, 3.2) + (hash(x, y, z) - 0.5) * 0.15;
        return n < 0.62 ? 0 : (n < 0.78 ? 1 : 2); // 0 окисленная, 1 выветренная, 2 обнажённая (ржавчина)
    }

    private BlockState copper(int x, int y, int z) {
        return switch (copperStage(x, y, z)) {
            case 0 -> Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
            case 1 -> Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState();
            default -> Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState();
        };
    }

    private BlockState copperStairs(int x, int y, int z, Direction facing, boolean top) {
        Block b = switch (copperStage(x, y, z)) {
            case 0 -> Blocks.WAXED_OXIDIZED_CUT_COPPER_STAIRS;
            case 1 -> Blocks.WAXED_WEATHERED_CUT_COPPER_STAIRS;
            default -> Blocks.WAXED_EXPOSED_CUT_COPPER_STAIRS;
        };
        return b.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM);
    }

    private BlockState copperSlab(int x, int y, int z, SlabType type) {
        Block b = switch (copperStage(x, y, z)) {
            case 0 -> Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB;
            case 1 -> Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB;
            default -> Blocks.WAXED_EXPOSED_CUT_COPPER_SLAB;
        };
        return b.defaultBlockState().setValue(SlabBlock.TYPE, type);
    }

    private static BlockState stairs(Block b, Direction f, boolean top) {
        return b.defaultBlockState().setValue(StairBlock.FACING, f).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM);
    }

    // =================================================================== двор

    private void courtyard() {
        // мостовая: крупная плитка, швы, кайма, медные стоки с подсветкой
        for (int x = -17; x <= 17; x++) {
            for (int z = -15; z <= 15; z++) {
                BlockState s;
                boolean border = Math.abs(x) == 17 || Math.abs(z) == 15;
                if (border) s = Blocks.TUFF_BRICKS.defaultBlockState();
                else if (Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4) {
                    s = Blocks.WAXED_OXIDIZED_COPPER_GRATE.defaultBlockState();
                    set(x, Y - 1, z, Blocks.SEA_LANTERN.defaultBlockState());
                } else if (Math.floorMod(x, 4) == 0 || Math.floorMod(z, 4) == 0) s = Blocks.DEEPSLATE_TILES.defaultBlockState();
                else s = hash(x, Y, z) < 0.1 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                            : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                set(x, Y, z, s);
                if (s.getBlock() != Blocks.WAXED_OXIDIZED_COPPER_GRATE) set(x, Y - 1, z, Blocks.BLACKSTONE.defaultBlockState());
            }
        }
        // подпорная стена уступа (видна из обрыва) с контрфорсами
        for (int x = -18; x <= 18; x++) for (int z = -16; z <= 24; z++) {
            boolean edge = Math.abs(x) == 18 || z == 24;
            if (!edge) continue;
            for (int y = FOG_FLOOR; y < Y; y++) set(x, y, z, stone(x, y, z, FOG_FLOOR));
        }
        for (int z = -12; z <= 22; z += 6) for (int s = -1; s <= 1; s += 2) {
            int x = s * 19;
            for (int y = FOG_FLOOR; y < Y - 2; y++) set(x, y, z, Blocks.POLISHED_BASALT.defaultBlockState());
            set(x, Y - 2, z, stairs(Blocks.DEEPSLATE_BRICK_STAIRS, s > 0 ? Direction.WEST : Direction.EAST, false));
        }
        // колонны
        for (int[] p : new int[][]{{-12, -6}, {11, -6}, {-9, 6}, {8, 6}}) pillar(p[0], p[1]);
        // фонари душ на столбах по углам
        for (int[] p : new int[][]{{-15, -12}, {15, -12}, {-15, 11}, {15, 11}}) lampPost(p[0], p[1]);
        // балюстрада по бокам южной половины
        for (int z = -1; z <= 15; z++) for (int s = -1; s <= 1; s += 2) {
            int x = s * 17;
            setUpd(x, Y + 1, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
            set(x, Y + 2, z, Blocks.BARRIER.defaultBlockState());
            set(x, Y + 3, z, Blocks.BARRIER.defaultBlockState());
        }
    }

    private void pillar(int x, int z) {
        for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
            int px = x + dx, pz = z + dz;
            set(px, Y + 1, pz, Blocks.CHISELED_DEEPSLATE.defaultBlockState());
            for (int y = Y + 2; y <= Y + 3; y++) set(px, y, pz, Blocks.DEEPSLATE_TILES.defaultBlockState());
            set(px, Y + 4, pz, Blocks.CHISELED_DEEPSLATE.defaultBlockState());
            set(px, Y + 5, pz, Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState());
        }
    }

    private void lampPost(int x, int z) {
        for (int y = Y + 1; y <= Y + 3; y++) setUpd(x, y, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
        set(x, Y + 4, z, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        int dx = x > 0 ? -1 : 1;
        set(x + dx, Y + 4, z, stairs(Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, dx > 0 ? Direction.WEST : Direction.EAST, true));
        set(x + dx, Y + 3, z, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }

    // =================================================================== стена маски

    private void maskWall() {
        for (int x = -16; x <= 16; x++) {
            int top = Math.abs(x) <= 9 ? Y + 22 : (Math.abs(x) <= 13 ? Y + 18 : Y + 15);
            for (int y = Y + 1; y <= top; y++) for (int z = -19; z <= -17; z++) set(x, y, z, stone(x, y, z, Y + 1));
            // медный карниз по верху ступеней
            set(x, top + 1, -17, copperSlab(x, top + 1, -17, SlabType.BOTTOM));
            set(x, top, -16, copperStairs(x, top, -16, Direction.NORTH, true));
        }
        // пилоны по бокам маски
        for (int s = -1; s <= 1; s += 2) {
            int cx = s * 13;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -16; dz <= -14; dz++) for (int y = Y + 1; y <= Y + 19; y++) {
                int x = cx + dx;
                boolean band = (y - Y) % 6 == 0;
                set(x, y, dz, band ? Blocks.CHISELED_DEEPSLATE.defaultBlockState()
                        : (Math.abs(dx) == 1 && (dz == -14) ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : Blocks.POLISHED_DEEPSLATE.defaultBlockState()));
            }
            for (int dx = -2; dx <= 2; dx++) for (int dz = -17; dz <= -13; dz++) set(cx + dx, Y + 20, dz, copper(cx + dx, Y + 20, dz));
            for (int dx = -1; dx <= 1; dx++) for (int dz = -16; dz <= -14; dz++) set(cx + dx, Y + 21, dz, copperSlab(cx + dx, Y + 21, dz, SlabType.BOTTOM));
            // жаровня перед пилоном
            int bz = -11; cx = s * 11;
            set(cx, Y + 1, bz, Blocks.NETHERRACK.defaultBlockState());
            set(cx, Y + 2, bz, Blocks.FIRE.defaultBlockState());
            for (Direction d : Direction.Plane.HORIZONTAL) {
                set(cx + d.getStepX(), Y + 1, bz + d.getStepZ(), stairs(Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, d.getOpposite(), false));
            }
            // знамёна с черепом: по два в столбик
            banner(s * 16, Y + 13, -16);
            banner(s * 16, Y + 9, -16);
        }
    }

    private void banner(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        level.setBlock(pos, Blocks.RED_WALL_BANNER.defaultBlockState().setValue(WallBannerBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof BannerBlockEntity be) {
            var reg = level.registryAccess().registryOrThrow(Registries.BANNER_PATTERN);
            BannerPatternLayers layers = new BannerPatternLayers.Builder()
                    .add(reg.getHolderOrThrow(BannerPatterns.SKULL), DyeColor.LIGHT_GRAY)
                    .add(reg.getHolderOrThrow(BannerPatterns.BORDER), DyeColor.BLACK)
                    .add(reg.getHolderOrThrow(BannerPatterns.GRADIENT_UP), DyeColor.BLACK)
                    .build();
            ItemStack stack = new ItemStack(Items.RED_BANNER);
            stack.set(DataComponents.BANNER_PATTERNS, layers);
            be.fromItem(stack, DyeColor.RED);
            be.setChanged();
            level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), Block.UPDATE_ALL);
        }
    }

    // =================================================================== маска

    /** Маска — Blockbench-модель (art/razlom-funeral-mask.bbmodel), рендер на якоре; объём закрыт барьерами. */
    private void mask() {
        MaskModel mm = MaskModel.get();
        for (int[] c : mm.cells) set(c[0], Y + 1 + c[1], c[2], Blocks.BARRIER.defaultBlockState());
        // щель-портал: под светящимся швом модели, проход 1 блок между косяками
        for (int y = Y + 1; y <= Y + 7; y++) {
            set(MASK_PORTAL.getX(), y, MASK_PORTAL.getZ(), ModRegistry.RIFT_PORTAL.get().defaultBlockState());
            set(0, y, -15, Blocks.BARRIER.defaultBlockState());
        }
        set(0, Y + 1, -12, ModRegistry.MASK_ANCHOR.get().defaultBlockState());
        for (int x = -2; x <= 2; x++) set(x, Y, -13, Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState());
    }

    // =================================================================== бока двора: арки с Горном и стойкой

    private void sides() {
        for (int s = -1; s <= 1; s += 2) {
            for (int z = -16; z <= -2; z++) for (int y = Y + 1; y <= Y + 7; y++) for (int d = 18; d <= 20; d++) {
                set(s * d, y, z, stone(s * d, y, z, Y + 1));
            }
            for (int z = -17; z <= -1; z++) {
                set(s * 17, Y + 8, z, copperStairs(s * 17, Y + 8, z, s > 0 ? Direction.EAST : Direction.WEST, false));
                for (int d = 18; d <= 20; d++) set(s * d, Y + 8, z, copper(s * d, Y + 8, z));
                set(s * 21, Y + 8, z, copperStairs(s * 21, Y + 8, z, s > 0 ? Direction.WEST : Direction.EAST, false));
            }
            // арка-тоннель
            for (int z = -8; z <= -6; z++) for (int y = Y + 1; y <= Y + 5; y++) for (int d = 18; d <= 26; d++) {
                set(s * d, y, z, Blocks.AIR.defaultBlockState());
            }
            for (int d = 18; d <= 26; d++) {
                for (int y = Y; y <= Y + 6; y++) { set(s * d, y, -9, Blocks.DEEPSLATE_BRICKS.defaultBlockState()); set(s * d, y, -5, Blocks.DEEPSLATE_BRICKS.defaultBlockState()); }
                for (int z = -9; z <= -5; z++) { set(s * d, Y + 6, z, Blocks.DEEPSLATE_BRICKS.defaultBlockState()); set(s * d, Y, z, Blocks.DEEPSLATE_TILES.defaultBlockState()); }
            }
            set(s * 18, Y + 5, -8, stairs(Blocks.DEEPSLATE_BRICK_STAIRS, Direction.SOUTH, true));
            set(s * 18, Y + 5, -6, stairs(Blocks.DEEPSLATE_BRICK_STAIRS, Direction.NORTH, true));
            for (int z = -9; z <= -5; z++) set(s * 18, Y + 6, z, Blocks.CHISELED_DEEPSLATE.defaultBlockState());
            // в глубине — огонь душ
            for (int z = -8; z <= -6; z++) { set(s * 27, Y, z, Blocks.SOUL_SOIL.defaultBlockState()); set(s * 27, Y + 1, z, Blocks.SOUL_FIRE.defaultBlockState()); }
            for (int z = -9; z <= -5; z++) for (int y = Y; y <= Y + 6; y++) set(s * 28, y, z, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
        }
        // Горн (запад) и стойка оружия (восток) — в арках
        set(-21, Y + 1, -7, ModRegistry.FORGE_ALTAR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        set(21, Y + 1, -7, ModRegistry.WEAPON_RACK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.WEST));
    }

    // =================================================================== передний план: лестница, арки с цепями

    private void foreground() {
        // смотровая площадка над двором и широкая лестница вниз
        for (int x = -17; x <= 17; x++) set(x, Y, 16, Blocks.TUFF_BRICKS.defaultBlockState());
        for (int i = 0; i < 4; i++) {
            int z = 16 + i;
            for (int x = -8; x <= 8; x++) {
                for (int y = Y; y <= Y + i; y++) set(x, y, z, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
                set(x, Y + 1 + i, z, stairs(Blocks.DEEPSLATE_BRICK_STAIRS, Direction.SOUTH, false));
            }
            // щёки лестницы
            for (int sx = -1; sx <= 1; sx += 2) for (int y = Y; y <= Y + 1 + i; y++) set(sx * 9, y, z, stone(sx * 9, y, z, Y));
        }
        for (int x = -9; x <= 9; x++) for (int z = 20; z <= 24; z++) {
            for (int y = Y; y <= Y + 3; y++) set(x, y, z, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            set(x, Y + 4, z, Math.floorMod(x + z, 3) == 0 ? Blocks.DEEPSLATE_TILES.defaultBlockState() : Blocks.POLISHED_DEEPSLATE.defaultBlockState());
        }
        for (int x = -9; x <= 9; x++) { set(x, Y + 5, 25, Blocks.BARRIER.defaultBlockState()); set(x, Y + 6, 25, Blocks.BARRIER.defaultBlockState()); }
        // фонари на щеках лестницы
        for (int sx = -1; sx <= 1; sx += 2) {
            int x = sx * 9;
            set(x, Y + 5, 19, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            setUpd(x, Y + 6, 19, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
            set(x, Y + 7, 19, Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState());
            set(x - sx, Y + 7, 19, Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
            set(x - sx, Y + 6, 19, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
        // обрамляющие колонны по бокам площадки, балка и цепи — край кадра
        for (int s = -1; s <= 1; s += 2) {
            for (int dx = 0; dx <= 1; dx++) for (int z = 21; z <= 22; z++) for (int y = Y; y <= Y + 18; y++) {
                set(s * (10 + dx), y, z, stone(s * (10 + dx), y, z, Y + 5));
            }
            for (int x = 6; x <= 12; x++) for (int z = 20; z <= 23; z++) {
                set(s * x, Y + 19, z, stone(s * x, Y + 19, z, Y));
                set(s * x, Y + 20, z, copperSlab(s * x, Y + 20, z, SlabType.BOTTOM));
            }
            for (int x = 6; x <= 9; x++) set(s * x, Y + 18, 20, stairs(Blocks.DEEPSLATE_BRICK_STAIRS, Direction.SOUTH, true));
            for (int y = Y + 11; y <= Y + 18; y++) setUpd(s * 7, y, 21, Blocks.CHAIN.defaultBlockState());
            for (int y = Y + 14; y <= Y + 18; y++) setUpd(s * 8, y, 22, Blocks.CHAIN.defaultBlockState());
        }
    }

    // =================================================================== город

    private void city() {
        // Т1: крылья у двора и ряд за стеной маски
        building(-52, -18, 12, 11, Y - 12, 24, true);
        building(-38, -40, 10, 12, Y - 4, 24, false);
        building(-48, -30, 9, 9, Y - 10, 26, false);
        building(30, -14, 12, 11, Y - 8, 24, true);
        building(26, -34, 11, 10, Y, 22, false);
        building(40, -28, 9, 10, Y - 10, 28, false);
        building(-26, -30, 9, 9, Y, 22, false);
        building(-14, -32, 8, 10, Y, 17, false);
        building(5, -31, 9, 9, Y, 18, false);
        building(17, -30, 8, 9, Y, 21, false);
        terraceWall(-60, 60, -42, Y + 8);
        // Т2
        int[][] t2 = {{-58, -55, 11, 10, 20}, {-45, -50, 9, 9, 22}, {-33, -56, 10, 10, 17}, {-21, -51, 9, 11, 19},
                {-9, -57, 10, 9, 14}, {3, -50, 9, 10, 15}, {14, -56, 10, 9, 18}, {26, -50, 9, 10, 21}, {38, -55, 11, 10, 22}, {50, -49, 9, 9, 18}};
        for (int[] b : t2) building(b[0], b[1], b[2], b[3], Y + 8, b[4], false);
        terraceWall(-75, 75, -74, Y + 22);
        // Т3
        for (int i = 0; i < 13; i++) {
            int x = -72 + i * 11 + rnd.nextInt(3);
            int z = -78 - rnd.nextInt(18);
            building(x, z, 8 + rnd.nextInt(4), 8 + rnd.nextInt(4), Y + 22, 16 + rnd.nextInt(16), false);
        }
    }

    /** Подпорная стена террасы с контрфорсами и глухими арками, верх — площадка. */
    private void terraceWall(int x0, int x1, int z, int top) {
        for (int x = x0; x <= x1; x++) {
            for (int y = FOG_FLOOR; y <= top; y++) set(x, y, z, stone(x, y, z, FOG_FLOOR));
            for (int zz = z - 30; zz < z; zz++) set(x, top, zz, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            if (Math.floorMod(x, 9) == 0) {
                for (int y = FOG_FLOOR; y < top - 1; y++) set(x, y, z + 1, Blocks.POLISHED_BASALT.defaultBlockState());
            } else if (Math.floorMod(x, 9) >= 3 && Math.floorMod(x, 9) <= 6) {
                for (int y = top - 9; y <= top - 4; y++) set(x, y, z, Blocks.BLACKSTONE.defaultBlockState());
            }
            set(x, top + 1, z, Math.floorMod(x, 2) == 0 ? Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState()
                    : copperSlab(x, top + 1, z, SlabType.BOTTOM));
        }
    }

    /**
     * Здание: цоколь, пилястры, межэтажные карнизы, ряды арочных окон (часть горит), медная скатная крыша,
     * иногда башенка и дымящая труба. Фундамент уходит вниз в туман.
     */
    private void building(int x0, int z0, int w, int d, int base, int h, boolean arcade) {
        int x1 = x0 + w - 1, z1 = z0 + d - 1, top = base + h;
        // фундамент вниз
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            if (edge) for (int y = Math.max(FOG_FLOOR, base - 30); y < base; y++) set(x, y, z, stone(x, y, z, FOG_FLOOR));
        }
        for (int y = base; y <= top; y++) {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1;
                if (!edgeX && !edgeZ) { set(x, y, z, Blocks.AIR.defaultBlockState()); continue; }
                int along = edgeZ ? x - x0 : z - z0;
                int len = edgeZ ? w : d;
                int ry = y - base;
                boolean corner = edgeX && edgeZ;
                boolean pilaster = corner || along % 4 == 0;
                boolean cornice = ry > 2 && ry % 5 == 0;
                BlockState s;
                if (ry < 2) s = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
                else if (cornice) s = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                else if (pilaster) s = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
                else s = stone(x, y, z, base);
                // окна: в каждом пролёте между пилястрами, по 2 блока высотой
                int inBay = along % 4;
                boolean windowCol = !pilaster && (inBay == 2 || (arcade && inBay != 0)) && along > 0 && along < len - 1;
                int floorRow = (ry - 3) % 5;
                if (windowCol && ry >= 3 && ry < h - 1 && (floorRow == 1 || floorRow == 2)) {
                    boolean lit = hash(x0 * 7 + along / 4, ry / 5, z0 * 13 + (edgeZ ? (z == z0 ? 1 : 3) : (x == x0 ? 2 : 4))) < 0.62;
                    s = lit ? Blocks.ORANGE_STAINED_GLASS.defaultBlockState() : Blocks.BLACK_STAINED_GLASS.defaultBlockState();
                    if (lit) {
                        int ix = x + (x == x0 ? 1 : x == x1 ? -1 : 0), iz = z + (z == z0 ? 1 : z == z1 ? -1 : 0);
                        set(ix, y, iz, Blocks.SHROOMLIGHT.defaultBlockState());
                    }
                } else if (windowCol && ry >= 3 && floorRow == 3 && ry < h - 1) {
                    s = stairs(Blocks.DEEPSLATE_BRICK_STAIRS, edgeZ ? (z == z1 ? Direction.NORTH : Direction.SOUTH)
                            : (x == x1 ? Direction.WEST : Direction.EAST), true);
                }
                set(x, y, z, s);
            }
        }
        // карниз и медная скатная крыша (конёк вдоль длинной стороны)
        boolean ridgeX = w >= d;
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            if (x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1) set(x, top, z, copperSlab(x, top, z, SlabType.TOP));
        }
        int span = ridgeX ? d + 2 : w + 2;
        for (int i = 0; i < (span + 1) / 2; i++) {
            int y = top + 1 + i;
            for (int a = (ridgeX ? x0 - 1 : z0 - 1); a <= (ridgeX ? x1 + 1 : z1 + 1); a++) {
                int lo = (ridgeX ? z0 - 1 : x0 - 1) + i, hi = (ridgeX ? z1 + 1 : x1 + 1) - i;
                if (lo > hi) continue;
                boolean gable = a == (ridgeX ? x0 - 1 : z0 - 1) || a == (ridgeX ? x1 + 1 : z1 + 1);
                if (lo == hi) {
                    int x = ridgeX ? a : lo, z = ridgeX ? lo : a;
                    set(x, y, z, copperSlab(x, y, z, SlabType.BOTTOM));
                    continue;
                }
                for (int b = lo; b <= hi; b++) {
                    int x = ridgeX ? a : b, z = ridgeX ? b : a;
                    BlockState s;
                    if (b == lo) s = copperStairs(x, y, z, ridgeX ? Direction.SOUTH : Direction.EAST, false);
                    else if (b == hi) s = copperStairs(x, y, z, ridgeX ? Direction.NORTH : Direction.WEST, false);
                    else s = gable ? stone(x, y, z, base) : Blocks.AIR.defaultBlockState();
                    if (gable && b != lo && b != hi) s = stone(x, y, z, base);
                    set(x, y, z, s);
                }
            }
        }
        // башенка на коньке
        if (hash(x0, base, z0) < 0.35) {
            int tx = (x0 + x1) / 2 - 1, tz = (z0 + z1) / 2 - 1, ty = top + (span + 1) / 2 - 1;
            for (int y = ty; y <= ty + 5; y++) for (int x = tx; x <= tx + 2; x++) for (int z = tz; z <= tz + 2; z++) {
                boolean win = y == ty + 3 && (x == tx + 1 || z == tz + 1) && !(x == tx + 1 && z == tz + 1);
                set(x, y, z, win ? Blocks.ORANGE_STAINED_GLASS.defaultBlockState() : (x == tx + 1 && z == tz + 1 && y == ty + 3)
                        ? Blocks.SHROOMLIGHT.defaultBlockState() : stone(x, y, z, ty));
            }
            for (int x = tx - 1; x <= tx + 3; x++) for (int z = tz - 1; z <= tz + 3; z++) set(x, ty + 6, z, copper(x, ty + 6, z));
            for (int x = tx; x <= tx + 2; x++) for (int z = tz; z <= tz + 2; z++) set(x, ty + 7, z, copperSlab(x, ty + 7, z, SlabType.BOTTOM));
            set(tx + 1, ty + 8, tz + 1, Blocks.LIGHTNING_ROD.defaultBlockState());
        }
        // дымящая труба
        if (hash(z0, base, x0) < 0.45) {
            int cx = ridgeX ? x1 - 2 : x0 + 1, cz = ridgeX ? z0 + 1 : z1 - 2;
            int cTop = top + (span + 1) / 2 + 4 + (int) (hash(cx, 0, cz) * 6);
            for (int y = top + 1; y <= cTop; y++) for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
                set(cx + dx, y, cz + dz, (y % 4 == 0) ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState() : Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            }
            set(cx, cTop, cz, Blocks.HAY_BLOCK.defaultBlockState());
            set(cx, cTop + 1, cz, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.SIGNAL_FIRE, true));
        }
    }

    // =================================================================== акведук

    private void aqueduct() {
        aqueductAt(-90, 90, -66, Y + 8);
        aqueductAt(-110, -23, -26, Y - 14);
    }

    private void aqueductAt(int xa, int xb, int z0, int base) {
        for (int x = xa; x <= xb; x++) {
            int bay = Math.floorMod(x, 10);
            for (int z = z0; z >= z0 - 2; z--) {
                // нижний ярус: опоры через 10, арки
                for (int y = FOG_FLOOR; y <= base + 12; y++) {
                    boolean pier = bay <= 1;
                    double archH = base + 6 + Math.sqrt(Math.max(0, 16 - Math.pow(bay - 5.5, 2))) * 1.4;
                    if (pier || y >= archH) set(x, y, z, stone(x, y, z, FOG_FLOOR));
                }
                // верхний ярус: арки чаще
                int bay2 = Math.floorMod(x, 5);
                for (int y = base + 13; y <= base + 20; y++) {
                    boolean pier = bay2 == 0;
                    double archH = base + 15 + Math.sqrt(Math.max(0, 4 - Math.pow(bay2 - 2.5, 2))) * 1.6;
                    if (pier || y >= archH) set(x, y, z, stone(x, y, z, base + 13));
                }
            }
            // медный жёлоб сверху
            set(x, base + 21, z0, copper(x, base + 21, z0));
            set(x, base + 21, z0 - 2, copper(x, base + 21, z0 - 2));
            set(x, base + 21, z0 - 1, Blocks.WATER.defaultBlockState());
            set(x, base + 22, z0, copperSlab(x, base + 22, z0, SlabType.BOTTOM));
            set(x, base + 22, z0 - 2, copperSlab(x, base + 22, z0 - 2, SlabType.BOTTOM));
        }
    }

    // =================================================================== замок с колоколом

    private void castle() {
        int base = Y + 36, z0 = -118;
        terraceWall(-50, 50, -108, base);
        for (int x = -40; x <= 40; x++) for (int y = base; y <= base + 10; y++) set(x, y, z0, stone(x, y, z0, base));
        for (int x = -40; x <= 40; x += 2) set(x, base + 11, z0, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
        // две главные башни и арка с колоколом между ними
        tower(-10, z0 - 10, 7, base, 52);
        tower(5, z0 - 10, 7, base, 52);
        for (int x = -3; x <= 4; x++) for (int z = z0 - 10; z <= z0 - 4; z++) for (int y = base + 44; y <= base + 47; y++) {
            set(x, y, z, stone(x, y, z, base + 44));
        }
        for (int x = -3; x <= 4; x++) for (int z = z0 - 9; z <= z0 - 5; z++) for (int y = base + 38; y <= base + 43; y++) set(x, y, z, Blocks.AIR.defaultBlockState());
        set(0, base + 43, z0 - 7, Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING));
        set(0, base + 44, z0 - 7, Blocks.CHAIN.defaultBlockState());
        // меньшие башни
        tower(-30, z0 - 6, 6, base, 30);
        tower(22, z0 - 6, 6, base, 34);
        tower(-44, z0 - 14, 5, base - 8, 30);
        tower(38, z0 - 14, 5, base - 6, 28);
        for (int i = 0; i < 6; i++) building(-36 + i * 13, z0 - 24 - rnd.nextInt(6), 9, 9, base, 18 + rnd.nextInt(10), false);
    }

    private void tower(int x0, int z0, int s, int base, int h) {
        building(x0, z0, s, s, base, h, false);
        int top = base + h;
        for (int x = x0 - 1; x <= x0 + s; x++) for (int z = z0 - 1; z <= z0 + s; z++) {
            boolean edge = x == x0 - 1 || x == x0 + s || z == z0 - 1 || z == z0 + s;
            if (edge && Math.floorMod(x + z, 2) == 0) set(x, top + 1, z, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
        }
    }

    // =================================================================== нижний квартал в обрывах

    private void lowerQuarter() {
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 5; i++) {
                int x = s > 0 ? 24 + i * 11 : -24 - i * 11 - 9;
                int z = -4 + (i % 2) * 12 + rnd.nextInt(4);
                building(x, z, 9, 9, FOG_FLOOR + 6 + rnd.nextInt(6), 12 + rnd.nextInt(8), false);
            }
        }
    }

}
