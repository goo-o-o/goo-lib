package com.goo.goo_lib.util.lightning;

/**
 * Controls how a lightning bolt or static arc animates and disappears over its lifetime.
 */
public enum LightningFadeMode {
    /** Stays at full brightness and thickness until {@code durationTicks} expires, then disappears instantly. */
    INSTANT,
    /** Smoothly fades alpha to zero over the final {@code fadeOutTicks} of its lifetime. */
    FAST_FADE,
    /** Smoothly tapers both thickness and alpha to zero over the final {@code fadeOutTicks}. */
    SHRINK_AND_FADE,
    /** Travels from start to end over {@code travelTicks}, then shrinks and fades over {@code fadeOutTicks}. */
    TRAVEL_AND_FADE
}
