package io.github.solutions418.compass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HeadingTest {

    /** Row-major matrix taking phone axes to (E, N, U) for a phone turned to {@code az}
     *  (clockwise from north) and tilted up by {@code pitch} degrees (0 = flat, 90 = upright). */
    static float[] matrix(double az, double pitch) {
        double a = Math.toRadians(az), p = Math.toRadians(pitch);
        // flat phone facing north: X=E, Y=N, Z=U. Tilt about X (top up), then turn about U.
        double[] x = {1, 0, 0};
        double[] y = {0, Math.cos(p), Math.sin(p)};
        double[] z = {0, -Math.sin(p), Math.cos(p)};
        double[][] axes = {turn(x, a), turn(y, a), turn(z, a)};
        float[] r = new float[9];
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 3; col++) r[row * 3 + col] = (float) axes[col][row];
        return r;
    }

    private static double[] turn(double[] v, double a) {
        // clockwise seen from above: north goes to east
        return new double[]{v[0] * Math.cos(a) + v[1] * Math.sin(a),
                -v[0] * Math.sin(a) + v[1] * Math.cos(a), v[2]};
    }

    @Test
    public void flatAndUprightAndBetween() {
        for (double az = 0; az < 360; az += 7.5) {
            for (double pitch : new double[]{0, 20, 45, 70, 90, 110}) {
                double h = Heading.fromRotationMatrix(matrix(az, pitch));
                assertEquals("az " + az + " pitch " + pitch, 0, Heading.diff(h, az), 1e-3);
            }
        }
    }

    @Test
    public void realSensorManagerConvention() {
        // SensorManager.getOrientation uses azimuth = atan2(R[1], R[4]) for a flat phone; agree with it
        float[] r = matrix(247, 0);
        double ref = Heading.normalize(Math.toDegrees(Math.atan2(r[1], r[4])));
        assertEquals(ref, Heading.fromRotationMatrix(r), 1e-3);
    }

    @Test
    public void pointNames() {
        assertEquals("N", Heading.pointName(0));
        assertEquals("N", Heading.pointName(359));
        assertEquals("N", Heading.pointName(11.2));
        assertEquals("NNE", Heading.pointName(11.3));
        assertEquals("E", Heading.pointName(90));
        assertEquals("SSW", Heading.pointName(200));
        assertEquals("WSW", Heading.pointName(247));
        assertEquals("NW", Heading.pointName(315));
        assertEquals("NNW", Heading.pointName(340));
    }

    @Test
    public void diffWraps() {
        assertEquals(2, Heading.diff(1, 359), 1e-9);
        assertEquals(-2, Heading.diff(359, 1), 1e-9);
        assertEquals(180, Heading.diff(180, 0), 1e-9);
        assertEquals(0, Heading.normalize(360), 1e-9);
        assertEquals(350, Heading.normalize(-10), 1e-9);
    }

    @Test
    public void smootherAcrossNorthAndSteady() {
        Heading.Smoother s = new Heading.Smoother(0.25);
        long t = 0;
        // jitter around 0°: never shows anything near 180
        java.util.Random r = new java.util.Random(1);
        double worst = 0;
        for (int i = 0; i < 500; i++) {
            t += 20_000_000L;
            double v = s.update(Heading.normalize(r.nextGaussian() * 3), t);
            if (i > 50) worst = Math.max(worst, Math.abs(Heading.diff(v, 0)));
        }
        assertTrue("smoothed wobble " + worst, worst < 1.5);
        // a real turn to 90° is followed within a second
        for (int i = 0; i < 50; i++) {
            t += 20_000_000L;
            s.update(90, t);
        }
        assertEquals(90, s.value(), 1);
    }

    @Test
    public void displayHysteresis() {
        int shown = Heading.display(247.4, -1);
        assertEquals(247, shown);
        assertEquals(247, Heading.display(247.6, shown));
        assertEquals(247, Heading.display(246.4, shown));
        assertEquals(248, Heading.display(247.9, shown));
        assertEquals(0, Heading.display(359.7, -1));
        assertEquals(0, Heading.display(359.5, 0));
    }
}
