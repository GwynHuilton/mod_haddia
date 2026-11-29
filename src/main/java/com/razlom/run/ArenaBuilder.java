package com.razlom.run;

import com.razlom.block.DecorAnchorBlock;
import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Строит комнату по раскладке. center — блок пола в центре комнаты. */
public final class ArenaBuilder {
    public static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** Весь объём комнаты вместе со стенами (для очистки). */
    public static AABB fullBox(BlockPos center, RoomLayout l) {
        int h = l.half() + 1;
        int top = Math.max(l.wallHeight(), l.pillarHeight()) + 2; // фонари на стенах и колоннах
        for (RoomExtra.Decor d : l.extra().decor()) { // модели могут выходить за стены и выше них
            com.razlom.world.DecorModel dm = com.razlom.world.DecorModel.get(d.model());
            h = Math.max(h, (int) Math.ceil(Math.max(Math.abs(d.pos()[0]), Math.abs(d.pos()[1])) + dm.reach()));
            top = Math.max(top, (int) Math.ceil(dm.max[1]) + 2);
        }
        boolean bridge = SlagBridge.matches(l);
        int bottom = bridge ? SlagBridge.FLOOR_Y : -1;
        int width = bridge ? Math.max(h, SlagBridgeVista.EDGE_X) : h;
        if (bridge) top = Math.max(top, SlagBridgeVista.TOP_Y + 1);
        return new AABB(center.getX() - width, center.getY() + bottom, center.getZ() - h,
                center.getX() + width + 1, center.getY() + top, center.getZ() + h + 1);
    }

    /** Внутренний объём, где можно стоять. */
    public static AABB innerBox(BlockPos center, RoomLayout l) {
        int h = l.half();
        return new AABB(center.getX() - h, center.getY() + 1, center.getZ() - h,
                center.getX() + h + 1, center.getY() + l.wallHeight() + 1, center.getZ() + h + 1);
    }

    public static Vec3 standPos(BlockPos center, int dx, int dz) {
        return new Vec3(center.getX() + dx + 0.5, center.getY() + 1, center.getZ() + dz + 0.5);
    }

