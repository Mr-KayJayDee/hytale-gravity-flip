package com.mythlane.gravityflip.viz;

import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates evenly-distributed emission points along the 12 edges of an AABB, with the 8 corners
 * included exactly once. Pure helper with no World dependency (JVM-testable).
 */
public final class ParticleEdgeEmitter {

    /** Density floor (particles/m) — prevents density <= 0 from producing the empty set. */
    public static final double MIN_DENSITY = 0.1;
    /** Density ceiling (particles/m) — bounds network load against pathological values. */
    public static final double MAX_DENSITY = 10.0;

    private ParticleEdgeEmitter() {}

    /** Returns edge-points for the given box (8 deduped corners + interior points), density clamped to [0.1, 10]. */
    public static List<Vector3d> edgePoints(Box box, double density) {
        double d = clamp(density, MIN_DENSITY, MAX_DENSITY);

        double x0 = box.min.x, y0 = box.min.y, z0 = box.min.z;
        double x1 = box.max.x, y1 = box.max.y, z1 = box.max.z;

        List<Vector3d> out = new ArrayList<>();

        // 1) Emit the 8 corners once.
        double[][] corners = new double[][] {
                {x0, y0, z0}, {x1, y0, z0}, {x0, y0, z1}, {x1, y0, z1},
                {x0, y1, z0}, {x1, y1, z0}, {x0, y1, z1}, {x1, y1, z1},
        };
        for (double[] c : corners) {
            out.add(new Vector3d(c[0], c[1], c[2]));
        }

        // 2) Emit interior points (without endpoints) for each of the 12 edges.
        addInteriorLineX(out, x0, x1, y0, z0, d);
        addInteriorLineX(out, x0, x1, y0, z1, d);
        addInteriorLineZ(out, x0, y0, z0, z1, d);
        addInteriorLineZ(out, x1, y0, z0, z1, d);
        addInteriorLineX(out, x0, x1, y1, z0, d);
        addInteriorLineX(out, x0, x1, y1, z1, d);
        addInteriorLineZ(out, x0, y1, z0, z1, d);
        addInteriorLineZ(out, x1, y1, z0, z1, d);
        addInteriorLineY(out, x0, y0, y1, z0, d);
        addInteriorLineY(out, x1, y0, y1, z0, d);
        addInteriorLineY(out, x0, y0, y1, z1, d);
        addInteriorLineY(out, x1, y0, y1, z1, d);

        return out;
    }

    private static void addInteriorLineX(List<Vector3d> out,
                                         double xMin, double xMax,
                                         double y, double z, double density) {
        int n = pointCount(xMax - xMin, density);
        for (int i = 1; i < n - 1; i++) {
            double t = (double) i / (double) (n - 1);
            out.add(new Vector3d(xMin + t * (xMax - xMin), y, z));
        }
    }

    private static void addInteriorLineY(List<Vector3d> out,
                                         double x, double yMin, double yMax,
                                         double z, double density) {
        int n = pointCount(yMax - yMin, density);
        for (int i = 1; i < n - 1; i++) {
            double t = (double) i / (double) (n - 1);
            out.add(new Vector3d(x, yMin + t * (yMax - yMin), z));
        }
    }

    private static void addInteriorLineZ(List<Vector3d> out,
                                         double x, double y,
                                         double zMin, double zMax, double density) {
        int n = pointCount(zMax - zMin, density);
        for (int i = 1; i < n - 1; i++) {
            double t = (double) i / (double) (n - 1);
            out.add(new Vector3d(x, y, zMin + t * (zMax - zMin)));
        }
    }

    /** Returns max(2, ceil(length * density)) — guarantees 2 endpoints. */
    static int pointCount(double length, double density) {
        double l = Math.max(0.0, length);
        int n = (int) Math.ceil(l * density);
        return Math.max(2, n);
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
