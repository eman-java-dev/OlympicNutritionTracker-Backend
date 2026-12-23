package com.eman.tracker.olympicnutritiontracker.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public record MealRequest(
        @NotNull LocalDate date,
        @NotBlank @Size(max = 300) String notes,
        @NotNull @PositiveOrZero @Digits(integer = 9, fraction = 0) BigDecimal protein,
        @NotNull @PositiveOrZero @Digits(integer = 9, fraction = 0) BigDecimal carbs,
        @NotNull @PositiveOrZero @Digits(integer = 9, fraction = 0) BigDecimal fat,
        @Null Long athleteId,
        @Null Integer calories) {

    @AssertTrue
    public boolean isDateInRange() {
        return date == null || (date.getYear() >= 1000 && date.getYear() <= 9999);
    }

    @AssertTrue
    public boolean isEnergyInRange() {
        if (protein == null || carbs == null || fat == null) return true;
        try {
            long kcal = estimatedCalories();
            return kcal > 0 && kcal <= Integer.MAX_VALUE;
        } catch (ArithmeticException invalidGrams) {
            return false;
        }
    }

    public long estimatedCalories() {
        return 4L * protein.intValueExact() + 4L * carbs.intValueExact() + 9L * fat.intValueExact();
    }
}