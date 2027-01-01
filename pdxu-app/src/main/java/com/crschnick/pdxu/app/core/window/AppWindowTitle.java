package com.crschnick.pdxu.app.core.window;

import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.core.AppNames;
import com.crschnick.pdxu.app.core.AppProperties;
import com.crschnick.pdxu.app.platform.GlobalStringProperty;
import com.crschnick.pdxu.app.update.AppDistributionType;

import javafx.beans.property.StringProperty;

import lombok.Getter;

public class AppWindowTitle {

    // Changed by the update check, which runs on background threads
    @Getter
    private static final StringProperty title = new GlobalStringProperty(createTitle());

    public static void init() {
        var l = AppI18n.activeLanguage();
        l.subscribe(ignored -> {
            update();
        });

        if (AppDistributionType.get() != AppDistributionType.UNKNOWN) {
            var u = AppDistributionType.get().getUpdateHandler().getLastUpdateCheckResult();
            u.subscribe(ignored -> {
                update();
            });
        }
    }

    // Synchronized so that a concurrent update can't overwrite the title with an outdated one
    private static synchronized void update() {
        title.setValue(createTitle());
    }

    private static String createTitle() {
        var base = String.format(
                AppNames.ofMain().getName() + " (%s)", AppProperties.get().getVersion());
        var dist = AppDistributionType.get();
        if (dist != AppDistributionType.UNKNOWN) {
            var u = dist.getUpdateHandler().getLastUpdateCheckResult();
            var suffix = u.getValue() != null
                    ? " " + AppI18n.get("updateReadyTitle", u.getValue().getVersion())
                    : "";
            return base + suffix;
        } else {
            return base;
        }
    }
}
