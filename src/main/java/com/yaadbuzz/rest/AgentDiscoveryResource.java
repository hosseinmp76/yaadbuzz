package com.yaadbuzz.rest;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Agent / AI discovery documents so crawlers don't get Quinoa SPA soft-404 HTML.
 */
@Path("/")
@Tag(name = "Agent discovery")
@PermitAll
public class AgentDiscoveryResource {

    private static final String LINKSET_JSON = "application/linkset+json";
    private static final String CATALOG_PROFILE = LINKSET_JSON + ";profile=\"https://www.rfc-editor.org/info/rfc9727\"";
    private static final String MARKDOWN = "text/markdown; charset=UTF-8";

    @ConfigProperty(name = "yaadbuzz.public-url", defaultValue = "https://yaadbuzz.ir")
    String publicUrl;

    @ConfigProperty(name = "quarkus.application.version", defaultValue = "1.0.0-SNAPSHOT")
    String appVersion;

    private String base() {
        return publicUrl.replaceAll("/$", "");
    }

    @GET
    @Path(".well-known/api-catalog")
    @Produces({LINKSET_JSON, MediaType.APPLICATION_JSON})
    @Operation(summary = "RFC 9727 API catalog")
    public Response apiCatalog() {
        String b = base();
        Map<String, Object> catalog = Map.of(
                "anchor", b + "/.well-known/api-catalog",
                "item", List.of(Map.of("href", b + "/api/teams", "type", "application/json",
                        "title", "Yaadbuzz REST API")));
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("anchor", b + "/api/teams");
        entry.put("service-desc", List.of(Map.of(
                "href", b + "/q/openapi?format=json",
                "type", "application/json"
        )));
        entry.put("service-doc", List.of(Map.of(
                "href", b + "/q/swagger-ui",
                "type", "text/html"
        )));
        entry.put("status", List.of(Map.of(
                "href", b + "/q/health",
                "type", "application/json"
        )));
        entry.put("describedby", List.of(Map.of(
                "href", b + "/agent-guide.md",
                "type", "text/markdown"
        )));
        Map<String, Object> body = Map.of("linkset", List.of(catalog, entry));
        return Response.ok(body)
                .type(CATALOG_PROFILE)
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    @GET
    @Path(".well-known/agent-skills/index.json")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Agent Skills discovery index")
    public Response agentSkills() {
        String b = base();
        List<Map<String, Object>> skills = List.of(
                skill("yaadbuzz-overview", "skill", "What Yaadbuzz is and public URLs", b + "/about", null),
                skill("yaadbuzz-workflows", "skill", "Read and contribute to a team yearbook", b + "/agent-guide.md",
                        agentGuide()),
                skill("yaadbuzz-auth", "skill", "How agents authenticate and refresh tokens", b + "/auth.md",
                        authMarkdown()),
                skill("yaadbuzz-openapi", "api", "REST OpenAPI for auth, media, and yearbook domain APIs",
                        b + "/q/openapi?format=json", null),
                skill("yaadbuzz-source", "skill", "AGPL corresponding source offer", b + "/source", null)
        );
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("$schema", "https://agentskills.io/schemas/discovery/v0.2.0.json");
        body.put("skills", skills);
        return Response.ok(body)
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    @GET
    @Path(".well-known/mcp/server-card.json")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "MCP server card (HTTP APIs; no dedicated MCP transport yet)")
    public Response mcpServerCard() {
        String b = base();
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("serverInfo", Map.of(
                "name", "yaadbuzz",
                "title", "Yaadbuzz",
                "version", appVersion
        ));
        card.put("description",
                "Yaadbuzz does not expose a Model Context Protocol transport yet. "
                        + "Agents should use REST under /api (auth, media, and yearbook domain). "
                        + "See OpenAPI and auth.md.");
        card.put("available", false);
        card.put("capabilities", Map.of(
                "tools", false,
                "resources", false,
                "prompts", false
        ));
        card.put("related", Map.of(
                "apiCatalog", b + "/.well-known/api-catalog",
                "auth", b + "/auth.md",
                "guide", b + "/agent-guide.md",
                "openapi", b + "/q/openapi?format=json"
        ));
        return Response.ok(card)
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    @GET
    @Path(".well-known/oauth-protected-resource")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Protected resource metadata (JWT bearer; not a full OAuth AS)")
    public Response oauthProtectedResource() {
        String b = base();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resource", b + "/");
        body.put("resource_name", "Yaadbuzz API");
        body.put("bearer_methods_supported", List.of("header"));
        body.put("authorization_servers", List.of());
        body.put("resource_documentation", b + "/auth.md");
        return Response.ok(body)
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    @GET
    @Path(".well-known/jwks.json")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Public JWKS placeholder note — JWT signed with app PEM keys")
    public Response jwks() {
        // SmallRye JWT uses PEM files, not a JWKS endpoint today.
        Map<String, Object> body = Map.of(
                "keys", List.of(),
                "note", "Yaadbuzz issues JWTs signed with server PEM keys. Obtain tokens via POST /api/auth/login. See /auth.md."
        );
        return Response.ok(body).header("Cache-Control", "public, max-age=3600").build();
    }

    @GET
    @Path(".well-known/http-message-signatures-directory")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "HTTP Message Signatures directory (Web Bot Auth)")
    public Response httpMessageSignaturesDirectory() {
        // Empty directory: we do not yet publish bot-auth keys.
        Map<String, Object> body = Map.of(
                "keys", List.of(),
                "purpose", "http-message-signatures",
                "note", "Yaadbuzz has not published Web Bot Auth signing keys yet."
        );
        return Response.ok(body)
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    @GET
    @Path("auth.md")
    @Produces(MARKDOWN)
    @Operation(summary = "Agent authentication instructions")
    public Response authMd() {
        return Response.ok(authMarkdown())
                .type(MARKDOWN)
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    @GET
    @Path("llms.txt")
    @Produces("text/plain; charset=UTF-8")
    @Operation(summary = "Public index of agent documentation")
    public Response llmsIndex() {
        String b = base();
        return Response.ok("""
                # Yaadbuzz

                > Open-source team yearbooks made from photos, memories, tributes, and awards.

                Team books require membership. Members can print a shared book or their own private keepsake.

                ## Integration

                - [Agent workflows](%1$s/agent-guide.md)
                - [Authentication and token refresh](%1$s/auth.md)
                - [OpenAPI JSON](%1$s/q/openapi?format=json)
                - [API catalog](%1$s/.well-known/api-catalog)

                ## About

                - [Features](%1$s/features)
                - [Corresponding source and license](%1$s/source)
                """.formatted(b))
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    @GET
    @Path("agent-guide.md")
    @Produces(MARKDOWN)
    @Operation(summary = "Agent workflows for Yaadbuzz")
    public Response workflows() {
        return Response.ok(agentGuide())
                .header("Cache-Control", "public, max-age=3600")
                .build();
    }

    private String agentGuide() {
        return """
                # Integrate with Yaadbuzz

                Use the [REST OpenAPI document](%1$s/q/openapi?format=json) as the source of truth for
                request and response types. The [API catalog](%1$s/.well-known/api-catalog) is public.
                Sign in with the user's account for team operations. See [authentication](%1$s/auth.md).

                ## Read a yearbook

                1. Call `GET /api/teams` and select a team using its returned ID.
                2. Call `GET /api/teams/{id}/yearbook/outline` for section order, item counts and memory
                   chapters. It requires membership and returns no contribution text or photos.
                3. To read the full shared book, use `GET /api/teams/{id}/yearbook`.
                   The personal appendix is a separate, signed-in-member-only view.

                ## Contribute on behalf of a member

                - Confirm the team and intended recipients first. Use `GET /api/teams/{id}/members`
                  for recipient IDs and follow `nextCursor` using the `after` query parameter.
                - Preview the exact text and visibility with the user before posting. Use
                  `POST /api/teams/{id}/memories` for a memory or
                  `POST /api/teams/{id}/tributes` for a message to a member.
                - For an encrypted team, use the website to unlock and write in the browser.
                  Keep the team's encryption key in the browser. REST integrations can still read
                  the outline. Encrypted contribution fields from the REST API contain ciphertext.
                - If a write times out, check the existing entries before retrying so a successful
                  first attempt does not create a duplicate.

                ## Browser tools

                A supporting browser can discover Yaadbuzz's WebMCP tools on the site.
                `yaadbuzz_site_info` and `yaadbuzz_public_pages` are public.
                `yaadbuzz_my_teams` and `yaadbuzz_team_yearbook_outline` use the current session
                and return read-only summaries. For integrations outside the browser, use REST.
                """.formatted(base());
    }

    private Map<String, Object> skill(String name, String type, String description, String url, String document) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("name", name);
        s.put("type", type);
        s.put("description", description);
        s.put("url", url);
        if (document != null) {
            s.put("sha256", sha256Hex(document));
        }
        return s;
    }

    private String authMarkdown() {
        String b = base();
        return """
                # Yaadbuzz agent authentication

                Yaadbuzz uses **local email/password JWT** (not a public OAuth/OIDC authorization server).

                ## Register

                ```http
                POST %1$s/api/auth/register
                Content-Type: application/json

                {"email":"you@example.com"}
                ```

                A set-password email is sent. Complete with:

                ```http
                POST %1$s/api/auth/reset-password
                Content-Type: application/json

                {"token":"<from-email>","newPassword":"at-least-8-chars"}
                ```

                ## Login

                ```http
                POST %1$s/api/auth/login
                Content-Type: application/json

                {"email":"you@example.com","password":"at-least-8-chars"}
                ```

                Response includes `accessToken` and `refreshToken`.

                ## Call APIs

                ```http
                Authorization: Bearer <accessToken>
                ```

                - REST OpenAPI: %1$s/q/openapi
                - Domain API: `/api/teams`, … (Bearer JWT)
                - Health: %1$s/q/health
                - API catalog: %1$s/.well-known/api-catalog

                ## Refresh an expired access token

                Send `POST %1$s/api/auth/refresh` with JSON `{"refreshToken":"<refreshToken>"}`.
                Replace both the stored access and refresh tokens with the values in the response.
                A team membership or role failure (403) requires the correct account or permissions.
                Keep tokens in your session store and out of tool output and logs.

                ## Password reset

                `POST %1$s/api/auth/forgot-password` with `{ "email" }` then
                `POST %1$s/api/auth/reset-password` with `{ "token", "newPassword" }`.

                ## License

                AGPL-3.0 — corresponding source: %1$s/source
                """.formatted(b);
    }

    private static String sha256Hex(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
