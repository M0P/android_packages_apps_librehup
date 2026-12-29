// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only
package org.halogenos.librehup.compat;

import android.location.Location;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class LegacyLocationDelivery implements Runnable {
    private static final String TAG = "LibreHup";

    private final Object hardware;
    private final double latitude;
    private final double longitude;
    private final double accuracy;
    private final double heading;
    private final double speed;
    private final double altitude;

    private LegacyLocationDelivery(
        Object hardware,
        double latitude,
        double longitude,
        double accuracy,
        double heading,
        double speed,
        double altitude
    ) {
        this.hardware = hardware;
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracy = accuracy;
        this.heading = heading;
        this.speed = speed;
        this.altitude = altitude;
    }

    public static void post(
        Object templatedApps,
        double latitude,
        double longitude,
        double accuracy,
        double heading,
        double speed,
        double altitude
    ) throws Exception {
        Object handler = field(templatedApps.getClass(), "handler").get(templatedApps);
        Object hardware = field(templatedApps.getClass(), "hardware").get(templatedApps);
        if (!(handler instanceof Handler)) {
            throw new IllegalStateException("TemplatedApps.handler is not a Handler");
        }
        if (hardware == null) {
            throw new IllegalStateException("TemplatedApps.hardware is null");
        }
        Runnable delivery = new LegacyLocationDelivery(
            hardware,
            latitude,
            longitude,
            accuracy,
            heading,
            speed,
            altitude
        );
        if (!((Handler) handler).post(delivery)) {
            throw new IllegalStateException("the templated apps handler rejected the location");
        }
    }

    @Override
    public void run() {
        try {
            Class<?> hardwareClass = hardware.getClass();
            Field locationField = field(hardwareClass, "location");
            Class<?> measuredClass = locationField.getType();
            Constructor<?> measuredConstructor = measuredClass.getDeclaredConstructor(
                Object.class,
                long.class
            );
            measuredConstructor.setAccessible(true);
            long now = SystemClock.elapsedRealtime();
            Location fix = new Location("vehicle");
            fix.setLatitude(latitude);
            fix.setLongitude(longitude);
            if (!Double.isNaN(accuracy)) {
                fix.setAccuracy((float) accuracy);
            }
            if (!Double.isNaN(heading)) {
                fix.setBearing((float) heading);
            }
            if (!Double.isNaN(speed)) {
                fix.setSpeed((float) speed);
            }
            if (!Double.isNaN(altitude)) {
                fix.setAltitude(altitude);
            }
            fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            fix.setTime(System.currentTimeMillis());
            Object measured = measuredConstructor.newInstance(fix, now);
            locationField.setAccessible(true);
            locationField.set(hardware, measured);
            Class<?> readingClass = Class.forName(
                "org.halogenos.librehup.VehicleReading",
                false,
                hardwareClass.getClassLoader()
            );
            Object reading = readingClass.getDeclaredField("Location").get(null);
            Method publish = hardwareClass.getDeclaredMethod("publish", readingClass);
            publish.setAccessible(true);
            publish.invoke(hardware, reading);
        } catch (Throwable failure) {
            Log.w(TAG, "legacy vehicle location failed", failure);
        }
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException missing) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
