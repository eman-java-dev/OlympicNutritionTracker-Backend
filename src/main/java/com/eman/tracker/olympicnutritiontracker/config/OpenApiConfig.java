package com.eman.tracker.olympicnutritiontracker.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.*;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.math.BigDecimal;
import java.util.*;

@Configuration
@Profile("!prod")
public class OpenApiConfig {
    private static final String JSON = "application/json";
    private static final String JWT = "bearerAuth";
    private static final String MEAL = "/api/nutrition-entries/meals";

    @Bean
    public OpenAPI apiInfo() {
        return new OpenAPI().info(new Info().title("Olympic Nutrition Tracker API").version("v1")
                .description("Se connecter via POST /api/auth/login. Copier la valeur token dans Authorize, sans le préfixe Bearer. "
                        + "Les lectures respectent le périmètre du compte. Les coachs interviennent sur leurs athlètes affectés."))
                .components(new Components().addSecuritySchemes(JWT, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                        .description("JWT délivré par l’API. Ne jamais le partager.")));
    }

    @Bean
    OpenApiCustomizer documentApi() {
        return api -> {
            schemas(api.getComponents());
            api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, op) -> {
                if (path.startsWith("/api/")) describe(path, method.name(), op);
            }));
        };
    }

    private static void describe(String path, String method, Operation op) {
        String group = path.split("/")[2];
        boolean auth = path.equals("/api/auth/login") || path.equals("/api/auth/register");
        boolean logout = path.equals("/api/auth/logout");
        boolean db = group.equals("db-check");
        boolean meal = path.equals(MEAL);
        boolean list = method.equals("GET") && !path.contains("{") && !db && !group.equals("auth");
        boolean session = path.equals("/api/auth/session");
        boolean staff = group.equals("consultations") || group.equals("nutrition-entries");
        String roles = auth ? "Public" : meal ? "ATHLETE avec profil lié"
                : (method.equals("GET") && !db) || logout ? "ADMIN, COACH, ATHLETE"
                : staff && !method.equals("DELETE") ? "ADMIN, COACH" : "ADMIN";
        String action = switch (method) {
            case "POST" -> "Créer";
            case "PUT" -> "Modifier";
            case "DELETE" -> "Supprimer";
            default -> list ? "Lister" : "Consulter";
        };
        op.setSummary(switch (path) {
            case "/api/auth/session" -> "Revalider le JWT et relire le rôle du compte";
            case "/api/auth/logout" -> "Révoquer la session jusqu’à son expiration";
            case MEAL -> "US-01 · Enregistrer mon repas";
            case "/api/auth/login" -> "Se connecter et obtenir un JWT";
            case "/api/auth/register" -> "Créer un compte ATHLETE sans profil lié";
            case "/api/db-check" -> "Vérifier la base locale";
            case "/api/coaches/{coachId}/athletes" -> "Consulter les athlètes visibles du coach";
            case "/api/athletes/{athleteId}/assign-coach/{coachId}" -> "Affecter un coach";
            default -> action + " · " + switch (group) {
                case "athletes" -> "athlètes";
                case "coaches" -> "coachs";
                case "consultations" -> "consultations";
                default -> "suivi nutritionnel";
            };
        });
        op.setDescription("Accès : " + roles + ". " + (meal
                ? "Plusieurs repas par jour possibles. Le serveur déduit l’athlète et calcule les kcal (4 × protéines + 4 × glucides + 9 × lipides, de 1 à 2 147 483 647). Omettre athleteId et calories. Les valeurs non nulles sont refusées."
                : group.equals("consultations") ? "Le coach agit sous son propre profil."
                : group.equals("coaches") && method.equals("DELETE") ? "Détache les athlètes et supprime les consultations liées." : ""));
        if (!auth) op.setSecurity(List.of(new SecurityRequirement().addList(JWT)));
        if (logout || session) {
            op.setParameters(null);
            op.setDescription("JWT valide requis. " + (logout
                    ? "Révocation du seul jeton présenté. Un nouvel usage retourne 401."
                    : "Identité et rôle du compte relus en base, sans renvoyer le jeton."));
        }
        if (list) {
            var parameters = new ArrayList<io.swagger.v3.oas.models.parameters.Parameter>();
            parameters.add(new QueryParameter().name("page").description("Première page = 0").schema(new IntegerSchema().minimum(BigDecimal.ZERO)));
            parameters.add(new QueryParameter().name("size").description("Taille de page").schema(new IntegerSchema().minimum(BigDecimal.ONE)));
            parameters.add(new QueryParameter().name("sort").description("Exemple : id,asc").schema(new StringSchema()));
            if (group.equals("coaches")) parameters.add(new QueryParameter().name("search").description("Nom partiel, sans distinction de casse").schema(new StringSchema()));
            if (group.equals("nutrition-entries")) parameters.add(new QueryParameter().name("athleteId").required(false).description("Filtre facultatif dans le périmètre autorisé").schema(new IntegerSchema().format("int64")));
            op.setParameters(parameters);
        }
        if (meal) op.getRequestBody().getContent().get(JSON).setExample(Map.of("date","2026-12-22",
                "notes","Riz et poulet","protein",20,"carbs",50,"fat",10));
        var responses = op.getResponses();
        responses.values().forEach(r -> {
            var content = r.getContent();
            if (content != null && content.containsKey("*/*")) content.addMediaType(db ? "text/plain" : JSON, content.remove("*/*"));
        });
        if (responses.containsKey("204")) responses.get("204").setContent(null);
        if (op.getRequestBody()!=null) error(op,415,"Format du corps non pris en charge. Envoyer du JSON.");
        if (op.getRequestBody()!=null) error(op,400,"Corps illisible ou données invalides");
        if (!path.endsWith("/register")) error(op,401,auth ? "Identifiants invalides" : "JWT absent, expiré ou invalide. Réponse éventuellement vide.");
        if (!auth && !session && !logout) error(op,403,"Rôle ou périmètre insuffisant. Réponse éventuellement vide.");
        if (path.contains("{") || (staff && method.equals("POST") && !meal)) error(op,404,"Ressource absente ou inaccessible");
        if (path.endsWith("/register")) error(op,409,"Nom déjà utilisé");
        if (group.equals("athletes") && method.equals("DELETE")) error(op,409,"Athlète lié à des enregistrements");
        if (db) responses.addApiResponse("503",new ApiResponse().description("Base indisponible")
                .content(new Content().addMediaType("text/plain",new MediaType().schema(new StringSchema()))));
        error(op,500,"Erreur interne, notamment si une contrainte de persistance non validée en amont échoue.");
    }

    private static void error(Operation op, int status, String description) {
        op.getResponses().addApiResponse(String.valueOf(status), new ApiResponse().description(description)
                .content(new Content().addMediaType(JSON, new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiError")))));
    }

    private static void schemas(Components c) {
        c.addSchemas("ApiError",new ObjectSchema().addProperty("timestamp",new StringSchema())
                .addProperty("status",new IntegerSchema()).addProperty("error",new StringSchema())
                .addProperty("message",new StringSchema()).addProperty("fields",new MapSchema().additionalProperties(new StringSchema())));
        var schemas = c.getSchemas();
        Map<String,Schema> meal = schemas.get("MealRequest").getProperties();
        meal.keySet().retainAll(Set.of("date","notes","protein","carbs","fat"));
        meal.get("date").setDescription("Date ISO, année de 1000 à 9999");
        meal.get("date").setPattern("^[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}$");
        for (String key : List.of("protein","carbs","fat"))
            meal.put(key,new IntegerSchema().minimum(BigDecimal.ZERO).maximum(BigDecimal.valueOf(999999999))
                    .description("Grammes entiers, sans décimales"));
        for (String name : List.of("LoginRequest","RegisterRequest","MealRequest","CoachRequest","ConsultationRequest")) {
            Map<String,Schema> props = schemas.get(name).getProperties();
            for (String key : List.of("username","password","notes","name","message")) {
                Schema p = props.get(key);
                if (p == null) continue;
                p.setPattern("\\S");
                if (p.getMinLength()==null || p.getMinLength()<1) p.setMinLength(1);
                if (key.equals("password")) {
                    p.setFormat("password");
                    p.setWriteOnly(true);
                    p.setDescription("72 octets UTF-8 maximum");
                    if (name.equals("RegisterRequest")) p.setMaxLength(72);
                }
            }
        }
        Schema scheduled = (Schema) schemas.get("ConsultationRequest").getProperties().get("scheduledAt");
        scheduled.setFormat(null);
        scheduled.setDescription("Date et heure locales ISO sans décalage, par exemple 2026-12-22T14:00:00");
        Schema returnedTime = (Schema) schemas.get("ConsultationResponse").getProperties().get("scheduledAt");
        returnedTime.setFormat(null);
        returnedTime.setDescription("Date et heure locales ISO sans décalage");
        Map<String,Schema> auth = schemas.get("AuthenticationResponse").getProperties();
        auth.get("role").setEnum(List.of("ATHLETE","COACH","ADMIN"));
        auth.get("token").setDescription("JWT à saisir dans Authorize, sans préfixe");
        Schema athlete = schemas.get("AthleteDto");
        athlete.setDescription("Nom non blanc (120 caractères maximum). Taille en cm, poids en kg, genre sur 10 caractères maximum. Contraintes de persistance.");
        athlete.setRequired(List.of("name"));
        Map<String,Schema> profile = athlete.getProperties();
        profile.get("name").setMinLength(1);
        profile.get("name").setMaxLength(120);
        profile.get("name").setPattern("\\S");
        profile.get("gender").setMaxLength(10);
        profile.get("height").setDescription("Taille en centimètres");
        profile.get("weight").setDescription("Poids en kilogrammes");
        Schema entries = schemas.get("NutritionEntryRequest");
        ((Schema) entries.getProperties().get("notes")).setMaxLength(300);
        entries.setRequired(List.of("athleteId","date"));
        entries.setDescription("Saisie du personnel. Date et athlète nécessaires à la persistance. Notes limitées à 300 caractères. Les calories sont saisies directement.");
    }
}
