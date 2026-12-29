package com.crschnick.pdxu.app.platform;

import com.crschnick.pdxu.app.util.ThreadHelper;

import java.awt.*;

public class PlatformAwtInit {

    private static Thread thread;
    private static volatile Throwable error;

    public static synchronized void initAsync() {
        if (thread != null) {
            return;
        }

        thread = ThreadHelper.createPlatformThread("awt init", true, () -> {
            try {
                // Weird fix to ensure that macOS quit operation works while in tray.
                // Maybe related to https://bugs.openjdk.org/browse/JDK-8318129 as it prints the same error if not
                // called
                GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
            } catch (Throwable t) {
                error = t;
            }
        });
        thread.start();
    }

    public static void initOrThrow() throws Throwable {
        initAsync();
        thread.join();
        if (error != null) {
            throw error;
        }
    }
}
