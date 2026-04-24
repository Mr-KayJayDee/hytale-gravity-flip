package com.mythlane.gravityflip.command;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure-data tests for {@link DefineValidation} — name regex, componentwise min/max, inflate-max-by-1 convention. */
class DefineValidationTest {

    @Test
    void validName_acceptsAlnumUnderscoreDash() {
        assertTrue(DefineValidation.isValidName("abc"));
        assertTrue(DefineValidation.isValidName("my-zone_1"));
        assertTrue(DefineValidation.isValidName("Z"));
        assertTrue(DefineValidation.isValidName("a".repeat(32)));
        assertTrue(DefineValidation.isValidName("ABC_123-xyz"));
    }

    @Test
    void validName_rejectsNullEmptyBlankAndInvalidChars() {
        assertFalse(DefineValidation.isValidName(null));
        assertFalse(DefineValidation.isValidName(""));
        assertFalse(DefineValidation.isValidName(" "));
        assertFalse(DefineValidation.isValidName("my zone"));
        assertFalse(DefineValidation.isValidName("name with spaces"));
        assertFalse(DefineValidation.isValidName("a\tb"));
        assertFalse(DefineValidation.isValidName(" leading"));
        assertFalse(DefineValidation.isValidName("trailing "));
        assertFalse(DefineValidation.isValidName("a".repeat(33)));
        assertFalse(DefineValidation.isValidName("name!"));
        assertFalse(DefineValidation.isValidName("名前"));
        assertFalse(DefineValidation.isValidName("../etc/passwd"));
        assertFalse(DefineValidation.isValidName("has.dot"));
    }

    @Test
    void componentwiseMin_returnsSmallestPerAxis() {
        int[] a = {5, 10, -3};
        int[] b = {1, 20, -7};
        assertArrayEquals(new int[]{1, 10, -7}, DefineValidation.componentwiseMin(a, b));
    }

    @Test
    void componentwiseMax_returnsLargestPerAxis() {
        int[] a = {5, 10, -3};
        int[] b = {1, 20, -7};
        assertArrayEquals(new int[]{5, 20, -3}, DefineValidation.componentwiseMax(a, b));
    }

    @Test
    void componentwise_orderIndependent() {
        int[] a = {1, 2, 3};
        int[] b = {4, 5, 6};
        assertArrayEquals(
                DefineValidation.componentwiseMin(a, b),
                DefineValidation.componentwiseMin(b, a));
        assertArrayEquals(
                DefineValidation.componentwiseMax(a, b),
                DefineValidation.componentwiseMax(b, a));
    }

    /** Blocks occupy the unit cube [x,x+1], so max must be inflated by +1 per axis to include the max block. */
    @Test
    void boxFromCorners_inflateMax_includesMaxBlock() {
        int[] mn = {0, 64, 0};
        int[] mx = {10, 70, 10};
        double px = 10.5, py = 70.5, pz = 10.5;
        assertFalse(px < mx[0] && py < mx[1] && pz < mx[2]);
        int[] mxInflated = {mx[0] + 1, mx[1] + 1, mx[2] + 1};
        assertTrue(px < mxInflated[0] && py < mxInflated[1] && pz < mxInflated[2]);
    }
}
