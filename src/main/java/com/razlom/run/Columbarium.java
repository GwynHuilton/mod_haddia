package com.razlom.run;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

final class Columbarium {
    private Columbarium() {}

    static boolean matches(RoomLayout layout) {
        return "razlom:columbarium".equals(layout.id()) && layout.size() == 33 && layout.wallHeight() >= 8;
    }

    static BlockPos secretWall(BlockPos center) {
        return center.offset(13, 1, -10);
    }

    static AABB secretFace(BlockPos wall) {
        return new AABB(wall).inflate(1, 0, 0).expandTowards(0, 1, 0);
    }

    static void dress(ServerLevel level, BlockPos c, RoomLayout layout) {
        for (RoomExtra.FloorArea area : layout.extra().memorySectors()) {
            for (int x = area.minX(); x <= area.maxX(); x++) for (int z = area.minZ(); z <= area.maxZ(); z++) {
                boolean edge = x == area.minX() || x == area.maxX() || z == area.minZ() || z == area.maxZ();
                place(level, c, x, 0, z, edge ? Blocks.WAXED_OXIDIZED_CUT_COPPER : Blocks.POLISHED_DEEPSLATE);
            }
            place(level, c, 0, 0, area.minZ(), Blocks.SEA_LANTERN);
        }

        // Алтарь стирания. Плиты отделяют его от проходов к северным воротам.
        for (int x = -2; x <= 2; x++) for (int z = -14; z <= -12; z++) {
            place(level, c, x, 1, z, Blocks.POLISHED_DEEPSLATE_SLAB);
        }
        place(level, c, 0, 1, -13, Blocks.CHISELED_POLISHED_BLACKSTONE);
        ArenaBuilder.placeModel(level, c.offset(0, 2, -13), "erasure_altar", Direction.SOUTH);
        for (RoomExtra.Wall wall : layout.extra().walls()) {
            if (!wall.rack() || wall.area().minX() != wall.area().maxX()) continue;
            int x = wall.area().minX();
            int z = (wall.area().minZ() + wall.area().maxZ()) / 2;
            Direction facing = x < 0 ? Direction.EAST : Direction.WEST;
            BlockPos plaque = c.offset(x + facing.getStepX(), 2, z);
            ArenaBuilder.placeModel(level, plaque, z < 0 ? "archive_erased" : "archive_plaque", facing);
        }
        for (int side : new int[]{-1, 1}) {
            place(level, c, side * 2, 1, -13, Blocks.CHISELED_DEEPSLATE);
            place(level, c, side * 2, 2, -13, Blocks.SOUL_LANTERN);
            for (int z : new int[]{-12, -4, 4, 12}) {
                for (int y = 2; y <= 6; y++) {
                    place(level, c, side * 17, y, z, y == 6 ? Blocks.WAXED_OXIDIZED_CUT_COPPER : Blocks.POLISHED_BASALT);
                }
                level.setBlock(c.offset(side * 16, 5, z),
                        Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true), ArenaBuilder.FLAGS);
                place(level, c, side * 16, 6, z, Blocks.CHISELED_DEEPSLATE);
            }
        }

        // За треснувшей кладкой стоит пустая урна Безымянного мастера.
        BlockPos wall = secretWall(c);
        for (int x = -2; x <= 2; x++) for (int z = -5; z <= 0; z++) {
            for (int y = 0; y <= 3; y++) {
                if (y == 3 || z == -5 || Math.abs(x) == 2 || z == 0) {
                    place(level, wall, x, y, z, z == 0 && Math.abs(x) < 2 && y < 2
                            ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.DEEPSLATE_BRICKS);
                }
            }
        }
        place(level, wall, 0, 0, -3, Blocks.WAXED_OXIDIZED_CUT_COPPER);
        place(level, wall, 0, 1, -3, Blocks.DECORATED_POT);
        place(level, wall, 0, 3, -3, Blocks.SEA_LANTERN);
    }

    private static void place(ServerLevel level, BlockPos center, int x, int y, int z, Block block) {
        level.setBlock(center.offset(x, y, z), block.defaultBlockState(), ArenaBuilder.FLAGS);
    }
}
