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

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.provider.Settings;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements SensorEventListener {

    private static final int REQ_LOCATION = 1;

    private SharedPreferences prefs;
    private SensorManager sensors;
    private Sensor rotationSensor, magSensor, accelSensor;
    private LocationManager locationManager;

    private CompassRoseView rose;
    private TextView headingText, pointText, referenceText, calibrationText, message, noSensor;
    private View calibrationBanner, messagePanel;
    private Button messageButton, trueButton, magButton;

    private final float[] rot = new float[9];
    private final float[] gravity = new float[3];
    private final float[] geomag = new float[3];
    private boolean haveGravity, haveGeomag;
    private final Heading.Smoother smoother = new Heading.Smoother(0.25);

    private boolean useTrue = true;
    private Location location;
    private float declination = Float.NaN;
    private int magAccuracy = -1;
    private float headingAccuracyDeg = -1;
    private double magneticHeading = Double.NaN; // smoothed, from the sensor
    private int shown = -1;

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            onLocation(l);
            // one fix is plenty for the declination
            if (locationManager != null) locationManager.removeUpdates(this);
        }

        @Override
        public void onProviderEnabled(String provider) {
            updateReference();
        }

        @Override
        public void onProviderDisabled(String provider) {
            updateReference();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences("compass", MODE_PRIVATE);
        useTrue = prefs.getBoolean("true_north", true);

        View root = findViewById(R.id.root);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            root.setFitsSystemWindows(true);
        }

        rose = findViewById(R.id.rose);
        headingText = findViewById(R.id.heading);
        pointText = findViewById(R.id.point);
        referenceText = findViewById(R.id.reference);
        calibrationBanner = findViewById(R.id.calibration_banner);
        calibrationText = findViewById(R.id.calibration_text);
        messagePanel = findViewById(R.id.message_panel);
        message = findViewById(R.id.message);
        messageButton = findViewById(R.id.message_button);
        noSensor = findViewById(R.id.no_sensor);
        trueButton = findViewById(R.id.mode_true);
        magButton = findViewById(R.id.mode_magnetic);

        findViewById(R.id.about).setOnClickListener(v -> showAbout());
        calibrationBanner.setOnClickListener(v -> showCalibration());
        trueButton.setOnClickListener(v -> setTrueNorth(true));
        magButton.setOnClickListener(v -> setTrueNorth(false));

        sensors = getSystemService(SensorManager.class);
        if (sensors != null) {
            rotationSensor = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            magSensor = sensors.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
            accelSensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        locationManager = getSystemService(LocationManager.class);

        if (prefs.contains("lat")) {
            Location l = new Location("saved");
            l.setLatitude(Double.longBitsToDouble(prefs.getLong("lat", 0)));
            l.setLongitude(Double.longBitsToDouble(prefs.getLong("lon", 0)));
            l.setAltitude(prefs.getFloat("alt", 0));
            l.setTime(prefs.getLong("time", 0));
            location = l;
        }
        boolean haveCompass = magSensor != null;
        noSensor.setVisibility(haveCompass ? View.GONE : View.VISIBLE);
        updateModeButtons();
        updateDeclination();
        updateReading();
    }

    @Override
    protected void onResume() {
        super.onResume();
        smoother.reset();
        startSensors();
        if (!locationGranted() && useTrue && !prefs.getBoolean("asked_location", false)) {
            prefs.edit().putBoolean("asked_location", true).apply();
            requestLocation();
        } else if (locationGranted()) {
            startLocation();
        }
        updateReference();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensors != null) sensors.unregisterListener(this);
        if (locationManager != null) locationManager.removeUpdates(locationListener);
    }

    // ---------------------------------------------------------------- sensors

    private void startSensors() {
        if (sensors == null) return;
        if (rotationSensor != null) {
            sensors.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME);
        } else if (accelSensor != null && magSensor != null) {
            sensors.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME);
        }
        // the magnetometer is always listened to: it reports the calibration state
        if (magSensor != null) {
            sensors.registerListener(this, magSensor,
                    rotationSensor != null ? SensorManager.SENSOR_DELAY_UI : SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rot, e.values);
            if (e.values.length > 4 && e.values[4] >= 0) {
                float acc = (float) Math.toDegrees(e.values[4]);
                boolean changed = Math.round(acc) != Math.round(headingAccuracyDeg);
                headingAccuracyDeg = acc;
                if (changed) updateReference();
            }
            onRotation(e.timestamp);
        } else if (type == Sensor.TYPE_ACCELEROMETER) {
            lowPass(e.values, gravity, haveGravity);
            haveGravity = true;
            fused(e.timestamp);
        } else if (type == Sensor.TYPE_MAGNETIC_FIELD) {
            if (e.accuracy != magAccuracy) onAccuracyChanged(e.sensor, e.accuracy);
            if (rotationSensor == null) {
                lowPass(e.values, geomag, haveGeomag);
                haveGeomag = true;
                fused(e.timestamp);
            }
        }
    }

    private static void lowPass(float[] in, float[] out, boolean have) {
        for (int i = 0; i < 3; i++) out[i] = have ? out[i] + 0.2f * (in[i] - out[i]) : in[i];
    }

    /** Fallback for phones without a rotation vector sensor. */
    private void fused(long t) {
        if (!haveGravity || !haveGeomag) return;
        if (SensorManager.getRotationMatrix(rot, null, gravity, geomag)) onRotation(t);
    }

    private void onRotation(long t) {
        double h = Heading.fromRotationMatrix(rot);
        if (Double.isNaN(h)) return;
        magneticHeading = smoother.update(h, t);
        updateReading();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (sensor.getType() != Sensor.TYPE_MAGNETIC_FIELD) return;
        magAccuracy = accuracy;
        updateCalibration();
    }

    private boolean compassPoor() {
        return magAccuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
                || magAccuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW;
    }

    private void updateCalibration() {
        if (compassPoor()) {
            calibrationText.setText(magAccuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
                    ? R.string.calibrate_unreliable : R.string.calibrate_low);
            calibrationBanner.setVisibility(View.VISIBLE);
        } else {
            calibrationBanner.setVisibility(View.GONE);
        }
    }

    private String accuracyText() {
        switch (magAccuracy) {
            case SensorManager.SENSOR_STATUS_ACCURACY_HIGH: return getString(R.string.accuracy_high);
            case SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM: return getString(R.string.accuracy_medium);
            case SensorManager.SENSOR_STATUS_ACCURACY_LOW: return getString(R.string.accuracy_low);
            case SensorManager.SENSOR_STATUS_UNRELIABLE: return getString(R.string.accuracy_unreliable);
            default: return getString(R.string.accuracy_unknown);
        }
    }

    // ---------------------------------------------------------------- reading

    /** True if the shown heading is corrected to true north right now. */
    boolean showingTrue() {
        return useTrue && !Float.isNaN(declination);
    }

    private void updateReading() {
        if (Double.isNaN(magneticHeading)) {
            headingText.setText(R.string.no_reading);
            pointText.setText("");
            return;
        }
        double h = showingTrue() ? Heading.normalize(magneticHeading + declination) : magneticHeading;
        rose.setHeading((float) h);
        shown = Heading.display(h, shown);
        headingText.setText(String.format(Locale.getDefault(), "%d°", shown));
        pointText.setText(Heading.pointName(shown));
        rose.setContentDescription(getString(R.string.heading_description, shown,
                Heading.pointName(shown), getString(showingTrue() ? R.string.true_north : R.string.magnetic_north)));
    }

    private void setTrueNorth(boolean on) {
        useTrue = on;
        prefs.edit().putBoolean("true_north", on).apply();
        shown = -1;
        updateModeButtons();
        if (on && !locationGranted()) requestLocation();
        updateDeclination();
        updateReading();
        updateReference();
    }

    private void updateModeButtons() {
        trueButton.setSelected(useTrue);
        magButton.setSelected(!useTrue);
    }

    private void updateDeclination() {
        if (location != null && locationGranted()) {
            declination = new GeomagneticField((float) location.getLatitude(),
                    (float) location.getLongitude(), (float) location.getAltitude(),
                    System.currentTimeMillis()).getDeclination();
        } else {
            declination = Float.NaN;
        }
        rose.setMagneticNorth(showingTrue() ? declination : Float.NaN);
    }

    private String declinationText() {
        float d = Math.abs(declination);
        String dir = declination >= 0 ? getString(R.string.east) : getString(R.string.west);
        return String.format(Locale.getDefault(), "%.1f° %s", d, dir);
    }

    /** The line under the heading saying which north it is, and the prompt if location is missing. */
    private void updateReference() {
        String ref;
        String msg = null;
        boolean loc = locationGranted();
        if (!useTrue) {
            ref = Float.isNaN(declination) ? getString(R.string.ref_magnetic)
                    : getString(R.string.ref_magnetic_decl, declinationText());
        } else if (showingTrue()) {
            ref = getString(R.string.ref_true, declinationText());
        } else {
            ref = getString(R.string.ref_magnetic_fallback);
            if (!loc) msg = getString(R.string.msg_no_permission);
            else if (locationManager != null && !locationManager.isLocationEnabled()) msg = getString(R.string.msg_location_off);
            else msg = getString(R.string.msg_waiting);
        }
        if (headingAccuracyDeg > 0 && headingAccuracyDeg < 90) {
            ref += String.format(Locale.getDefault(), "  ·  ±%.0f°", headingAccuracyDeg);
        }
        referenceText.setText(ref);

        if (msg == null) {
            messagePanel.setVisibility(View.GONE);
            return;
        }
        message.setText(msg);
        messagePanel.setVisibility(View.VISIBLE);
        if (!loc && !prefs.getBoolean("asked_location", false)
                || !loc && shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            messageButton.setVisibility(View.VISIBLE);
            messageButton.setText(R.string.allow);
            messageButton.setOnClickListener(v -> requestLocation());
        } else if (!loc) {
            messageButton.setVisibility(View.VISIBLE);
            messageButton.setText(R.string.open_settings);
            messageButton.setOnClickListener(v -> startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null))));
        } else if (locationManager != null && !locationManager.isLocationEnabled()) {
            messageButton.setVisibility(View.VISIBLE);
            messageButton.setText(R.string.open_settings);
            messageButton.setOnClickListener(v ->
                    startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        } else {
            messageButton.setVisibility(View.GONE);
        }
    }

    // ---------------------------------------------------------------- location

    private boolean locationGranted() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestLocation() {
        prefs.edit().putBoolean("asked_location", true).apply();
        requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_LOCATION && locationGranted()) startLocation();
        updateDeclination();
        updateReading();
        updateReference();
    }

    private void startLocation() {
        if (locationManager == null) return;
        List<String> all = locationManager.getAllProviders();
        Location best = null;
        for (String p : all) {
            try {
                Location l = locationManager.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException | IllegalArgumentException ignored) {
            }
        }
        if (best != null) onLocation(best);
        // ask once for a fresh fix; the declination barely changes over many km
        for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
            if (!all.contains(p)) continue;
            try {
                locationManager.requestLocationUpdates(p, 60_000, 0, locationListener, Looper.getMainLooper());
            } catch (SecurityException | IllegalArgumentException ignored) {
            }
        }
    }

    void onLocation(Location l) {
        if (location != null && !"saved".equals(location.getProvider())
                && l.getTime() < location.getTime()) return;
        location = l;
        prefs.edit()
                .putLong("lat", Double.doubleToLongBits(l.getLatitude()))
                .putLong("lon", Double.doubleToLongBits(l.getLongitude()))
                .putFloat("alt", (float) l.getAltitude())
                .putLong("time", l.getTime())
                .apply();
        updateDeclination();
        updateReading();
        updateReference();
    }

    // ---------------------------------------------------------------- dialogs

    private void showAbout() {
        TextView tv = new TextView(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad / 2, pad, 0);
        tv.setTextSize(15);
        tv.setTextColor(getColor(R.color.text_primary));
        tv.setLinkTextColor(getColor(R.color.accent));
        tv.setText(Html.fromHtml(getString(R.string.about_html, BuildConfig.VERSION_NAME),
                Html.FROM_HTML_MODE_LEGACY));
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.app_name)
                .setIcon(R.mipmap.ic_launcher)
                .setView(tv)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    private void showCalibration() {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_calibrate, null);
        TextView status = v.findViewById(R.id.calibration_status);
        status.setText(getString(R.string.calibrate_status, accuracyText()));
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.calibrate_title)
                .setView(v)
                .setPositiveButton(R.string.done, null)
                .create();
        // keep the status line live while the dialog is up
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!d.isShowing()) return;
                status.setText(getString(R.string.calibrate_status, accuracyText()));
                status.postDelayed(this, 500);
            }
        };
        d.setOnShowListener(x -> status.post(tick));
        d.show();
    }

    // ---------------------------------------------------------------- tests

    void setMagneticHeadingForTest(double deg) {
        magneticHeading = Heading.normalize(deg);
        shown = -1;
        noSensor.setVisibility(View.GONE);
        updateReading();
    }

    void setAccuracyForTest(int accuracy, float headingAccDeg) {
        magAccuracy = accuracy;
        headingAccuracyDeg = headingAccDeg;
        updateCalibration();
        updateReference();
    }

    float declinationForTest() {
        return declination;
    }
}
