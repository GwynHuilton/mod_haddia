package com.razlom.run;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StonecutterBlock;

/** Кладка старого акведука: два уступа, медные трубы и открытый шлак под настилом. */
final class SlagBridgeDecor {
    private static final Block MASONRY = Blocks.POLISHED_BLACKSTONE_BRICKS;
    private static final Block DARK = Blocks.POLISHED_DEEPSLATE;
    private static final Block STAIN = Blocks.WAXED_OXIDIZED_CUT_COPPER;
    private static final Block PIPE = Blocks.WAXED_WEATHERED_CUT_COPPER;
    private static final Block COLLAR = Blocks.WAXED_EXPOSED_CUT_COPPER;

    static void dress(ServerLevel level, BlockPos center) {
        layDeck(level, center);
        for (int side : new int[]{-1, 1}) {
            wallAndPipe(level, center, side);
            linedBasin(level, center, side);
            sawAndFasteners(level, center, side);
            dressLanding(level, center, side);
            SlagBridgeVista.build(level, center, side);
        }
        suspendMold(level, center);
        shadeDeck(level, center);
    }

    private static void layDeck(ServerLevel level, BlockPos center) {
        for (int z = -16; z <= 16; z++) {
            int edge = Math.abs(z) < 8 ? 3 : 4;
            for (int x = -edge; x <= edge; x++) {
                Block masonry = MASONRY;
                if (Math.abs(x) == edge) {
                    masonry = Math.abs(z) <= 2 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : DARK;
                } else if (Math.abs(x) == 2 && Math.floorMod(z + 2, 6) < 2 && Math.abs(z) > 2) {
                    masonry = STAIN;
                } else if (z == -8 || z == 8 || Math.abs(z) == 15) {
                    masonry = Blocks.CHISELED_DEEPSLATE;
                } else if (x == 0 && Math.floorMod(z, 4) == 0) {
                    masonry = Blocks.CHISELED_POLISHED_BLACKSTONE;
                } else if (Math.floorMod(z + 2 * x, 11) == 0) {
                    masonry = Blocks.CRACKED_DEEPSLATE_BRICKS;
                }
                set(level, center, x, 0, z, masonry);
            }
        }
    }

    private static void wallAndPipe(ServerLevel level, BlockPos center, int side) {
        int wall = side * 8;
        int face = side * 7;
        for (int z = -16; z <= 16; z++) {
            int distanceToPier = Math.min(16 - Math.abs(z), Math.abs(Math.abs(z) - 7));
            for (int y = SlagBridge.FLOOR_Y; y <= 0; y++) {
                set(level, center, wall, y, z, distanceToPier == 0 ? Blocks.POLISHED_BASALT : MASONRY);
            }
            for (int y = 1; y <= 6; y++) {
                Block block = Blocks.BARRIER;
                if (distanceToPier == 0) block = y == 4 ? STAIN : Blocks.POLISHED_BASALT;
                else if (distanceToPier <= y - 4) block = Blocks.CHISELED_DEEPSLATE;
                set(level, center, wall, y, z, block);
            }
            set(level, center, wall, 7, z, DARK);
            set(level, center, face, 7, z, distanceToPier == 0 ? COLLAR : PIPE);
            if (distanceToPier == 0) {
                set(level, center, face, 5, z, Blocks.SOUL_LANTERN);
                set(level, center, face, 6, z, DARK);
            }
        }
        for (int z : new int[]{-13, -4, 4, 13}) {
            set(level, center, face, 5, z, COLLAR);
            set(level, center, face, 1, z, Blocks.WAXED_OXIDIZED_COPPER_GRATE);
            set(level, center, face, 0, z, STAIN);
        }
    }

