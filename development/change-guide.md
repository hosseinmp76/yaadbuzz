# Yaadbuzz change guide

Start at the user-facing entry point and follow the existing call to its owner. The frontend routes live in [App.tsx](../src/main/webui/src/App.tsx), REST inputs in [ApiRequests.java](../src/main/java/com/yaadbuzz/rest/dto/ApiRequests.java), and most REST outputs in [ApiDtos.java](../src/main/java/com/yaadbuzz/rest/dto/ApiDtos.java).

## Feature entry points

| Change | Start here | Focused verification |
|---|---|---|
| Yearbook layouts or print | [Yearbook page](../src/main/webui/src/pages/YearbookPage.tsx), [layout controls](../src/main/webui/src/components/yearbook/YearbookLayoutControls.tsx), [layout model](../src/main/java/com/yaadbuzz/yearbook/YearbookLayouts.java), [team settings endpoint](../src/main/java/com/yaadbuzz/rest/TeamResource.java) | `YearbookContentServiceTest`. Check a fresh team, a saved section choice, a per-page override, and print preview. |
| Editorial selection, chapters, or shared outline | [Editorial editor](../src/main/webui/src/components/yearbook/YearbookEditorialEditor.tsx), [editorial service](../src/main/java/com/yaadbuzz/yearbook/YearbookEditorialService.java), [shared book assembly](../src/main/java/com/yaadbuzz/yearbook/YearbookContentService.java) | `YearbookEditorialKeepsakeTest`. Compare the chapter references, outline counts, and items visible in the shared book. |
| Personal keepsake pages or photos | [Keepsake appendix](../src/main/webui/src/components/yearbook/KeepsakeAppendix.tsx), [yearbook routes](../src/main/java/com/yaadbuzz/rest/YearbookResource.java), [keepsake service](../src/main/java/com/yaadbuzz/yearbook/YearbookKeepsakeService.java) | `YearbookEditorialKeepsakeTest`. Use two members and verify that the owner alone can read each appendix and photo. |
| Team access, invites, or contributions | [AccessService](../src/main/java/com/yaadbuzz/service/AccessService.java), [InviteResource](../src/main/java/com/yaadbuzz/rest/InviteResource.java), [domain REST resources](../src/main/java/com/yaadbuzz/rest), [team page](../src/main/webui/src/pages/TeamPage.tsx) | `YearbookFlowTest`, `TeamMemoryResourceTest`, or `TeamTributeResourceTest`. Use both an allowed user and a user outside the relevant access boundary. |
| Contribution QR links | [QR component](../src/main/webui/src/components/yearbook/ContributionQr.tsx), [link creation and parsing](../src/main/webui/src/contributionLinks.ts), [team page](../src/main/webui/src/pages/TeamPage.tsx) | Open the link as a signed-in viewer with access and verify it selects the intended contribution. Check the signed-out flow and a viewer without access. |
| Login, session, or team encryption | [CurrentUserService](../src/main/java/com/yaadbuzz/auth/CurrentUserService.java), [browser auth](../src/main/webui/src/auth.tsx), [session refresh](../src/main/webui/src/sessionRefresh.ts), [browser crypto](../src/main/webui/src/crypto) | `AuthResourceTest` for auth changes. Exercise encrypted and ordinary teams when changing content or media handling. |
| API discovery or WebMCP | [Discovery routes](../src/main/java/com/yaadbuzz/rest/AgentDiscoveryResource.java), [HTTP discovery headers](../src/main/java/com/yaadbuzz/agent/AgentHttpSupport.java), [WebMCP registration](../src/main/webui/src/agent/webmcp.ts) | `AgentDiscoveryResourceTest` and the [browser checks](development.md#integration-checks-for-agents). Account tools follow the REST authorization rules and must leave private contributions, keepsakes, tokens, and encryption keys out of their responses. |

## Changes that cross layers

- **REST contracts.** Change the resource and DTOs first. Run `./development/openapi.sh --write`, review the YAML and declaration diffs, then update the [typed API client](../src/main/webui/src/api/client.ts) and its callers. For uploads and binary downloads, follow the existing [media resource](../src/main/java/com/yaadbuzz/rest/MediaResource.java) and frontend helpers.
- **Yearbook rendering.** The shared assembly applies editorial exclusions and filters layout overrides to visible content. The browser renders the shared pages from that payload and appends personal pages in the personal view. Preserve saved layout names and test older settings with absent fields, section choices, and per-item overrides. Keep dropdown labels localized and name each choice by what it does.
- **Persistence.** Update the JPA model and append a new [Flyway migration](../src/main/resources/db/migration). Check both a fresh database and existing rows, especially when changing defaults or constraints.
- **UI copy and styling.** Add user-facing text through i18next and update the [locale files](../src/main/webui/src/i18n/locales) for affected copy. Follow the shared [UI primitives](../src/main/webui/src/components/ui) and [theme tokens](../src/main/webui/src/theme). When touching layout or print styles, check a right-to-left language and browser print preview.

## Run the smallest check that covers your change

Run these commands from the repository root. Use the JDK range in [AGENTS.md](../AGENTS.md) and install the locked frontend dependencies with `npm --prefix src/main/webui ci`.

| Scope | Command |
|---|---|
| Frontend code | `npm --prefix src/main/webui run lint` |
| Frontend assets or build config | `npm --prefix src/main/webui run build` |
| REST contract or generated files | `./development/openapi.sh --check` |
| Backend feature | `./development/test-backend.sh -Dtest=YearbookEditorialKeepsakeTest` (substitute the relevant class) |
| Broad backend changes | `./development/test-backend.sh` |

The OpenAPI check needs no running app or containers. Backend tests use disposable PostgreSQL and Elasticsearch and exclude the project's `.env`. See the [local setup](development.md) to run the seeded application for interactive checks.
