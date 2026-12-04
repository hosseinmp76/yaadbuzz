package com.yaadbuzz.rest;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.junit.QuarkusTest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

@QuarkusTest
class AgentDiscoveryResourceTest {

    @Test
    void advertisesTheRestApiAndDocumentsAuthenticationWithoutAnMcpTransport() throws Exception {
        given().accept("application/linkset+json")
                .get("/.well-known/api-catalog").then().statusCode(200)
                .header("Content-Type", containsString("application/linkset+json"))
                .header("Content-Type", containsString("https://www.rfc-editor.org/info/rfc9727"))
                .body("linkset[0].item[0].href", endsWith("/api/teams"))
                .body("linkset[1].'service-desc'[0].href", endsWith("/q/openapi?format=json"))
                .body("linkset[1].describedby[0].href", endsWith("/agent-guide.md"));

        given().get("/q/openapi?format=json").then().statusCode(200)
                .contentType(containsString("json"))
                .body("paths.containsKey('/api/teams/{id}/yearbook/outline')", equalTo(true));

        String guide = given().get("/agent-guide.md").then().statusCode(200)
                .contentType(containsString("text/markdown"))
                .body(containsString("yaadbuzz_team_yearbook_outline"))
                .extract().asString();
        String digest = given().get("/.well-known/agent-skills/index.json").then().statusCode(200)
                .extract().path("skills.find { it.name == 'yaadbuzz-workflows' }.sha256");
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(guide.getBytes(StandardCharsets.UTF_8))), digest);
        given().get("/llms.txt").then().statusCode(200)
                .contentType(containsString("text/plain"))
                .body(containsString("/agent-guide.md"));
        given().get("/auth.md").then().statusCode(200).body(containsString("/api/auth/refresh"));
        given().get("/.well-known/mcp/server-card.json").then().statusCode(200)
                .body("available", equalTo(false))
                .body("transport", nullValue());
    }

    @Test
    void publishesMarkdownWhenItIsPreferredOverHtml() {
        given().accept("text/html;q=0.2, text/markdown; q=0.8")
                .get("/").then().statusCode(200)
                .contentType(containsString("text/markdown"))
                .header("Vary", containsString("Accept"))
                .body(containsString("/agent-guide.md"));
    }
}
