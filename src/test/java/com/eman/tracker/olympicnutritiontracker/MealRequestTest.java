package com.eman.tracker.olympicnutritiontracker;

import com.eman.tracker.olympicnutritiontracker.dto.MealRequest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class MealRequestTest {
    @ParameterizedTest
    @CsvSource({"1,0,0,4", "0,1,0,4", "0,0,1,9", "20,50,10,370"})
    void estimatesEnergyInKcal(BigDecimal protein, BigDecimal carbs, BigDecimal fat, long expected) {
        var meal = new MealRequest(LocalDate.now(), "Test", protein, carbs, fat, null, null);
        assertThat(meal.estimatedCalories()).isEqualTo(expected);
    }
}