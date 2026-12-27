package com.eman.tracker.olympicnutritiontracker;

import com.eman.tracker.olympicnutritiontracker.config.JwtService;
import com.eman.tracker.olympicnutritiontracker.model.Athlete;
import com.eman.tracker.olympicnutritiontracker.model.Coach;
import com.eman.tracker.olympicnutritiontracker.model.Consultation;
import com.eman.tracker.olympicnutritiontracker.model.NutritionEntry;
import com.eman.tracker.olympicnutritiontracker.model.Role;
import com.eman.tracker.olympicnutritiontracker.model.User;
import com.eman.tracker.olympicnutritiontracker.repository.AthleteRepository;
import com.eman.tracker.olympicnutritiontracker.repository.CoachRepository;
import com.eman.tracker.olympicnutritiontracker.repository.ConsultationRepository;
import com.eman.tracker.olympicnutritiontracker.repository.NutritionEntryRepository;
import com.eman.tracker.olympicnutritiontracker.repository.UserRepository;
import com.eman.tracker.olympicnutritiontracker.service.CustomUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@BackendIntegrationTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Transactional
class ApiSecurityTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired CoachRepository coaches;
    @Autowired AthleteRepository athletes;
    @Autowired NutritionEntryRepository entries;
    @Autowired ConsultationRepository consultations;
    @Autowired CustomUserDetailsService userDetails;
    @Autowired PasswordEncoder encoder;
    @Autowired JwtService jwt;

    private final String testPassword = UUID.randomUUID().toString();

    @Test
    void sessionOperationsRequireBearerAuthenticationInTheContract() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/auth/session'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/auth/session'].get.parameters").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.responses['401']").exists());
    }

    @Test
    void logoutRevokesOnlyThePresentedSessionAndRejectsItsReplay() throws Exception {
        account("shared-device", Role.ATHLETE, null, null);
        String first = bearer("shared-device");
        String second = bearer("shared-device");
        assertThat(first).isNotEqualTo(second);
        mvc.perform(get("/api/auth/session")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/logout")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/session").header(HttpHeaders.AUTHORIZATION, first))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("shared-device"))
                .andExpect(jsonPath("$.role").value("ATHLETE")).andExpect(jsonPath("$.token").doesNotExist());
        mvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, first))
                .andExpect(status().isNoContent());
        for (String endpoint : new String[]{"/api/auth/session", "/api/athletes", "/api/nutrition-entries"}) {
            mvc.perform(get(endpoint).header(HttpHeaders.AUTHORIZATION, first))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/auth/session").header(HttpHeaders.AUTHORIZATION, second))
                .andExpect(status().isOk());
    }

    @Test
    void registrationAlwaysStoresAnAthleteAndKeepsTheResponseContract() throws Exception {
        for (Role requestedRole : new Role[] {Role.ADMIN, Role.COACH}) {
            String username = "signup-" + requestedRole.name();
            mvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username":"%s","password":"%s","role":"%s"}
                                    """.formatted(username, testPassword, requestedRole)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andExpect(jsonPath("$.username").value(username))
                    .andExpect(jsonPath("$.role").value("ATHLETE"));

            User saved = users.findByUsername(username).orElseThrow();
            assertThat(saved.getRole()).isEqualTo(Role.ATHLETE);
            assertThat(encoder.matches(testPassword, saved.getPassword())).isTrue();
            assertThat(saved.getAthleteProfileId()).isNull();
            mvc.perform(get("/api/athletes").header(HttpHeaders.AUTHORIZATION, bearer(username)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }
    }

    @Test
    void loginReturnsTheDatabaseRoleForEveryRole() throws Exception {
        for (Role role : Role.values()) {
            String username = "login-" + role.name();
            account(username, role, null, null);
            mvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username":"%s","password":"%s","role":"ADMIN"}
                                    """.formatted(username, testPassword)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andExpect(jsonPath("$.username").value(username))
                    .andExpect(jsonPath("$.role").value(role.name()));
        }
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"login-ADMIN","password":"%s"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void protectedRoutesRejectMissingInvalidAndDeletedAccountTokens() throws Exception {
        mvc.perform(get("/api/athletes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/athletes").header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized());

        User removed = account("removed-account", Role.ADMIN, null, null);
        String authorization = bearer(removed.getUsername());
        users.delete(removed);
        users.flush();
        mvc.perform(get("/api/athletes").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void athleteReadsOnlyOwnRecordsAndCannotUseStaffWriteEndpoints() throws Exception {
        Coach coach = coach("Assigned coach");
        Athlete owner = athlete("Owner", coach);
        Athlete other = athlete("Other", coach);
        entry(owner);
        NutritionEntry otherEntry = entry(other);
        consultation(owner, coach);
        Consultation otherConsultation = consultation(other, coach);
        account("athlete-account", Role.ATHLETE, owner.getId(), null);
        String authorization = bearer("athlete-account");

        for (String path : new String[] {"/api/athletes", "/api/nutrition-entries", "/api/consultations"}) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }
        mvc.perform(get("/api/coaches/{id}/athletes", coach.getId())
                        .header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/nutrition-entries").param("athleteId", other.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/athletes/{id}", other.getId()).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/nutrition-entries/{id}", otherEntry.getId())
                        .header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/consultations/{id}", otherConsultation.getId())
                        .header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/nutrition-entries").header(HttpHeaders.AUTHORIZATION, authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(entryRequest(owner)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/db-check").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isForbidden());
    }

    @Test
    void coachWritesStayWithinAssignmentsAndAdminRetainsFullAccess() throws Exception {
        Coach assigned = coach("Coach one");
        Coach outside = coach("Coach two");
        Athlete owned = athlete("Assigned athlete", assigned);
        Athlete other = athlete("Other athlete", outside);
        NutritionEntry ownEntry = entry(owned);
        NutritionEntry otherEntry = entry(other);
        Consultation ownConsultation = consultation(owned, assigned);
        Consultation otherConsultation = consultation(other, outside);
        account("coach-account", Role.COACH, null, assigned.getId());
        account("admin-account", Role.ADMIN, null, null);
        String coachBearer = bearer("coach-account");
        String adminBearer = bearer("admin-account");

        mvc.perform(put("/api/nutrition-entries/{id}", ownEntry.getId())
                        .header(HttpHeaders.AUTHORIZATION, coachBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(entryRequest(owned)))
                .andExpect(status().isOk());
        mvc.perform(put("/api/nutrition-entries/{id}", ownEntry.getId())
                        .header(HttpHeaders.AUTHORIZATION, coachBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(entryRequest(other)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/nutrition-entries/{id}", otherEntry.getId())
                        .header(HttpHeaders.AUTHORIZATION, coachBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(entryRequest(owned)))
                .andExpect(status().isNotFound());

        mvc.perform(put("/api/consultations/{id}", ownConsultation.getId())
                        .header(HttpHeaders.AUTHORIZATION, coachBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(consultationRequest(owned, assigned)))
                .andExpect(status().isOk());
        mvc.perform(put("/api/consultations/{id}", ownConsultation.getId())
                        .header(HttpHeaders.AUTHORIZATION, coachBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(consultationRequest(owned, outside)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/consultations").header(HttpHeaders.AUTHORIZATION, coachBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(consultationRequest(other, assigned)))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/consultations/{id}", ownConsultation.getId())
                        .header(HttpHeaders.AUTHORIZATION, coachBearer))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/nutrition-entries").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(put("/api/consultations/{id}", otherConsultation.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(consultationRequest(owned, assigned)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/db-check").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk());
    }

    @Test
    void corsPreflightAllowsConfiguredAngularOrigin() throws Exception {
        mvc.perform(options("/api/athletes")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"));
        mvc.perform(options("/api/athletes")
                        .header(HttpHeaders.ORIGIN, "https://unlisted.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateUpdateSearchAndDeleteACoach() throws Exception {
        account("directory-admin", Role.ADMIN, null, null);
        String admin = bearer("directory-admin");
        String payload = """
                {"name":"Maya","specialty":"Sprint","email":"maya@example.org","phone":"0102030405"}
                """;
        mvc.perform(post("/api/coaches").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.specialty").value("Sprint"));
        Long id = coaches.findByNameContainingIgnoreCase("maya").getFirst().getId();
        mvc.perform(put("/api/coaches/{id}", id).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(payload.replace("Sprint", "Swimming")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.specialty").value("Swimming"));
        coach("Other");
        mvc.perform(get("/api/coaches").param("search", " MAY ").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Maya"));
        mvc.perform(delete("/api/coaches/{id}", id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/coaches/{id}", id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidAndUnauthorizedCoachWritesLeaveDirectoryUnchanged() throws Exception {
        account("admin-validation", Role.ADMIN, null, null);
        account("reader", Role.ATHLETE, null, null);
        long before = coaches.count();
        mvc.perform(post("/api/coaches").header(HttpHeaders.AUTHORIZATION, bearer("admin-validation"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \",\"email\":\"invalid\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/coaches").header(HttpHeaders.AUTHORIZATION, bearer("reader"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"New coach\"}"))
                .andExpect(status().isForbidden());
        assertThat(coaches.count()).isEqualTo(before);
    }

    @Test
    void athleteMeasurementsAreConvertedToBmiAndRecomputedOnUpdate() throws Exception {
        account("profile-admin", Role.ADMIN, null, null);
        String admin = bearer("profile-admin");
        String payload = """
                {"name":"Sam","gender":"F","age":25,"height":200,"weight":80}
                """;
        mvc.perform(post("/api/athletes").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.bmi").value(20.0));
        Long id = athletes.findAll().stream().filter(a -> "Sam".equals(a.getName()))
                .findFirst().orElseThrow().getId();
        mvc.perform(put("/api/athletes/{id}", id).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(payload.replace("80", "84")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bmi").value(21.0));
        mvc.perform(get("/api/athletes/{id}", id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.weight").value(84.0))
                .andExpect(jsonPath("$.age").value(25)).andExpect(jsonPath("$.gender").value("F"));
        mvc.perform(delete("/api/athletes/{id}", id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/athletes/{id}", id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void reassignmentUpdatesCoachRosterAndUnknownCoachDoesNotReplaceIt() throws Exception {
        account("assignment-admin", Role.ADMIN, null, null);
        String admin = bearer("assignment-admin");
        Coach previous = coach("Previous");
        Coach next = coach("Next");
        Athlete athlete = athlete("Robin", previous);
        String path = "/api/athletes/{id}/assign-coach/{coach}";
        mvc.perform(put(path, athlete.getId(), next.getId()).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk());
        mvc.perform(put(path, athlete.getId(), Long.MAX_VALUE).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/coaches/{id}/athletes", previous.getId()).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/coaches/{id}/athletes", next.getId()).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(athlete.getId()))
                .andExpect(jsonPath("$[0].name").value("Robin"));
    }


    private static final String MEALS = "/api/nutrition-entries/meals";
    private static final String MEAL = """
            {"date":"2026-12-22","notes":" Riz ","protein":20,"carbs":50,"fat":10}
            """;

    @Test
    void multipleMealsBelongOnlyToTheAuthenticatedAthlete() throws Exception {
        Athlete owner = athlete("Robin", coach("Assigned"));
        account("eater", Role.ATHLETE, owner.getId(), null);
        account("other", Role.ATHLETE, athlete("Alex", coach("Other")).getId(), null);
        String token = bearer("eater");
        long count = entries.count();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(MEALS).header(HttpHeaders.AUTHORIZATION, token)
                            .contentType(MediaType.APPLICATION_JSON).content(MEAL))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.calories").value(370))
                    .andExpect(jsonPath("$.notes").value("Riz"))
                    .andExpect(jsonPath("$.athleteId").value(owner.getId().intValue()));
        }
        assertThat(entries.count()).isEqualTo(count + 2);
        mvc.perform(get("/api/nutrition-entries").header(HttpHeaders.AUTHORIZATION, bearer("other")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void rejectsForgedAndInvalidMealsWithoutWriting() throws Exception {
        account("valid", Role.ATHLETE, athlete("Robin", coach("Assigned")).getId(), null);
        String token = bearer("valid");
        long count = entries.count();
        for (String invalid : new String[] {
                MEAL.replace("{", "{\"athleteId\":123,"),
                MEAL.replace("{", "{\"calories\":1,"),
                MEAL.replace("Riz", " "), MEAL.replace("Riz", "a".repeat(301)),
                MEAL.replace(":20", ":-1"), MEAL.replace(":20", ":null"),
                MEAL.replace(":50", ":1.5"), MEAL.replace(":10", ":999999999"),
                MEAL.replace("2026", "0900"), MEAL.replace("2026-12-22", "2026-02-30"),
                MEAL.replace(":20", ":0").replace(":50", ":0").replace(":10", ":0")}) {
            mvc.perform(post(MEALS).header(HttpHeaders.AUTHORIZATION, token)
                            .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
        assertThat(entries.count()).isEqualTo(count);
    }

    @Test
    void mealsRequireAnAuthenticatedLinkedAthlete() throws Exception {
        mvc.perform(post(MEALS).contentType(MediaType.APPLICATION_JSON).content(MEAL))
                .andExpect(status().is4xxClientError());
        for (Role role : Role.values()) {
            String name = "unlinked-" + role;
            account(name, role, null, null);
            mvc.perform(post(MEALS).header(HttpHeaders.AUTHORIZATION, bearer(name))
                            .contentType(MediaType.APPLICATION_JSON).content(MEAL))
                    .andExpect(status().isForbidden());
        }
    }

    private User account(String username, Role role, Long athleteId, Long coachId) {
        return users.save(User.builder().username(username).role(role)
                .password(encoder.encode(testPassword)).athleteProfileId(athleteId).coachProfileId(coachId).build());
    }

    private String bearer(String username) {
        return "Bearer " + jwt.generateToken(userDetails.loadUserByUsername(username));
    }

    private Coach coach(String name) {
        Coach coach = new Coach();
        coach.setName(name);
        return coaches.save(coach);
    }

    private Athlete athlete(String name, Coach coach) {
        Athlete athlete = new Athlete();
        athlete.setName(name);
        athlete.setCoach(coach);
        return athletes.save(athlete);
    }

    private NutritionEntry entry(Athlete athlete) {
        NutritionEntry entry = new NutritionEntry();
        entry.setAthlete(athlete);
        entry.setDate(LocalDate.now());
        return entries.save(entry);
    }

    private Consultation consultation(Athlete athlete, Coach coach) {
        Consultation consultation = new Consultation();
        consultation.setAthlete(athlete);
        consultation.setCoach(coach);
        consultation.setMessage("Appointment");
        consultation.setScheduledAt(LocalDateTime.now().plusDays(1));
        return consultations.save(consultation);
    }

    private static String entryRequest(Athlete athlete) {
        return """
                {"athleteId":%d,"date":"%s","calories":2000,"protein":100,"carbs":200,"fat":60}
                """.formatted(athlete.getId(), LocalDate.now());
    }

    private static String consultationRequest(Athlete athlete, Coach coach) {
        return """
                {"athleteId":%d,"coachId":%d,"scheduledAt":"%s","message":"Appointment"}
                """.formatted(athlete.getId(), coach.getId(), LocalDateTime.now().plusDays(1));
    }
}
