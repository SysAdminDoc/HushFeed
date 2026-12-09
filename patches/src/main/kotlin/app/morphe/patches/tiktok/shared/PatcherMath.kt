/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Ported from Hushfacebook's PatcherMath (https://github.com/SysAdminDoc/Hushfacebook, 16e3b7cc1),
 * GPLv3, Copyright 2026 Hushfacebook contributors.
 */
package app.morphe.patches.tiktok.shared

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Floating-point math for code that runs while patching.
 *
 * Morphe Manager 2.10.2 and later patch in an OpenJDK 25 build of their own, and on 32-bit ARM phones
 * that JVM's interpreter answers java.lang.Math's pow, exp, log, log10, sqrt, sin, cos, tan and
 * abs(double) with garbage: Math.pow(2.0, 10.0) is 1.0 there. So is whatever calls them before the JIT
 * has compiled it, such as StrictMath.cbrt, hypot, atan2 and rint, and String.format's %f, whose
 * Formatter takes Math.abs of the number. StrictMath.exp and StrictMath.log are plain Java on that JVM
 * and answer right, as they do on desktop JVMs, so everything here is arithmetic on top of those two.
 * Double.isInfinite and isFinite take Math.abs too. PatcherMathCallsTest keeps the patches off the
 * others.
 */
internal object PatcherMath {
    fun abs(x: Double): Double = if (x < 0.0) -x else x

    /**
     * Whether [x] is a number other than an infinity. Kotlin's isFinite() and the JDK's
     * Double.isInfinite and isFinite all take Math.abs of it, so this compares instead.
     */
    fun isFinite(x: Double): Boolean = x == x && x != Double.POSITIVE_INFINITY && x != Double.NEGATIVE_INFINITY

    /** [base] to the power [exponent], for a positive [base]. */
    fun pow(base: Double, exponent: Double): Double {
        require(base > 0.0) { "PatcherMath.pow takes a positive base" }
        return StrictMath.exp(exponent * StrictMath.log(base))
    }

    /** [value] with [digits] decimals, rounded half up, as "%.Nf" prints it in Locale.ROOT. */
    fun fixed(value: Double, digits: Int): String =
        BigDecimal(value.toString()).setScale(digits, RoundingMode.HALF_UP).toPlainString()
}
