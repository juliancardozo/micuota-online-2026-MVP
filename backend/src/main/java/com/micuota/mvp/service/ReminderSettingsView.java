package com.micuota.mvp.service;

import com.micuota.mvp.domain.ReminderFrequency;

public record ReminderSettingsView(
    boolean enabled,
    ReminderFrequency frequency,
    boolean overdue,
    boolean pending,
    boolean failed,
    int maxPerCharge
) {
}
