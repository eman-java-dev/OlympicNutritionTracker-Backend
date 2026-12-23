package com.eman.tracker.olympicnutritiontracker.controller;

import com.eman.tracker.olympicnutritiontracker.dto.MealRequest;
import com.eman.tracker.olympicnutritiontracker.dto.NutritionEntryRequest;
import com.eman.tracker.olympicnutritiontracker.dto.NutritionEntryResponse;
import com.eman.tracker.olympicnutritiontracker.mapper.NutritionEntryMapper;
import com.eman.tracker.olympicnutritiontracker.service.NutritionEntryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/nutrition-entries")
public class NutritionEntryController {

    private final NutritionEntryService service;

    public NutritionEntryController(NutritionEntryService service) {
        this.service = service;
    }

    // يحدد نطاق الوصول السجلات التي يمكن لكل مستخدم قراءتها.
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','COACH','ATHLETE')")
    public Page<NutritionEntryResponse> list(Pageable pageable) {
        return service.list(pageable)
                .map(NutritionEntryMapper::toResponse);
    }

    @GetMapping(params = "athleteId")
    @PreAuthorize("hasAnyRole('ADMIN','COACH','ATHLETE')")
    public Page<NutritionEntryResponse> listByAthlete(
            @RequestParam Long athleteId,
            Pageable pageable
    ) {
        return service.listByAthlete(athleteId, pageable)
                .map(NutritionEntryMapper::toResponse);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','COACH','ATHLETE')")
    public NutritionEntryResponse get(@PathVariable Long id) {
        return NutritionEntryMapper.toResponse(service.get(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','COACH')")
    @ResponseStatus(HttpStatus.CREATED)
    public NutritionEntryResponse create(
            @Valid @RequestBody NutritionEntryRequest request
    ) {
        return NutritionEntryMapper.toResponse(
                service.create(request)
        );
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','COACH')")
    public NutritionEntryResponse update(
            @PathVariable Long id,
            @Valid @RequestBody NutritionEntryRequest request
    ) {
        return NutritionEntryMapper.toResponse(
                service.update(id, request)
        );
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    // تُسجّل الوجبة للرياضي المرتبط بالحساب الحالي.
    @PostMapping("/meals")
    @PreAuthorize("hasRole('ATHLETE')")
    @ResponseStatus(HttpStatus.CREATED)
    public NutritionEntryResponse registerMeal(@Valid @RequestBody MealRequest meal) {
        return NutritionEntryMapper.toResponse(service.registerMeal(meal));
    }
}
