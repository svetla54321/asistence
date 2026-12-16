package com.example.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/** Starts the full application context so the integration step always runs at least one test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "assistant.llm.provider=fake")
class ApplicationContextIT {

    @Autowired
    ApplicationContext context;

    @LocalServerPort
    int port;

    @Test
    void contextStarts() {
        assertThat(context.getBeansOfType(AssistantApplication.class)).hasSize(1);
    }

    @Test
    void infoShowsFakeProvider() throws Exception {
        String body = get(port, "/actuator/info");
        assertThat(body)
                .contains("\"provider\":\"fake\"")
                .contains("fake-chat-v1")
                .contains("fake-embedding-v1");
    }

    /** Profile local supplies the fake provider itself, no property needed. */
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("local")
    class LocalProfile {

        @LocalServerPort
        int localPort;

        @Test
        void localProfileStartsWithFakeAndHealthIsUp() throws Exception {
            assertThat(get(localPort, "/actuator/health")).contains("\"status\":\"UP\"");
        }
    }

    private static String get(int port, String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString()).body();
        }
    }
}
