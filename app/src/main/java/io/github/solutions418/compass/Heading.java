/*
 * Compass - a compass app for Android.
 * Copyright (C) 2026 Mike Howell
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package io.github.solutions418.compass;

/** Heading maths, kept free of Android classes so it can be unit tested. */
public final class Heading {

    private Heading() {
    }

    private static final String[] POINTS = {
            "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};

    /** Angle in [0, 360). */
    public static double normalize(double deg) {
        double d = deg % 360;
        if (d < 0) d += 360;
        if (d >= 360) d -= 360;
        return d;
    }

    /** Signed smallest difference a - b, in (-180, 180]. */
    public static double diff(double a, double b) {
        double d = normalize(a - b);
        return d > 180 ? d - 360 : d;
    }

    /** 16-point compass name for a heading, e.g. 247 -> "WSW". */
    public static String pointName(double deg) {
        int i = (int) Math.floor(normalize(deg) / 22.5 + 0.5) % 16;
        return POINTS[i];
    }

    /**
     * The direction the phone faces, in degrees clockwise from the north of
     * the rotation matrix's frame (East, North, Up), or NaN if it can't be told
     * (phone held on its side edge-on to the horizon in an odd way).
     *
     * "Facing" is the way the top of the phone points when it lies flat, and
     * the way the back camera looks when it's held upright. Adding the two
     * horizontal parts gives a direction that turns smoothly from one to the
     * other as the phone is tilted, without a jump in between.
     *
     * @param r 3x3 row-major matrix taking phone coordinates to world (E, N, U),
     *          as from SensorManager.getRotationMatrix.
     */
    public static double fromRotationMatrix(float[] r) {
        // columns of r are the phone's axes in world coordinates
        double yE = r[1], yN = r[4];   // phone +Y (towards its top)
        double zE = r[2], zN = r[5];   // phone +Z (out of the screen)
        double e = yE - zE, n = yN - zN;
        if (e * e + n * n < 0.04) return Double.NaN;
        return normalize(Math.toDegrees(Math.atan2(e, n)));
    }

    /**
     * Smooths a stream of headings: an exponential average of the unit vector,
     * so 359° and 1° average to 0°, not 180°. Big turns are followed faster than
     * small jitters.
     */
    public static final class Smoother {
        private final double tau;
        private double s, c;
        private long last = Long.MIN_VALUE;

        /** @param tauSeconds time constant: larger is steadier but slower. */
        public Smoother(double tauSeconds) {
            this.tau = tauSeconds;
        }

        public void reset() {
            last = Long.MIN_VALUE;
        }

        public boolean hasValue() {
            return last != Long.MIN_VALUE;
        }

        public double update(double deg, long nanos) {
            double rs = Math.sin(Math.toRadians(deg)), rc = Math.cos(Math.toRadians(deg));
            if (last == Long.MIN_VALUE) {
                s = rs;
                c = rc;
            } else {
                double dt = Math.max(0, Math.min(1, (nanos - last) / 1e9));
                double gap = Math.abs(diff(deg, value()));
                // follow a real turn quickly, damp the small wobble hard
                double t = gap > 20 ? tau / 3 : tau;
                double a = 1 - Math.exp(-dt / t);
                s += a * (rs - s);
                c += a * (rc - c);
            }
            last = nanos;
            return value();
        }

        public double value() {
            return normalize(Math.toDegrees(Math.atan2(s, c)));
        }
    }

    /**
     * The whole-degree reading to show, with a little hysteresis so the number
     * doesn't flicker between two values when the heading sits on a boundary.
     */
    public static int display(double smoothed, int shown) {
        if (shown < 0) return (int) Math.round(normalize(smoothed)) % 360;
        if (Math.abs(diff(smoothed, shown)) < 0.8) return shown;
        return (int) Math.round(normalize(smoothed)) % 360;
    }
}
