package com.razlom.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Разбивает поверхности ворот на прямоугольники без совпадающих участков. */
public final class GateMesh {
    public record Patch(DecorModel.Cube cube, DecorModel.Face face, float s0, float t0, float s1, float t1) {}

    private record Plane(int axis, float depth) {}
    private record Rect(float u0, float v0, float u1, float v1) {
        void subtract(Rect cover, List<Rect> output) {
            float left = Math.max(u0, cover.u0), right = Math.min(u1, cover.u1);
            float top = Math.max(v0, cover.v0), bottom = Math.min(v1, cover.v1);
            if (left >= right || top >= bottom) {
                output.add(this);
                return;
            }
            add(output, u0, v0, left, v1);
            add(output, right, v0, u1, v1);
            add(output, left, v0, right, top);
            add(output, left, bottom, right, v1);
        }

        private static void add(List<Rect> output, float u0, float v0, float u1, float v1) {
            if (u0 < u1 && v0 < v1) output.add(new Rect(u0, v0, u1, v1));
        }
    }

    private record Surface(DecorModel.Cube cube, DecorModel.Face face, Rect bounds) {
        Patch patch(Rect area) {
            float u0 = (area.u0 - bounds.u0) / (bounds.u1 - bounds.u0);
            float u1 = (area.u1 - bounds.u0) / (bounds.u1 - bounds.u0);
            float v0 = (area.v0 - bounds.v0) / (bounds.v1 - bounds.v0);
            float v1 = (area.v1 - bounds.v0) / (bounds.v1 - bounds.v0);
            int dir = face.dir();
            // Порядок UV-вершин совпадает с DecorRenderer.
            boolean flipU = dir == 0 || dir == 2;
            boolean flipV = dir != 4;
            return new Patch(cube, face, flipU ? 1 - u1 : u0, flipV ? 1 - v1 : v0,
                    flipU ? 1 - u0 : u1, flipV ? 1 - v0 : v1);
        }
    }

    private GateMesh() {}

    static List<Patch> build(List<DecorModel.Cube> cubes) {
        Map<Plane, List<Surface>> planes = new LinkedHashMap<>();
        for (var cube : cubes) for (var face : cube.faces()) {
            if (face == null) continue;
            int dir = face.dir();
            int normal = dir < 2 ? 2 : dir < 4 ? 0 : 1;
            int u = normal == 0 ? 2 : 0;
            int v = normal == 1 ? 2 : 1;
            float[] from = cube.from(), to = cube.to();
            if (from[u] >= to[u] || from[v] >= to[v]) continue;
            float depth = dir == 1 || dir == 2 || dir == 4 ? to[normal] : from[normal];
            planes.computeIfAbsent(new Plane(normal, depth), ignored -> new ArrayList<>())
                    .add(new Surface(cube, face, new Rect(from[u], from[v], to[u], to[v])));
        }

        List<Patch> mesh = new ArrayList<>();
        for (var faces : planes.values()) for (int i = 0; i < faces.size(); i++) {
            Surface face = faces.get(i);
            List<Rect> area = List.of(face.bounds);
            for (int j = 0; j < faces.size() && !area.isEmpty(); j++) {
                Surface other = faces.get(j);
                // Внутренние стыки убираем с обеих сторон. На одной стороне верхняя деталь имеет приоритет.
                if (face.face.dir() == other.face.dir() && j <= i) continue;
                List<Rect> remaining = new ArrayList<>();
                for (Rect rect : area) rect.subtract(other.bounds, remaining);
                area = remaining;
            }
            for (Rect rect : area) mesh.add(face.patch(rect));
        }
        return List.copyOf(mesh);
    }
}
