package com.razlom.run;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/** Стирает блоки комнаты частями за несколько тиков. Чанки держатся загруженными, пока работа не закончена. */
public final class BlockClearJob {
    public final int slot;
    private final ServerLevel level;
    private final int x0, y0, z0, x1, y1, z1;
    private int x, y, z;
    private boolean done;
    private final List<ChunkPos> chunks = new ArrayList<>();

    public BlockClearJob(ServerLevel level, int slot, AABB box) {
        this.level = level;
        this.slot = slot;
        this.x0 = (int) Math.floor(box.minX); this.y0 = (int) Math.floor(box.minY); this.z0 = (int) Math.floor(box.minZ);
        this.x1 = (int) Math.ceil(box.maxX) - 1; this.y1 = (int) Math.ceil(box.maxY) - 1; this.z1 = (int) Math.ceil(box.maxZ) - 1;
        this.x = x0; this.y = y1; this.z = z0;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) chunks.add(new ChunkPos(cx, cz));
        for (ChunkPos c : chunks) level.setChunkForced(c.x, c.z, true);
    }

    public static List<ChunkPos> chunksOf(AABB box) {
        List<ChunkPos> list = new ArrayList<>();
        int x0 = (int) Math.floor(box.minX), z0 = (int) Math.floor(box.minZ);
        int x1 = (int) Math.ceil(box.maxX) - 1, z1 = (int) Math.ceil(box.maxZ) - 1;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) list.add(new ChunkPos(cx, cz));
        return list;
    }

    /** @return true, когда всё стёрто и чанки отпущены. */
    public boolean tick(int budget) {
        if (done) return true;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // сверху вниз: фонари и колонны уходят раньше опор
        while (budget-- > 0) {
            m.set(x, y, z);
            if (!level.getBlockState(m).isAir()) level.setBlock(m, Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
            if (++x > x1) {
                x = x0;
                if (++z > z1) {
                    z = z0;
                    if (--y < y0) {
                        done = true;
                        break;
                    }
                }
            }
        }
        if (done) {
            for (ChunkPos c : chunks) level.setChunkForced(c.x, c.z, false);
        }
        return done;
    }

    /** Выполнить целиком (для тестов и остановки сервера). */
    public void finishNow() {
        while (!tick(1 << 20)) { /* */ }
    }

    public boolean isDone() {
        return done;
    }
}