    public static void build(ServerLevel level, BlockPos center, RoomLayout l) {
        int h = l.half();
        boolean pressCrypt = PressCrypt.matches(l);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState floor = l.floor().defaultBlockState();
        BlockState accent = l.floorAccent().defaultBlockState();
        BlockState light = l.light().defaultBlockState();
        BlockState wall = l.wall().defaultBlockState();
        BlockState pillar = l.pillar().defaultBlockState();
        for (int dx = -h - 1; dx <= h + 1; dx++) {
            for (int dz = -h - 1; dz <= h + 1; dz++) {
                boolean border = Math.abs(dx) == h + 1 || Math.abs(dz) == h + 1;
                m.set(center.getX() + dx, center.getY() - 1, center.getZ() + dz);
                level.setBlock(m, Blocks.BLACKSTONE.defaultBlockState(), FLAGS);
                m.setY(center.getY());
                if (border) {
                    level.setBlock(m, wall, FLAGS);
                    for (int y = 1; y <= l.wallHeight(); y++) {
                        m.setY(center.getY() + y);
                        level.setBlock(m, wall, FLAGS);
                    }
                    if ((dx + dz) % 4 == 0 && !(Math.abs(dx) == h + 1 && Math.abs(dz) == h + 1)) {
                        m.setY(center.getY() + l.wallHeight() + 1);
                        level.setBlock(m, Blocks.SOUL_LANTERN.defaultBlockState(), FLAGS);
                    }
                } else {
                    BlockState s;
                    if (!pressCrypt && dx % 5 == 0 && dz % 5 == 0) s = light;
                    else if (Math.abs(dx) == h || Math.abs(dz) == h || (dx * dx + dz * dz) % 7 == 3) s = accent;
                    else s = floor;
                    level.setBlock(m, s, FLAGS);
                    for (int y = 1; y <= l.wallHeight(); y++) {
                        m.setY(center.getY() + y);
                        if (!level.getBlockState(m).isAir()) level.setBlock(m, Blocks.AIR.defaultBlockState(), FLAGS);
                    }
                }
            }
        }
        for (int[] p : l.pillars()) {
            m.set(center.getX() + p[0], center.getY(), center.getZ() + p[1]);
            level.setBlock(m, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), FLAGS);
            for (int y = 1; y <= l.pillarHeight(); y++) {
                m.setY(center.getY() + y);
                level.setBlock(m, pillar, FLAGS);
            }
            m.setY(center.getY() + l.pillarHeight() + 1);
            level.setBlock(m, Blocks.SOUL_LANTERN.defaultBlockState(), FLAGS);
        }
        if ("foundry".equals(l.extra().theme())) dressFoundry(level, center, l);
        if ("foundry_hall".equals(l.extra().theme())) dressFoundryHall(level, center, l);
        if (SlagBridge.matches(l)) SlagBridge.build(level, center);
        if ("necropolis".equals(l.extra().theme()) || Columbarium.matches(l) || SlagBridge.matches(l) || pressCrypt) {
            dressNecropolisDoors(level, center, l);
            dressSideArches(level, center, l);
        }
        if (Columbarium.matches(l)) Columbarium.dress(level, center, l);
        if (pressCrypt) dressPressCrypt(level, center, h);
        for (RoomExtra.FloorMark mark : l.extra().floorMarks()) {
            var area = mark.area();
            for (int x = area.minX(); x <= area.maxX(); x++) for (int z = area.minZ(); z <= area.maxZ(); z++) {
                level.setBlock(center.offset(x, 0, z), mark.block().defaultBlockState(), FLAGS);
            }
        }
        placeWalls(level, center, l);
        placeHazards(level, center, l);
        placeDecor(level, center, l);
    }

    private static void placeWalls(ServerLevel level, BlockPos c, RoomLayout l) {
        for (RoomExtra.Wall wall : l.extra().walls()) {
            var area = wall.area();
            for (int x = area.minX(); x <= area.maxX(); x++) for (int z = area.minZ(); z <= area.maxZ(); z++) {
                boolean end = area.minX() == area.maxX() ? z == area.minZ() || z == area.maxZ()
                        : x == area.minX() || x == area.maxX();
                for (int y = 1; y <= wall.height(); y++) {
                    Block block = wall.block();
                    if (wall.rack() && y == 2) block = end ? Blocks.POLISHED_BASALT : Blocks.DECORATED_POT;
                    if (wall.rack() && y == wall.height()) block = end ? Blocks.SOUL_LANTERN : Blocks.WAXED_OXIDIZED_CUT_COPPER;
                    level.setBlock(c.offset(x, y, z), block.defaultBlockState(), FLAGS);
                }
            }
        }
    }

    /** Первая арена: закрытая дверь из чернита с медным навершием, после боя — пелена. */
    static void dressNecropolisDoors(ServerLevel level, BlockPos c, RoomLayout l) {
        for (int[] d : l.extra().doors()) {
            boolean alongX = Math.abs(d[1]) >= Math.abs(d[0]);
            int sx = alongX ? 0 : Integer.signum(d[0]);
            int sz = alongX ? Integer.signum(d[1]) : 0;
            for (int depth = 0; depth <= 1; depth++) for (int w = -2; w <= 2; w++) for (int y = 1; y <= 5; y++) {
                BlockPos p = c.offset(d[0] + (alongX ? w : 0) + sx * depth, y,
                        d[1] + (alongX ? 0 : w) + sz * depth);
                var state = Math.abs(w) <= 1 && y <= 3 ? closedBars(alongX)
                        : y >= 4 ? Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState()
                        : Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState();
                level.setBlock(p, state, FLAGS);
            }
            for (int w : new int[]{-2, 2}) {
                BlockPos p = c.offset(d[0] + (alongX ? w : 0), 6, d[1] + (alongX ? 0 : w));
                level.setBlock(p, Blocks.SOUL_LANTERN.defaultBlockState(), FLAGS);
            }
        }
    }

    /** FLAGS пропускает обновление формы соседями, поэтому соединения решётки задаём явно. */
    private static BlockState closedBars(boolean alongX) {
        return Blocks.IRON_BARS.defaultBlockState()
                .setValue(BlockStateProperties.EAST, alongX).setValue(BlockStateProperties.WEST, alongX)
                .setValue(BlockStateProperties.NORTH, !alongX).setValue(BlockStateProperties.SOUTH, !alongX);
    }

    /** Открывает модель ворот и очищает проход на одном уровне с полом. */
    public static void openDoor(ServerLevel level, BlockPos c, RoomLayout l, int[] d) {
        boolean alongX = Math.abs(d[1]) >= Math.abs(d[0]);
        int sx = alongX ? 0 : Integer.signum(d[0]), sz = alongX ? Integer.signum(d[1]) : 0;
        if (SlagBridge.matches(l) || PressCrypt.matches(l)) {
            level.setBlock(c.offset(d[0], 5, d[1]), Blocks.SEA_LANTERN.defaultBlockState(), FLAGS);
        }
        for (int depth = -3; depth <= 1; depth++) for (int w = -1; w <= 1; w++) {
            BlockPos floor = c.offset(d[0] + (alongX ? w : 0) + sx * depth, 0,
                    d[1] + (alongX ? 0 : w) + sz * depth);
            level.setBlock(floor, l.floor().defaultBlockState(), FLAGS);
            for (int y = 1; y <= 3; y++) {
                BlockPos b = floor.above(y);
                BlockState state = level.getBlockState(b);
                if (state.is(ModRegistry.DECOR_ANCHOR.get())) {
                    if ("gate".equals(DecorAnchorBlock.model(state).id)) {
                        level.setBlock(b, state.setValue(DecorAnchorBlock.OPEN, true), FLAGS);
                    }
                    continue;
                }
                level.setBlock(b, depth >= 0 ? ModRegistry.RIFT_PORTAL.get().defaultBlockState()
                        : Blocks.AIR.defaultBlockState(), FLAGS);
            }
        }
    }

    /**
     * Литейный двор (theme "foundry") по концепту владельца: каркас из ванильных блоков.
     * Пол: кайма, бирюзовые световые полосы вдоль боковых стен, кольцо-медальон, решётки-стоки.
     * Стены север/запад/восток: цоколь, пилястры через 4, медный карниз, зубцы. Юг: низкий парапет
     * с барьером и два фонарных столба у входа. Четыре тумбы 2×2. Всё внутри fullBox.
     */
    static void dressFoundry(ServerLevel level, BlockPos c, RoomLayout l) {
        int h = l.half(), o = h + 1, wh = l.wallHeight();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState tuff = Blocks.TUFF_BRICKS.defaultBlockState();
        BlockState ring = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        BlockState grate = Blocks.WAXED_OXIDIZED_COPPER_GRATE.defaultBlockState();
        BlockState glow = Blocks.VERDANT_FROGLIGHT.defaultBlockState();
        BlockState barrier = Blocks.BARRIER.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        // пол
        for (int dx = -h; dx <= h; dx++) {
            for (int dz = -h; dz <= h; dz++) {
                m.set(c.getX() + dx, c.getY(), c.getZ() + dz);
                double r = Math.sqrt(dx * dx + dz * dz);
                boolean side = Math.abs(dx) == h, end = Math.abs(dz) == h;
                if (side && !end) {
                    level.setBlock(m, grate, FLAGS);
                    level.setBlock(m.below(), glow, FLAGS);
                } else if (side || end) level.setBlock(m, tuff, FLAGS);
                else if (dx % 6 == 0 && dz % 6 == 0) {
                    level.setBlock(m, grate, FLAGS);
                    level.setBlock(m.below(), glow, FLAGS);
                } else if (Math.abs(r - 7) < 0.5 || Math.abs(r - 1.5) < 0.5) level.setBlock(m, ring, FLAGS);
                else level.setBlock(m, l.floor().defaultBlockState(), FLAGS);
            }
        }
        // стены: север, запад, восток
        for (int i = -o; i <= o; i++) {
            wallColumn(level, m, c.getX() + i, c.getY(), c.getZ() - o, i, wh);
            if (Math.abs(i) < o) {
                wallColumn(level, m, c.getX() - o, c.getY(), c.getZ() + i, i, wh);
                wallColumn(level, m, c.getX() + o, c.getY(), c.getZ() + i, i, wh);
            }
            // юг: парапет высотой 1, барьер до 4, выше открыто
            m.set(c.getX() + i, c.getY() + 1, c.getZ() + o);
            level.setBlock(m, Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState(), FLAGS);
            for (int y = 2; y <= wh + 1; y++) {
                m.setY(c.getY() + y);
                level.setBlock(m, y <= 4 ? barrier : air, FLAGS);
            }
        }
        dressSideArches(level, c, l);
        // фонарные столбы у входа
        for (int x : new int[]{-4, 4}) {
            for (int y = 1; y <= 2; y++) {
                m.set(c.getX() + x, c.getY() + y, c.getZ() + h - 1);
                level.setBlock(m, Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState(), FLAGS);
            }
            m.setY(c.getY() + 3);
            level.setBlock(m, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), FLAGS);
            m.setY(c.getY() + 4);
            level.setBlock(m, Blocks.SOUL_LANTERN.defaultBlockState(), FLAGS);
        }
        // тумбы 1×1 высотой 2 с резной крышкой — не закрывают обзор стен
        for (int[] p : new int[][]{{-5, -4}, {5, -4}, {-5, 4}, {5, 4}}) {
            m.set(c.getX() + p[0], c.getY() + 1, c.getZ() + p[1]);
            level.setBlock(m, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), FLAGS);
            m.setY(c.getY() + 2);
            level.setBlock(m, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), FLAGS);
        }
        // мягкий заполняющий свет: невидимые источники 9 сеткой над полом — пол и модели читаются
        BlockState fill = Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 9);
        for (int dx = -h + 2; dx <= h - 2; dx += 5) for (int dz = -h + 2; dz <= h - 2; dz += 5) {
            m.set(c.getX() + dx, c.getY() + 4, c.getZ() + dz);
            if (level.getBlockState(m).isAir()) level.setBlock(m, fill, FLAGS);
        }
        // знамёна по бокам ворот
        for (int x : new int[]{-9, 9}) {
            m.set(c.getX() + x, c.getY() + 5, c.getZ() - h);
            level.setBlock(m, Blocks.RED_WALL_BANNER.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), FLAGS);
        }
    }

    /**
     * Литейная (theme "foundry_hall"), набросок по концепту: северный фасад с медной маской-рельефом
     * и двумя арками-выходами (решётки до зачистки), знамёна, сетка медных стоков с жаром снизу,
     * боковые балюстрады с бирюзовыми фонарями, южный парапет. Всё внутри fullBox.
     */
    static void dressFoundryHall(ServerLevel level, BlockPos c, RoomLayout l) {
        int h = l.half(), o = h + 1, wh = l.wallHeight();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState barrier = Blocks.BARRIER.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockState grate = Blocks.WAXED_COPPER_GRATE.defaultBlockState();
        BlockState post = Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState();
        BlockState rail = Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState();
        // Пекло: тот же каркас, но раскалённый — магмовые жилы в полу, огненные фонари, чёрные знамёна
        boolean inferno = "inferno".equals(l.extra().type());
        boolean sideDrains = l.extra().sideDrains();
        BlockState sideGrate = Blocks.WAXED_OXIDIZED_COPPER_GRATE.defaultBlockState();
        BlockState drainLight = Blocks.SEA_LANTERN.defaultBlockState();
        // Боковые стоки вровень с полом оставляют центр свободным для боя.
        for (int dx = -h; dx <= h; dx++) for (int dz = -h; dz <= h; dz++) {
            m.set(c.getX() + dx, c.getY(), c.getZ() + dz);
            if (Math.abs(dx) == h || Math.abs(dz) == h) level.setBlock(m, Blocks.TUFF_BRICKS.defaultBlockState(), FLAGS);
            else if (sideDrains && Math.abs(dx) == h - 3 && Math.abs(dz) <= h - 3) {
                level.setBlock(m, sideGrate, FLAGS);
                level.setBlock(m.below(), drainLight, FLAGS);
            } else if (!sideDrains && dx % 4 == 0 && Math.abs(dx) <= 8 && Math.floorMod(dz + 7, 4) == 0 && dz >= -7 && dz <= 5) {
                level.setBlock(m, grate, FLAGS);
                level.setBlock(m.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), FLAGS);
            } else if (inferno && Math.floorMod(dx * 31 + dz * 17, 23) == 0) level.setBlock(m, Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState(), FLAGS);
            else level.setBlock(m, l.floor().defaultBlockState(), FLAGS);
        }
        // север: фасад, фриз из резного туфа, медный карниз
        for (int i = -o; i <= o; i++) {
            wallColumn(level, m, c.getX() + i, c.getY(), c.getZ() - o, i, wh);
            m.set(c.getX() + i, c.getY() + wh - 2, c.getZ() - o);
            level.setBlock(m, Blocks.CHISELED_TUFF_BRICKS.defaultBlockState(), FLAGS);
        }
        // арки выходов: рамка-портал на шаг перед стеной, решётки в проёме (портал — после зачистки)
        for (int[] d : l.extra().doors()) {
            int x0 = c.getX() + d[0], z = c.getZ() + d[1];
            for (int w = -2; w <= 2; w++) for (int y = 1; y <= 5; y++) {
                m.set(x0 + w, c.getY() + y, z);
                boolean opening = Math.abs(w) <= 1 && y <= 3;
                boolean frame = Math.abs(w) == 2 || y == 4 || (y == 5 && Math.abs(w) <= 1);
                if (opening) level.setBlock(m, closedBars(true), FLAGS);
                else if (frame) level.setBlock(m, y == 5 ? Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState()
                        : y == 4 ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState() : post, FLAGS);
            }
            // бирюзовый отсвет в проёме
            m.set(x0, c.getY() + 2, z + Integer.signum(d[1]));
            level.setBlock(m, (inferno ? Blocks.SHROOMLIGHT : Blocks.SEA_LANTERN).defaultBlockState(), FLAGS);
            // знамя снаружи арки
            int bx = x0 + Integer.signum(d[0]) * 3;
            m.set(bx, c.getY() + 5, z);
            level.setBlock(m, (inferno ? Blocks.BLACK_WALL_BANNER : Blocks.RED_WALL_BANNER).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), FLAGS);
        }
        dressSideArches(level, c, l);
        // медный рельеф маски между северными выходами
        String[] face = {
                ".CCC.",
                "CCCCC",
                "CDCDC",
                "CCCCC",
                "CDDDC",
                ".CCC."};
        for (int r = 0; r < face.length; r++) for (int k = 0; k < 5; k++) {
            char ch = face[r].charAt(k);
            if (ch == '.') continue;
            m.set(c.getX() - 2 + k, c.getY() + 8 - r, c.getZ() - h);
            level.setBlock(m, ch == 'D' ? Blocks.POLISHED_BLACKSTONE.defaultBlockState()
                    : (r + k) % 3 == 0 ? Blocks.WAXED_WEATHERED_COPPER.defaultBlockState() : Blocks.WAXED_OXIDIZED_COPPER.defaultBlockState(), FLAGS);
        }
        // бока: балюстрада, столбы с бирюзовыми фонарями через 4, выше барьера открыто
        for (int i = -h; i <= h; i++) for (int s = -1; s <= 1; s += 2) {
            int x = c.getX() + s * o, z = c.getZ() + i;
            boolean isPost = Math.floorMod(i, 4) == 0;
            for (int y = 1; y <= wh + 1; y++) {
                m.set(x, c.getY() + y, z);
                BlockState st = y == 1 ? (isPost ? post : rail) : y == 2 && isPost ? post : y == 3 && isPost ? (inferno ? Blocks.LANTERN : Blocks.SOUL_LANTERN).defaultBlockState()
                        : y <= 4 ? barrier : air;
                level.setBlock(m, st, FLAGS);
            }
        }
        // юг: парапет, в середине проход с барьером (сверху — лестница вниз, набросок ступенями)
        for (int i = -o; i <= o; i++) {
            m.set(c.getX() + i, c.getY() + 1, c.getZ() + o);
            level.setBlock(m, Math.abs(i) <= 2 ? Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState() : rail, FLAGS);
            for (int y = 2; y <= wh + 1; y++) {
                m.setY(c.getY() + y);
                level.setBlock(m, y <= 4 ? barrier : air, FLAGS);
            }
        }
        BlockState fill = Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 9);
        for (int dx = -h + 2; dx <= h - 2; dx += 5) for (int dz = -h + 2; dz <= h - 2; dz += 5) {
            m.set(c.getX() + dx, c.getY() + 5, c.getZ() + dz);
            if (level.getBlockState(m).isAir()) level.setBlock(m, fill, FLAGS);
        }
    }

    /** Боковые арки обозначают точки появления, сохраняя наружное ограждение. */
    private static void dressSideArches(ServerLevel level, BlockPos c, RoomLayout l) {
        int height = Math.min(5, l.wallHeight() + 1);
        for (int[] a : l.extra().arches()) {
            if (Math.abs(a[0]) != l.half() || Math.abs(a[1]) > l.half() - 2) continue;
            for (int w = -2; w <= 2; w++) for (int y = 1; y <= height; y++) {
                boolean side = Math.abs(w) == 2;
                if (!side && y < 4) continue;
                if (y == 5 && side) {
                    level.setBlock(c.offset(a[0], y, a[1] + w), Blocks.SOUL_LANTERN.defaultBlockState(), FLAGS);
                } else {
                    level.setBlock(c.offset(a[0], y, a[1] + w),
                            y >= 4 ? Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState() : Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), FLAGS);
                }
            }
        }
    }

    private static void dressPressCrypt(ServerLevel level, BlockPos center, int half) {
        int edge = half + 1;
        for (int x = -edge; x <= edge; x++) {
            for (int z = -edge; z <= edge; z++) {
                int height = 7 - Math.abs(x) / 5;
                var block = z % 7 == 0 ? Blocks.POLISHED_BASALT : Blocks.DEEPSLATE_BRICKS;
                level.setBlock(center.offset(x, height, z), block.defaultBlockState(), FLAGS);
            }
        }
        for (int z : new int[]{-7, 0, 7}) {
            for (int x = -half; x <= half; x++) {
                var block = Math.floorMod(x, 5) == 0 ? Blocks.WAXED_WEATHERED_CUT_COPPER : Blocks.POLISHED_BASALT;
                level.setBlock(center.offset(x, 5, z), block.defaultBlockState(), FLAGS);
            }
            for (int x : new int[]{-7, -2, 2, 7}) {
                level.setBlock(center.offset(x, 4, z), Blocks.SOUL_LANTERN.defaultBlockState()
                        .setValue(BlockStateProperties.HANGING, true), FLAGS);
            }
        }
        for (int side : new int[]{-1, 1}) {
            Direction inward = side < 0 ? Direction.EAST : Direction.WEST;
            int wallX = side * half;
            for (int z : new int[]{-10, -4, 4, 10}) {
                var light = center.offset(side * 2, -1, z);
                level.setBlock(light, Blocks.SEA_LANTERN.defaultBlockState(), FLAGS);
                level.setBlock(light.above(), Blocks.WAXED_OXIDIZED_COPPER_GRATE.defaultBlockState(), FLAGS);
            }
            for (int z : new int[]{-9, -5, -1, 3, 7, 11}) {
                var anchor = center.offset(wallX, 2, z);
                level.setBlock(anchor.relative(inward.getOpposite()), Blocks.CHISELED_DEEPSLATE.defaultBlockState(), FLAGS);
                placeModel(level, anchor, side > 0 && z == -5 ? "press_mask_cracked" : "press_mask", inward);
                placeModel(level, anchor.above(2), "press_mask", inward);
                if (z == -9 || z == 3 || z == 11) {
                    var sconce = anchor.above().relative(inward);
                    level.setBlock(sconce.above(), Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState(), FLAGS);
                    level.setBlock(sconce, Blocks.LANTERN.defaultBlockState()
                            .setValue(BlockStateProperties.HANGING, true), FLAGS);
                }
            }
        }
    }

    /** Опасности-блоки: урна — расписной горшок на магме (светящаяся трещина), паровая решётка — медный сток над магмой. */
    static void placeHazards(ServerLevel level, BlockPos c, RoomLayout l) {
        for (RoomExtra.Hazard hazard : l.extra().hazards()) {
            Hazards.LaneKind lane = Hazards.LaneKind.forType(hazard.type());
            if (lane == null) continue;
            var shape = lane.shape(c, hazard);
            int h = l.half();
            for (int dx = -h + 1; dx < h; dx++) for (int dz = -h + 1; dz < h; dz++) {
                Vec3 point = standPos(c, dx, dz);
                if (shape.contains(point.x, point.y, point.z)) {
                    level.setBlock(c.offset(dx, 0, dz), lane.marker.defaultBlockState(), FLAGS);
                }
            }
        }
        for (RoomExtra.Hazard hz : l.extra().hazards()) {
            BlockPos p = c.offset(hz.pos()[0], 0, hz.pos()[1]);
            switch (hz.type()) {
                case "conduit", "valve", "relay", "casting_mold" -> {
                    ArenaDevice.place(level, p, hz.type());
                    if ("relay".equals(hz.type())) continue;
                    Direction facing = Direction.byName(hz.dir());
                    if ("casting_mold".equals(hz.type())) {
                        placeModel(level, ArenaDevice.moldAnchor(p.above()), "casting_mold", facing);
                    }
                    for (int step = 1; step <= 2; step++) {
                        BlockPos mark = p.relative(facing, step);
                        if (level.getBlockState(mark).is(l.floor()))
                            level.setBlock(mark, Blocks.CHISELED_TUFF_BRICKS.defaultBlockState(), FLAGS);
                    }
                }
                case PressCrypt.PRESS -> {
                    Direction direction = Direction.byName(hz.dir());
                    var column = p.relative(direction).above(4);
                    level.setBlock(column, Blocks.PISTON.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.DOWN), FLAGS);
                    var pedal = PressCrypt.pedal(p, direction);
                    level.setBlock(pedal.below(), Blocks.WAXED_CHISELED_COPPER.defaultBlockState(), FLAGS);
                    level.setBlock(pedal, Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState(), FLAGS);
                }
                case "pillar" -> CollapsingSupport.place(level, p.above());
                case "bell" -> placeModel(level, p.above(4), "ossuary_bell", Direction.byName(hz.dir()));
                case "urn" -> {
                    level.setBlock(p, Blocks.MAGMA_BLOCK.defaultBlockState(), FLAGS);
                    level.setBlock(p.above(), Blocks.DECORATED_POT.defaultBlockState(), FLAGS);
                }
                case "steam" -> {
                    level.setBlock(p, Blocks.WAXED_EXPOSED_COPPER_GRATE.defaultBlockState(), FLAGS);
                    level.setBlock(p.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), FLAGS);
                }
                default -> {}
            }
        }
    }

    /** Столб стены: цоколь, кладка или пилястра (через 4), медный карниз, зубец через один. */
    private static void wallColumn(ServerLevel level, BlockPos.MutableBlockPos m, int x, int y0, int z, int i, int wh) {
        boolean pilaster = Math.floorMod(i, 4) == 0;
        for (int y = 1; y <= wh + 1; y++) {
            m.set(x, y0 + y, z);
            BlockState s;
            if (y == 1) s = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
            else if (y < wh - 1) s = pilaster ? Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState()
                    : (Math.floorMod(i * 7 + y * 3, 5) == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState();
            else if (y == wh - 1) s = Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
            else if (y == wh) s = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            else s = Math.floorMod(i, 2) == 0 ? Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState() : Blocks.AIR.defaultBlockState();
            level.setBlock(m, s, FLAGS);
        }
    }

    /** Якоря моделей декора + барьеры по их клеткам (только в пустоте: стены и пол не трогаем). */
    static void placeDecor(ServerLevel level, BlockPos c, RoomLayout l) {
        for (RoomExtra.Decor decor : l.extra().decor()) {
            placeModel(level, c.offset(decor.pos()[0], 1, decor.pos()[1]),
                    decor.model(), Direction.byName(decor.facing()));
        }
    }

    static void placeModel(ServerLevel level, BlockPos anchor, String id, Direction facing) {
        var model = com.razlom.world.DecorModel.get(id);
        level.setBlock(anchor, ModRegistry.DECOR_ANCHOR.get().defaultBlockState()
                .setValue(DecorAnchorBlock.MODEL, com.razlom.world.DecorModel.IDS.indexOf(id))
                .setValue(DecorAnchorBlock.FACING, facing), FLAGS);
        int quarter = DecorAnchorBlock.quarter(facing);
        for (int[] cell : model.cells) {
            if (cell[0] == 0 && cell[1] == 0 && cell[2] == 0) continue;
            int[] rotated = com.razlom.world.DecorModel.rotate(cell[0], cell[2], quarter);
            BlockPos pos = anchor.offset(rotated[0], cell[1], rotated[1]);
            if (level.isEmptyBlock(pos)) level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), FLAGS);
        }
    }

    private ArenaBuilder() {}
}
