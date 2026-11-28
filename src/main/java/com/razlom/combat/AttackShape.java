package com.razlom.combat;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Одна фигура и для телеграфа, и для урона. Сервер проверяет попадание через {@link #hits(AABB)},
 * клиент рисует частицы по {@link #telegraphPoints(double)} той же фигуры (она приходит по сети целиком).
 * Высота фигуры — полоса от y-1 до y+{@link #HEIGHT} над уровнем пола.
 */
public sealed interface AttackShape permits AttackShape.Circle, AttackShape.Arc, AttackShape.Line, AttackShape.Rect {
    double HEIGHT = 3.0;

    /** Пересекает ли фигура хитбокс. */
    boolean hits(AABB box);

    /** Лежит ли точка внутри фигуры (по горизонтали) и в полосе по высоте. */
    boolean contains(double x, double y, double z);

    /** Точки для частиц: контур + заполнение с заданным шагом. Все точки лежат внутри фигуры. */
    List<Vec3> telegraphPoints(double spacing);

    double y();

    /** Горизонтальный центр и радиус, в который фигура гарантированно помещается (для поиска целей). */
    Vec3 center();

    double reach();

    void write(FriendlyByteBuf buf);

    static AttackShape read(FriendlyByteBuf buf) {
        int kind = buf.readByte();
        return switch (kind) {
            case 0 -> new Circle(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat());
            case 1 -> new Arc(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat());
            case 3 -> new Rect(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble());
            default -> new Line(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat());
        };
    }

    static boolean inBand(double y, double boxMinY, double boxMaxY) {
        return boxMaxY >= y - 1.0 && boxMinY <= y + HEIGHT;
    }

    /** Ближайшая к точке (px,pz) точка горизонтальной проекции хитбокса. */
    static double[] closestXZ(AABB box, double px, double pz) {
        return new double[]{Mth.clamp(px, box.minX, box.maxX), Mth.clamp(pz, box.minZ, box.maxZ)};
    }

    record Circle(double x, double y, double z, float radius) implements AttackShape {
        @Override public Vec3 center() { return new Vec3(x, y, z); }
        @Override public double reach() { return radius; }

        @Override
        public boolean hits(AABB box) {
            if (!inBand(y, box.minY, box.maxY)) return false;
            double[] c = closestXZ(box, x, z);
            double dx = c[0] - x, dz = c[1] - z;
            return dx * dx + dz * dz <= radius * radius;
        }

        @Override
        public boolean contains(double px, double py, double pz) {
            double dx = px - x, dz = pz - z;
            return py >= y - 1.0 && py <= y + HEIGHT && dx * dx + dz * dz <= radius * radius + 1e-6;
        }

        @Override
        public List<Vec3> telegraphPoints(double spacing) {
            List<Vec3> pts = new ArrayList<>();
            int ring = Math.max(8, (int) Math.ceil(2 * Math.PI * radius / spacing));
            for (int i = 0; i < ring; i++) {
                double a = 2 * Math.PI * i / ring;
                pts.add(new Vec3(x + Math.cos(a) * radius * 0.98, y + 0.1, z + Math.sin(a) * radius * 0.98));
            }
            for (double r = spacing * 1.5; r < radius - spacing * 0.5; r += spacing * 1.5) {
                int n = Math.max(4, (int) (2 * Math.PI * r / (spacing * 2)));
                for (int i = 0; i < n; i++) {
                    double a = 2 * Math.PI * i / n + r;
                    pts.add(new Vec3(x + Math.cos(a) * r, y + 0.1, z + Math.sin(a) * r));
                }
            }
            return pts;
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(0);
            buf.writeDouble(x); buf.writeDouble(y); buf.writeDouble(z); buf.writeFloat(radius);
        }
    }

    /** Сектор: центр, направление (yaw в градусах, как у сущностей Minecraft), полная ширина дуги, радиус. */
    record Arc(double x, double y, double z, float yawDeg, float arcDeg, float radius) implements AttackShape {
        @Override public Vec3 center() { return new Vec3(x, y, z); }
        @Override public double reach() { return radius; }

        private boolean angleOk(double px, double pz) {
            double dx = px - x, dz = pz - z;
            if (dx * dx + dz * dz < 0.36) return true; // вплотную — попадание при любом угле
            double target = Math.toDegrees(Math.atan2(-dx, dz));
            double diff = Mth.wrapDegrees(target - yawDeg);
            return Math.abs(diff) <= arcDeg / 2.0 + 1e-6;
        }

        @Override
        public boolean hits(AABB box) {
            if (!inBand(y, box.minY, box.maxY)) return false;
            double[] c = closestXZ(box, x, z);
            double dx = c[0] - x, dz = c[1] - z;
            if (dx * dx + dz * dz > radius * radius) return false;
            // угол считаем к ближайшей точке и к центру — достаточно одного
            Vec3 center = box.getCenter();
            return angleOk(c[0], c[1]) || angleOk(center.x, center.z);
        }

        @Override
        public boolean contains(double px, double py, double pz) {
            double dx = px - x, dz = pz - z;
            return py >= y - 1.0 && py <= y + HEIGHT && dx * dx + dz * dz <= radius * radius + 1e-6 && angleOk(px, pz);
        }

        @Override
        public List<Vec3> telegraphPoints(double spacing) {
            List<Vec3> pts = new ArrayList<>();
            double half = Math.toRadians(arcDeg / 2.0);
            double yaw = Math.toRadians(yawDeg);
            for (double r = 0.8; r <= radius * 0.98; r += spacing) {
                int n = Math.max(3, (int) Math.ceil(2 * half * r / spacing));
                for (int i = 0; i <= n; i++) {
                    double a = yaw - half + (2 * half) * i / n;
                    pts.add(new Vec3(x - Math.sin(a) * r, y + 0.1, z + Math.cos(a) * r));
                }
            }
            return pts;
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(1);
            buf.writeDouble(x); buf.writeDouble(y); buf.writeDouble(z);
            buf.writeFloat(yawDeg); buf.writeFloat(arcDeg); buf.writeFloat(radius);
        }
    }

    /** Прямая полоса от (sx,y,sz) до (ex,y,ez) шириной 2*halfWidth. */
    record Line(double sx, double y, double sz, double ex, double ez, float halfWidth) implements AttackShape {
        @Override public Vec3 center() { return new Vec3((sx + ex) / 2, y, (sz + ez) / 2); }
        @Override public double reach() { return Math.sqrt((ex - sx) * (ex - sx) + (ez - sz) * (ez - sz)) / 2 + halfWidth; }

        private double distSq(double px, double pz) {
            double vx = ex - sx, vz = ez - sz;
            double len2 = vx * vx + vz * vz;
            double t = len2 < 1e-9 ? 0 : Mth.clamp(((px - sx) * vx + (pz - sz) * vz) / len2, 0, 1);
            double cx = sx + vx * t - px, cz = sz + vz * t - pz;
            return cx * cx + cz * cz;
        }

        @Override
        public boolean hits(AABB box) {
            if (!inBand(y, box.minY, box.maxY)) return false;
            Vec3 c = box.getCenter();
            double r = halfWidth + Math.max(box.getXsize(), box.getZsize()) / 2.0;
            return distSq(c.x, c.z) <= r * r;
        }

        @Override
        public boolean contains(double px, double py, double pz) {
            return py >= y - 1.0 && py <= y + HEIGHT && distSq(px, pz) <= halfWidth * halfWidth + 1e-6;
        }

        @Override
        public List<Vec3> telegraphPoints(double spacing) {
            List<Vec3> pts = new ArrayList<>();
            double vx = ex - sx, vz = ez - sz;
            double len = Math.sqrt(vx * vx + vz * vz);
            if (len < 1e-6) { pts.add(new Vec3(sx, y + 0.1, sz)); return pts; }
            double nx = -vz / len, nz = vx / len;
            int n = Math.max(2, (int) Math.ceil(len / spacing));
            for (int i = 0; i <= n; i++) {
                double t = (double) i / n;
                double px = sx + vx * t, pz = sz + vz * t;
                pts.add(new Vec3(px, y + 0.1, pz));
                if (halfWidth > spacing * 0.6) {
                    pts.add(new Vec3(px + nx * halfWidth * 0.9, y + 0.1, pz + nz * halfWidth * 0.9));
                    pts.add(new Vec3(px - nx * halfWidth * 0.9, y + 0.1, pz - nz * halfWidth * 0.9));
                }
            }
            return pts;
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(2);
            buf.writeDouble(sx); buf.writeDouble(y); buf.writeDouble(sz);
            buf.writeDouble(ex); buf.writeDouble(ez); buf.writeFloat(halfWidth);
        }
    }

    /** Прямоугольная область пола с той же геометрией предупреждения и урона. */
    record Rect(double minX, double y, double minZ, double maxX, double maxZ) implements AttackShape {
        @Override public Vec3 center() { return new Vec3((minX + maxX) / 2, y, (minZ + maxZ) / 2); }
        @Override public double reach() { return Math.hypot(maxX - minX, maxZ - minZ) / 2; }

        @Override public boolean hits(AABB box) {
            return inBand(y, box.minY, box.maxY) && box.maxX > minX && box.minX < maxX
                    && box.maxZ > minZ && box.minZ < maxZ;
        }

        @Override public boolean contains(double x, double py, double z) {
            return inBand(y, py, py) && x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        @Override public List<Vec3> telegraphPoints(double spacing) {
            List<Vec3> points = new ArrayList<>();
            int nx = Math.max(1, (int) Math.ceil((maxX - minX) / spacing));
            int nz = Math.max(1, (int) Math.ceil((maxZ - minZ) / spacing));
            for (int ix = 0; ix <= nx; ix++) for (int iz = 0; iz <= nz; iz++) {
                if (ix == 0 || ix == nx || iz == 0 || iz == nz || (ix % 3 == 0 && iz % 3 == 0)) {
                    points.add(new Vec3(Mth.lerp((double) ix / nx, minX, maxX), y + 0.1,
                            Mth.lerp((double) iz / nz, minZ, maxZ)));
                }
            }
            return points;
        }

        @Override public void write(FriendlyByteBuf buf) {
            buf.writeByte(3);
            buf.writeDouble(minX); buf.writeDouble(y); buf.writeDouble(minZ);
            buf.writeDouble(maxX); buf.writeDouble(maxZ);
        }
    }

}
