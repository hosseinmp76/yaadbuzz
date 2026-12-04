package com.yaadbuzz.agent;

import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.Locale;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Adds agent-discovery Link headers on HTML responses and serves Markdown when
 * clients send {@code Accept: text/markdown} for public marketing pages.
 */
@ApplicationScoped
public class AgentHttpSupport {

    @ConfigProperty(name = "yaadbuzz.public-url", defaultValue = "https://yaadbuzz.ir")
    String publicUrl;

    void register(@Observes Router router) {
        String base = publicUrl.replaceAll("/$", "");

        router.route().order(-2000).handler(rc -> {
            rc.addHeadersEndHandler(v -> {
                String ct = rc.response().headers().get("Content-Type");
                if (ct != null && ct.toLowerCase(Locale.ROOT).contains("text/html")) {
                    var h = rc.response().headers();
                    h.add("Link", "</.well-known/api-catalog>; rel=\"api-catalog\"");
                    h.add("Link", "</.well-known/agent-skills/index.json>; rel=\"https://agentskills.io/rel/index\"");
                    h.add("Link", "</auth.md>; rel=\"describedby\"; type=\"text/markdown\"");
                    h.add("Link", "</agent-guide.md>; rel=\"describedby\"; type=\"text/markdown\"");
                    h.add("Link", "</q/openapi?format=json>; rel=\"service-desc\"; type=\"application/json\"");
                    h.add("Link", "</q/swagger-ui>; rel=\"service-doc\"");
                    h.add("Link", "</q/health>; rel=\"status\"");
                    h.add("Link", "<" + base + "/source>; rel=\"license\"");
                    if (!h.contains("Vary")) {
                        h.add("Vary", "Accept");
                    } else if (!h.getAll("Vary").stream().anyMatch(s -> s.toLowerCase(Locale.ROOT).contains("accept"))) {
                        h.add("Vary", "Accept");
                    }
                }
            });
            rc.next();
        });

        registerMarkdown(router, "/", markdownHome(base));
        registerMarkdown(router, "/about", markdownAbout(base));
        registerMarkdown(router, "/source", markdownSource(base));
        registerMarkdown(router, "/login", markdownLogin(base));
        registerMarkdown(router, "/register", markdownRegister(base));
    }

    private void registerMarkdown(Router router, String path, String body) {
        router.get(path).order(-1000).handler(rc -> {
            if (!prefersMarkdown(rc.request().getHeader("Accept"))) {
                rc.next();
                return;
            }
            rc.response()
                    .putHeader("Content-Type", "text/markdown; charset=UTF-8")
                    .putHeader("Vary", "Accept")
                    .putHeader("Cache-Control", "public, max-age=300")
                    .end(body);
        });
    }

    static boolean prefersMarkdown(String accept) {
        if (accept == null || accept.isBlank()) {
            return false;
        }
        double markdown = -1;
        double html = -1;
        int htmlSpecificity = -1;
        int markdownPosition = Integer.MAX_VALUE;
        int htmlPosition = Integer.MAX_VALUE;
        String[] ranges = accept.toLowerCase(Locale.ROOT).split(",");
        for (int i = 0; i < ranges.length; i++) {
            String[] parts = ranges[i].split(";");
            String type = parts[0].trim();
            double quality = quality(parts);
            if (type.equals("text/markdown") && quality > markdown) {
                markdown = quality;
                markdownPosition = i;
            }
            int specificity = switch (type) {
                case "text/html" -> 2;
                case "text/*" -> 1;
                case "*/*" -> 0;
                default -> -1;
            };
            if (specificity >= 0 && (specificity > htmlSpecificity
                    || (specificity == htmlSpecificity && quality > html))) {
                htmlSpecificity = specificity;
                html = quality;
                htmlPosition = i;
            }
        }
        return markdown > 0 && (markdown > html || (markdown == html && markdownPosition < htmlPosition));
    }

    private static double quality(String[] mediaRange) {
        for (int i = 1; i < mediaRange.length; i++) {
            String[] parameter = mediaRange[i].split("=", 2);
            if (parameter.length == 2 && parameter[0].trim().equals("q")) {
                try {
                    double quality = Double.parseDouble(parameter[1].trim());
                    return quality >= 0 && quality <= 1 ? quality : 0;
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 1;
    }

    private static String markdownHome(String base) {
        return """
                # Yaadbuzz

                Online yearbooks for teams — tributes, memories, awards, and printable PDFs.

                - Website: %s/
                - About: %s/about
                - Source (AGPL): %s/source
                - Register: %s/register
                - Log in: %s/login
                - API catalog: %s/.well-known/api-catalog
                - OpenAPI: %s/q/openapi
                - Agent workflows: %s/agent-guide.md
                - Auth for agents: %s/auth.md

                Yaadbuzz is free and open source under the GNU Affero GPL v3.
                """.formatted(base, base, base, base, base, base, base, base, base);
    }

    private static String markdownAbout(String base) {
        return """
                # About Yaadbuzz

                Yaadbuzz is an online yearbook born from a college wish to keep shared memories together.

                Teams collect tributes, memories (with photos), awards/votes, then view and print a yearbook.

                - Home: %s/
                - License / source: %s/source
                """.formatted(base, base);
    }

    private static String markdownSource(String base) {
        return """
                # Corresponding source

                Yaadbuzz is licensed under AGPL-3.0. Corresponding source for this deployment:

                - %s/source
                - %s/api/source
                - License text: %s/LICENSE.txt
                """.formatted(base, base, base);
    }

    private static String markdownLogin(String base) {
        return """
                # Log in to Yaadbuzz

                Human UI: %s/login

                Agents should authenticate via REST (see %s/auth.md):

                `POST %s/api/auth/login` with JSON `{ "email", "password" }` → JWT access token.
                """.formatted(base, base, base);
    }

    private static String markdownRegister(String base) {
        return """
                # Create a Yaadbuzz account

                Human UI: %s/register

                Agents: `POST %s/api/auth/register` with JSON `{ "email" }` (set-password link emailed),
                then `POST %s/api/auth/reset-password` with `{ "token", "newPassword" }`.
                Details: %s/auth.md
                """.formatted(base, base, base, base);
    }
}
