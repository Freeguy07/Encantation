package com.encantation.gravity;

import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * Pure, stateless lunar gravity math for The End ({@link Level#END}):
 * <ul>
 *     <li>Default gravity scale is {@code 0.30x} (~3.22-block jumps, ~1.70s hangtime).</li>
 *     <li>Safe fall distance scales inversely ({@code 1 / k}, e.g. 10.0 blocks at 0.30x) so landing
 *         at the same impact velocity as a 3-block Overworld fall deals zero damage.</li>
 *     <li>Fall damage multiplier scales directly with {@code k} so impact energy ({@code g * h})
 *         scales physically with lunar gravity.</li>
 * </ul>
 */
public final class EndGravityMath {
    public static final boolean DEFAULT_ENABLED = true;
    public static final double DEFAULT_GRAVITY_MULTIPLIER = 0.30D;
    public static final double MIN_GRAVITY_MULTIPLIER = 0.05D;
    public static final double MAX_GRAVITY_MULTIPLIER = 1.00D;

    private static final double UNITY_EPSILON = 1.0E-6D;

    private EndGravityMath() {
    }

    public static double sanitizeMultiplier(double multiplier) {
        if (!Double.isFinite(multiplier)) {
            return DEFAULT_GRAVITY_MULTIPLIER;
        }
        return Math.max(MIN_GRAVITY_MULTIPLIER, Math.min(MAX_GRAVITY_MULTIPLIER, multiplier));
    }

    public static boolean isReducedGravity(double multiplier) {
        double sanitized = sanitizeMultiplier(multiplier);
        return sanitized < MAX_GRAVITY_MULTIPLIER - UNITY_EPSILON;
    }

    /**
     * Amount for {@code AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL} on {@code Attributes.GRAVITY}.
     */
    public static double gravityAttributeModifierAmount(double multiplier) {
        return sanitizeMultiplier(multiplier) - 1.0D;
    }

    /**
     * Amount for {@code AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL} on {@code Attributes.SAFE_FALL_DISTANCE}.
     */
    public static double safeFallDistanceModifierAmount(double multiplier) {
        double k = sanitizeMultiplier(multiplier);
        return (1.0D / k) - 1.0D;
    }

    /**
     * Amount for {@code AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL} on {@code Attributes.FALL_DAMAGE_MULTIPLIER}.
     */
    public static double fallDamageMultiplierModifierAmount(double multiplier) {
        return sanitizeMultiplier(multiplier) - 1.0D;
    }

    /**
     * Scales a raw gravity value (non-living entities or falling particles) by the sanitized multiplier.
     */
    public static double scaleGravity(double baseGravity, double multiplier) {
        if (!Double.isFinite(baseGravity) || baseGravity == 0.0D) {
            return 0.0D;
        }
        return baseGravity * sanitizeMultiplier(multiplier);
    }

    public static boolean isEndDimension(@Nullable Level level) {
        return level != null && level.dimension() == Level.END;
    }
}
