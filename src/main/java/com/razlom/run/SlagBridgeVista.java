package com.razlom.run;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BellAttachType;

/** Вид с моста на нижний акведук, литейный квартал и колокольню Некрополя. */
final class SlagBridgeVista {
    static final int EDGE_X = 30;
    static final int TOP_Y = 15;

    private static final Block MASONRY = Blocks.DEEPSLATE_BRICKS;
    private static final Block PIER = Blocks.POLISHED_BASALT;
    private static final Block PATINA = Blocks.WAXED_OXIDIZED_CUT_COPPER;
    private static final Block COPPER = Blocks.WAXED_WEATHERED_CUT_COPPER;

    static void build(ServerLevel level, BlockPos center, int side) {
        var view = new SlagBridgeVista(level, center, side);
        view.openRavine();
        view.aqueduct();
        if (side < 0) {
            view.terrace(20, -16, -6, 6);
            view.terrace(22, -5, 5, 8);
            view.terrace(19, 6, 16, 5);
            view.terrace(27, -6, 4, 10);
            view.chimney(26, -9, 12);
            view.chimney(28, 4, 14);
        } else {
            view.terrace(19, -16, -6, 5);
            view.terrace(23, -5, 5, 7);
            view.terrace(21, 6, 16, 6);
            view.terrace(26, 7, 16, 9);
            view.chimney(25, 12, 11);
            view.bellTower();
        }
    }

    private final ServerLevel level;
    private final BlockPos center;
    private final int side;

    private SlagBridgeVista(ServerLevel level, BlockPos center, int side) {
        this.level = level;
        this.center = center;
        this.side = side;
    }

    private void openRavine() {
        for (int z = -16; z <= 16; z++) {
            for (int x = 9; x <= 17; x++) {
                set(x, -1, z, Blocks.AIR);
                set(x, 0, z, Blocks.AIR);
                set(x, SlagBridge.FLOOR_Y, z, Blocks.BLACKSTONE);
            }
            for (int y = 1; y <= 8; y++) set(17, y, z, Blocks.AIR);
            set(11, SlagBridge.FLOOR_Y, z, Math.floorMod(z, 5) == 0 ? Blocks.SHROOMLIGHT : Blocks.MAGMA_BLOCK);
        }
    }

    private void aqueduct() {
        for (int z = -16; z <= 16; z++) {
            int rib = Math.abs(Math.floorMod(z + 4, 8) - 4);
            for (int x = 14; x <= 15; x++) {
                set(x, 0, z, x == 14 ? COPPER : MASONRY);
                for (int y = SlagBridge.FLOOR_Y; y < 0; y++) {
                    if (rib <= 1 || (y >= -2 && rib <= y + 4)) {
                        set(x, y, z, rib <= 1 && y < -1 ? PIER : MASONRY);
                    }
                }
            }
            if (rib == 3) set(14, 1, z, Blocks.SOUL_LANTERN);
        }
    }

    private void terrace(int front, int from, int to, int roof) {
        for (int z = from; z <= to; z++) {
            boolean edge = z == from || z == to;
            for (int x = front; x <= front + 3; x++) {
                for (int y = SlagBridge.FLOOR_Y; y < roof; y++) {
                    if (edge || y == -1 || x == front || x == front + 3) {
                        set(x, y, z, edge ? PIER : y == -1 ? Blocks.POLISHED_BLACKSTONE : MASONRY);
                    }
                }
                set(x, roof, z, x == front ? PATINA : MASONRY);
            }
            set(front + 2, roof + 1, z, COPPER);
            if (!edge && Math.floorMod(z - from, 3) == 2) {
                window(front, 2, z);
                window(front, 3, z);
            }
        }
    }

    private void window(int front, int y, int z) {
        set(front, y, z, Blocks.ORANGE_STAINED_GLASS);
        set(front + 1, y, z, Blocks.SHROOMLIGHT);
    }

    private void chimney(int x, int z, int top) {
        for (int y = -1; y <= top; y++) {
            Block block = y == top || y == top - 3 ? COPPER : Blocks.CRACKED_DEEPSLATE_BRICKS;
            set(x, y, z, block);
            set(x + 1, y, z, block);
        }
        set(x, top + 1, z, Blocks.CAMPFIRE);
    }

    private void bellTower() {
        int front = EDGE_X - 4;
        for (int x = front; x <= EDGE_X; x++) {
            for (int z = -3; z <= 3; z++) {
                for (int y = SlagBridge.FLOOR_Y; y <= 12; y++) {
                    boolean corner = Math.abs(z) == 3 && (x == front || x == EDGE_X);
                    if (corner) set(x, y, z, PIER);
                    else if (y == 8 || y == 12) set(x, y, z, MASONRY);
                    else if (y < 8 && (x == front || x == EDGE_X || Math.abs(z) == 3)) set(x, y, z, MASONRY);
                }
                set(x, 13, z, PATINA);
                if (Math.abs(z) <= 1 || (Math.abs(z) == 2 && x > front && x < EDGE_X)) {
                    set(x, 14, z, COPPER);
                }
            }
        }
        set(front + 2, 11, 0, Blocks.CHAIN);
        level.setBlock(center.offset(front + 2, 10, 0), Blocks.BELL.defaultBlockState()
                .setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING), ArenaBuilder.FLAGS);
        set(front + 2, TOP_Y, 0, Blocks.LIGHTNING_ROD);
        set(front + 2, 10, 2, Blocks.SOUL_LANTERN);
        set(front + 2, 10, -2, Blocks.SOUL_LANTERN);
    }

    private void set(int x, int y, int z, Block block) {
        level.setBlock(center.offset(side * x, y, z), block.defaultBlockState(), ArenaBuilder.FLAGS);
    }
}
