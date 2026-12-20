package io.github.solutions418.compass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.hardware.GeomagneticField;
import android.hardware.SensorManager;
import android.location.Location;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

/**
 * Renders the real activity off-device with a fixed heading (no real sensors
 * here). Writes PNGs to app/build/screenshots/.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-port-xxhdpi")
public class ScreenshotTest {

    private static final double LAT = 40.0150, LON = -105.2705; // Boulder, CO: about 7.5° E

    private MainActivity start(boolean grantLocation) {
        Application app = RuntimeEnvironment.getApplication();
        if (grantLocation) shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION);
        else shadowOf(app).denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION);
        app.getSharedPreferences("compass", 0).edit().putBoolean("asked_location", true).apply();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        if (grantLocation) {
            Location l = new Location("gps");
            l.setLatitude(LAT);
            l.setLongitude(LON);
            l.setAltitude(1655);
            l.setTime(System.currentTimeMillis());
            a.onLocation(l);
        }
        ShadowLooper.idleMainLooper();
        return a;
    }

    private static String text(MainActivity a, int id) {
        return ((TextView) a.findViewById(id)).getText().toString();
    }

    @Test
    public void trueNorth() throws Exception {
        MainActivity a = start(true);
        float decl = new GeomagneticField((float) LAT, (float) LON, 1655, System.currentTimeMillis()).getDeclination();
        assertEquals(decl, a.declinationForTest(), 1e-3);
        assertTrue("declination " + decl, decl > 6 && decl < 9);
        a.setAccuracyForTest(SensorManager.SENSOR_STATUS_ACCURACY_HIGH, 4);
        // magnetic heading chosen so the true heading is 247°
        a.setMagneticHeadingForTest(247.2 - decl);
        ShadowLooper.idleMainLooper();
        assertEquals("247°", text(a, R.id.heading));
        assertEquals("WSW", text(a, R.id.point));
        String ref = text(a, R.id.reference);
        assertTrue(ref, ref.startsWith("True north") && ref.contains("° E") && ref.contains("±4°"));
        assertEquals(View.GONE, a.findViewById(R.id.calibration_banner).getVisibility());
        assertEquals(View.GONE, a.findViewById(R.id.message_panel).getVisibility());
        assertTrue(a.findViewById(R.id.mode_true).isSelected());
        render(a, "true_north");

        // switch to magnetic: the reading drops by the declination
        a.findViewById(R.id.mode_magnetic).performClick();
        ShadowLooper.idleMainLooper();
        int expect = (int) Math.round(247.2 - decl);
        assertEquals(expect + "°", text(a, R.id.heading));
        assertTrue(text(a, R.id.reference).startsWith("Magnetic north"));
        assertTrue(a.findViewById(R.id.mode_magnetic).isSelected());
        render(a, "magnetic");
        // the choice is remembered
        assertTrue(!RuntimeEnvironment.getApplication().getSharedPreferences("compass", 0)
                .getBoolean("true_north", true));
    }

    @Test
    public void acrossNorth() {
        MainActivity a = start(true);
        a.setMagneticHeadingForTest(359.9 - a.declinationForTest());
        assertEquals("0°", text(a, R.id.heading));
        assertEquals("N", text(a, R.id.point));
    }

    @Test
    public void noLocationFallsBackToMagnetic() throws Exception {
        MainActivity a = start(false);
        a.setAccuracyForTest(SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM, -1);
        a.setMagneticHeadingForTest(92);
        ShadowLooper.idleMainLooper();
        assertEquals("92°", text(a, R.id.heading));
        assertEquals("E", text(a, R.id.point));
        assertTrue(Float.isNaN(a.declinationForTest()));
        assertTrue(text(a, R.id.reference).startsWith("Magnetic north"));
        assertEquals(View.VISIBLE, a.findViewById(R.id.message_panel).getVisibility());
        assertTrue(text(a, R.id.message).contains("magnetic north"));
        render(a, "no_location");
    }

    @Test
    public void lowAccuracyPromptsCalibration() throws Exception {
        MainActivity a = start(true);
        a.setMagneticHeadingForTest(30);
        a.setAccuracyForTest(SensorManager.SENSOR_STATUS_ACCURACY_LOW, 25);
        ShadowLooper.idleMainLooper();
        View banner = a.findViewById(R.id.calibration_banner);
        assertEquals(View.VISIBLE, banner.getVisibility());
        render(a, "calibrate_banner");
        banner.performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(d);
        String body = allText(d.getWindow().getDecorView());
        assertTrue(body, body.contains("figure-8") && body.contains("accuracy: low"));
        renderDialog(d, "calibrate_dialog");

        a.setAccuracyForTest(SensorManager.SENSOR_STATUS_ACCURACY_HIGH, 5);
        assertEquals(View.GONE, banner.getVisibility());
    }

    @Test
    public void aboutDialog() throws Exception {
        MainActivity a = start(true);
        View about = a.findViewById(R.id.about);
        assertEquals(View.VISIBLE, about.getVisibility());
        about.performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(d);
        assertTrue(d.isShowing());
        String body = allText(d.getWindow().getDecorView());
        assertTrue(body, body.contains("Compass"));
        assertTrue(body, body.contains("Version " + BuildConfig.VERSION_NAME));
        assertTrue(body, body.contains("github.com/solutions418"));
        renderDialog(d, "about");
    }

    @Test
    public void launcherIcon() throws Exception {
        Drawable icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher);
        int size = 432;
        Bitmap full = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, size, size);
        icon.draw(new Canvas(full));
        // AdaptiveIconDrawable draws the masked, visible part into its bounds;
        // the orange border should show just inside the mask's edge
        int edge = full.getPixel(size / 2, 10);
        assertEquals(0xFFFF9500, edge);
        int inside = full.getPixel(size / 2, 50);
        assertTrue(Integer.toHexString(inside), inside != 0xFFFF9500);
        Bitmap round = full;
        save(round, "icon_round");
    }

    private static String allText(View v) {
        StringBuilder sb = new StringBuilder();
        if (v instanceof TextView) sb.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) sb.append(allText(g.getChildAt(i)));
        }
        return sb.toString();
    }

    private void render(MainActivity a, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(a.getColor(R.color.background));
        root.draw(c);
        save(bmp, name);
    }

    private void renderDialog(AlertDialog d, String name) throws Exception {
        View root = d.getWindow().getDecorView();
        Bitmap bmp = Bitmap.createBitmap(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()),
                Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        save(bmp, name);
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        File dir = new File("build/screenshots");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