    private static void linedBasin(ServerLevel level, BlockPos center, int side) {
        for (int z = -16; z <= 16; z++) {
            // Две извилистые оранжевые жилы под бортами, без жидкости и растекания.
            int seam = side * (Math.floorMod(z + 3, 8) < 4 ? 5 : 6);
            set(level, center, seam, SlagBridge.FLOOR_Y, z, Blocks.SHROOMLIGHT);
            set(level, center, seam, SlagBridge.FLOOR_Y + 1, z, Blocks.ORANGE_STAINED_GLASS);
            set(level, center, side * 7, SlagBridge.FLOOR_Y, z,
                    Math.floorMod(z, 4) == 0 ? Blocks.BLACKSTONE : Blocks.BASALT);
        }
    }

    private static void sawAndFasteners(ServerLevel level, BlockPos center, int side) {
        var saw = center.offset(side * 3, 1, -1);
        level.setBlock(saw, Blocks.STONECUTTER.defaultBlockState()
                .setValue(StonecutterBlock.FACING, side < 0 ? Direction.EAST : Direction.WEST), ArenaBuilder.FLAGS);
        for (int z : new int[]{-2, 2}) {
            set(level, center, side * 3, 0, z, COLLAR);
            set(level, center, side * 3, -1, z, Blocks.WAXED_EXPOSED_COPPER_GRATE);
        }
        set(level, center, side * 3, 4, 0, Blocks.SOUL_LANTERN);
    }

    private static void dressLanding(ServerLevel level, BlockPos center, int end) {
        int wall = end * 17;
        for (int x = -7; x <= 7; x++) {
            set(level, center, x, 6, wall, Math.abs(x) == 6 || x == 0 ? Blocks.CHISELED_DEEPSLATE : STAIN);
            set(level, center, x, 7, wall, DARK);
        }
        for (int side : new int[]{-1, 1}) {
            for (int y = 0; y <= 5; y++) {
                set(level, center, side * 6, y, wall, y == 4 ? STAIN : Blocks.POLISHED_BASALT);
            }
            set(level, center, side * 6, 5, end * 16, Blocks.SOUL_LANTERN);
            // Парапет остаётся за пределами девятиблочной площадки.
            for (int z = 9; z <= 15; z++) {
                set(level, center, side * 5, 0, end * z, DARK);
                set(level, center, side * 5, 1, end * z, Blocks.POLISHED_BLACKSTONE_BRICK_WALL);
            }
        }
    }

    /** Свод затеняет настил днём, оставляя просветы к городу открытыми. */
    private static void shadeDeck(ServerLevel level, BlockPos center) {
        for (int z = -17; z <= 17; z++) {
            boolean rib = Math.floorMod(z + 2, 7) == 0;
            for (int x = -8; x <= 8; x++) {
                int height = 10 - Math.abs(x) / 3;
                set(level, center, x, height, z, rib ? Blocks.POLISHED_BASALT : MASONRY);
                if (Math.abs(x) == 3 || Math.abs(x) == 6) {
                    set(level, center, x, height - 1, z, rib ? STAIN : DARK);
                }
            }
        }
        // Утопленные фонари обозначают ось безопасного прохода и обе площадки.
        for (int z : new int[]{-12, -6, 6, 12}) {
            for (int x : new int[]{-2, 2}) {
                set(level, center, x, -1, z, Blocks.SEA_LANTERN);
                set(level, center, x, 0, z, Blocks.WAXED_OXIDIZED_COPPER_GRATE);
            }
        }
        set(level, center, 0, 3, 17, Blocks.SEA_LANTERN);
    }

    private static void suspendMold(ServerLevel level, BlockPos center) {
        for (int x = -7; x <= 7; x++) {
            set(level, center, x, 8, 2, Math.abs(x) == 2 || Math.abs(x) == 7 ? COLLAR : DARK);
        }
        for (int x : new int[]{-2, 2}) {
            set(level, center, x, 7, 2, Blocks.CHAIN);
            set(level, center, x, 6, 2, Blocks.CHAIN);
        }
    }

    private static void set(ServerLevel level, BlockPos center, int x, int y, int z, Block block) {
        level.setBlock(center.offset(x, y, z), block.defaultBlockState(), ArenaBuilder.FLAGS);
    }

    private SlagBridgeDecor() {}
}
