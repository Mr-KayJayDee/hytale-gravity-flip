package com.mythlane.gravityflip.command;

import java.util.regex.Pattern;

/** Pure-data validation helpers for the define sub-command (region name regex, componentwise min/max). */
public final class DefineValidation {

    private static final Pattern NAME = Pattern.compile("^[a-zA-Z0-9_-]{1,32}$");

    private DefineValidation() {}

    /** Returns true iff the name matches {@code ^[a-zA-Z0-9_-]{1,32}$}. */
    public static boolean isValidName(String n) {
        return n != null && NAME.matcher(n).matches();
    }

    /** Returns the per-axis minimum of two 3D integer vectors. */
    public static int[] componentwiseMin(int[] a, int[] b) {
        return new int[]{
                Math.min(a[0], b[0]),
                Math.min(a[1], b[1]),
                Math.min(a[2], b[2])
        };
    }

    /** Returns the per-axis maximum of two 3D integer vectors. */
    public static int[] componentwiseMax(int[] a, int[] b) {
        return new int[]{
                Math.max(a[0], b[0]),
                Math.max(a[1], b[1]),
                Math.max(a[2], b[2])
        };
    }
}
