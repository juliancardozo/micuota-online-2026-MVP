package com.micuota.mvp.service;

import com.micuota.mvp.domain.ReminderFrequency;
import jakarta.validation.constraints.NotNull;

public record UpdateReminderSettingsRequest(
    @NotNull Boolean enabled,
    @NotNull ReminderFrequency frequency,
    @NotNull Boolean overdue,
    @NotNull Boolean pending,
    @NotNull Boolean failed
) {
}
