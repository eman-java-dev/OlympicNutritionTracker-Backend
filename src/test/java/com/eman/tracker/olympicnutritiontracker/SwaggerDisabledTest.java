package com.eman.tracker.olympicnutritiontracker;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;
import java.net.URI;
import java.net.http.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1", "spring.jpa.hibernate.ddl-auto=create-drop",
    "app.cors.allowed-origins=http://localhost:4200", "jwt.secret=${random.value}${random.value}"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@ActiveProfiles("prod")
class SwaggerDisabledTest {
    @Test void noDocumentation(@LocalServerPort int port) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            for (String path : new String[]{"/v3/api-docs","/v3/api-docs/swagger-config","/swagger-ui/index.html","/swagger-ui.html"}) {
                var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
                assertEquals(404, client.send(request,HttpResponse.BodyHandlers.discarding()).statusCode(), path);
            }
        }
    }
}