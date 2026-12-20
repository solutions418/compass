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

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/**
 * A compass rose that turns so its N points at north, under a fixed marker at
 * the top that shows which way the phone faces.
 */
public class CompassRoseView extends View {

    private final float dp;
    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private float heading;          // degrees, what the marker reads
    private float magneticOffset = Float.NaN; // where magnetic north sits on the card, or NaN

    private static final int NORTH = 0xFFFF5A4E;
    private static final int MARKER = 0xFFFF9500;
    private static final int MAG = 0xFF64B5F6;

    public CompassRoseView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeCap(Paint.Cap.ROUND);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        number.setTextAlign(Paint.Align.CENTER);
        number.setColor(0xFF90A4AE);
        marker.setColor(MARKER);
        setContentDescription(null);
    }

    /** The heading the marker shows (the card turns the other way). */
    public void setHeading(float deg) {
        if (deg != heading) {
            heading = deg;
            invalidate();
        }
    }

    public float getHeading() {
        return heading;
    }

    /**
     * When the card shows true north, magnetic north sits at the declination
     * (east positive); pass NaN to hide its mark.
     */
    public void setMagneticNorth(float declination) {
        magneticOffset = declination;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED) h = w;
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float r = Math.min(w, h) / 2f - 22 * dp;
        if (r > 0) face.setShader(new RadialGradient(w / 2f, h / 2f, r, 0xFF1C232C, 0xFF0E1217, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2, cy = h / 2;
        float r = Math.min(w, h) / 2 - 22 * dp;   // room above for the marker
        if (r <= 0) return;

        // fixed marker at the top: a triangle pointing down at the card, and a lubber line
        path.reset();
        float tip = cy - r - 3 * dp;
        path.moveTo(cx, tip);
        path.lineTo(cx - 11 * dp, tip - 17 * dp);
        path.lineTo(cx + 11 * dp, tip - 17 * dp);
        path.close();
        canvas.drawPath(path, marker);

        // face
        canvas.drawCircle(cx, cy, r, face);
        ring.setColor(0xFF3A4652);
        ring.setStrokeWidth(2 * dp);
        canvas.drawCircle(cx, cy, r, ring);

        canvas.save();
        canvas.rotate(-heading, cx, cy);

        // degree ticks every 2°, longer every 10°, longest at 30°
        for (int d = 0; d < 360; d += 2) {
            float len;
            if (d % 30 == 0) {
                len = 16 * dp;
                tick.setStrokeWidth(2.4f * dp);
                tick.setColor(d == 0 ? NORTH : 0xFFECEFF1);
            } else if (d % 10 == 0) {
                len = 11 * dp;
                tick.setStrokeWidth(1.8f * dp);
                tick.setColor(0xFFB0BEC5);
            } else {
                len = 6 * dp;
                tick.setStrokeWidth(1.1f * dp);
                tick.setColor(0xFF607080);
            }
            canvas.save();
            canvas.rotate(d, cx, cy);
            canvas.drawLine(cx, cy - r + 3 * dp, cx, cy - r + 3 * dp + len, tick);
            canvas.restore();
        }

        // degree numbers every 30° (cardinal points get letters instead)
        number.setTextSize(13 * dp);
        for (int d = 30; d < 360; d += 30) {
            if (d % 90 == 0) continue;
            canvas.save();
            canvas.rotate(d, cx, cy);
            canvas.drawText(Integer.toString(d), cx, cy - r + 34 * dp, number);
            canvas.restore();
        }

        // cardinal and intercardinal letters
        String[] cards = {"N", "E", "S", "W"};
        label.setTextSize(30 * dp);
        for (int i = 0; i < 4; i++) {
            canvas.save();
            canvas.rotate(i * 90, cx, cy);
            label.setColor(i == 0 ? NORTH : 0xFFECEFF1);
            canvas.drawText(cards[i], cx, cy - r + 50 * dp, label);
            canvas.restore();
        }
        String[] inter = {"NE", "SE", "SW", "NW"};
        label.setTextSize(15 * dp);
        label.setColor(0xFFB0BEC5);
        for (int i = 0; i < 4; i++) {
            canvas.save();
            canvas.rotate(45 + i * 90, cx, cy);
            canvas.drawText(inter[i], cx, cy - r + 36 * dp, label);
            canvas.restore();
        }

        // the star: 8 points, the long ones at N/E/S/W, north in red
        float big = r - 62 * dp, small = big * 0.55f, waist = big * 0.13f;
        for (int i = 0; i < 8; i++) {
            boolean cardinal = i % 2 == 0;
            float len = cardinal ? big : small;
            float wv = cardinal ? waist : waist * 0.8f;
            canvas.save();
            canvas.rotate(i * 45, cx, cy);
            // two halves of each point, lit and shaded
            int lit, dark;
            if (i == 0) {
                lit = NORTH;
                dark = 0xFFB83A30;
            } else if (cardinal) {
                lit = 0xFFE3E8EC;
                dark = 0xFF8A97A3;
            } else {
                lit = 0xFF8A97A3;
                dark = 0xFF55616C;
            }
            path.reset();
            path.moveTo(cx, cy - len);
            path.lineTo(cx - wv, cy - wv);
            path.lineTo(cx, cy);
            path.close();
            fill.setColor(lit);
            canvas.drawPath(path, fill);
            path.reset();
            path.moveTo(cx, cy - len);
            path.lineTo(cx + wv, cy - wv);
            path.lineTo(cx, cy);
            path.close();
            fill.setColor(dark);
            canvas.drawPath(path, fill);
            canvas.restore();
        }
        fill.setColor(0xFF0E1217);
        canvas.drawCircle(cx, cy, 5 * dp, fill);
        fill.setColor(MARKER);
        canvas.drawCircle(cx, cy, 2.5f * dp, fill);

        // magnetic north mark, just outside the ring
        if (!Float.isNaN(magneticOffset) && Math.abs(magneticOffset) >= 0.5f) {
            canvas.save();
            canvas.rotate(magneticOffset, cx, cy);
            path.reset();
            float y = cy - r - 1 * dp;
            path.moveTo(cx, y);
            path.lineTo(cx - 5 * dp, y - 9 * dp);
            path.lineTo(cx + 5 * dp, y - 9 * dp);
            path.close();
            fill.setColor(MAG);
            canvas.drawPath(path, fill);
            canvas.restore();
        }
        canvas.restore();

        // a thin lubber line over the card under the marker
        tick.setColor(MARKER);
        tick.setStrokeWidth(2 * dp);
        canvas.drawLine(cx, cy - r + 1 * dp, cx, cy - r + 20 * dp, tick);
    }
}
