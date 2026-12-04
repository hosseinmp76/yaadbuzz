package com.yaadbuzz.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.yaadbuzz.support.ApiClient;
import com.yaadbuzz.support.AuthSupport;
import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
class YearbookFlowTest {

    @Test
    void orgTeamInviteTributeMemoryTopicAndSearch() {
        AuthSupport.AuthSession alice = AuthSupport.register(
                "alice-" + UUID.randomUUID() + "@example.com", "password123", "Alice");
        AuthSupport.AuthSession bob = AuthSupport.register(
                "bob-" + UUID.randomUUID() + "@example.com", "password123", "Bob");

        String teamId = ApiClient.json(
                        ApiClient.post(
                                alice.accessToken(),
                                "/api/teams",
                                Map.of("name", "Class of 2026", "brandColor", "#0F766E")),
                        200)
                .get("id")
                .toString();

        String inviteCode = ApiClient.json(
                        ApiClient.post(
                                alice.accessToken(),
                                "/api/teams/" + teamId + "/invites",
                                Map.of("role", "MEMBER", "maxUses", 5)),
                        200)
                .get("code")
                .toString();

        String bobMemberId = ApiClient.json(
                        ApiClient.post(
                                bob.accessToken(),
                                "/api/teams/join",
                                Map.of("code", inviteCode, "nickname", "Bobby", "bio", "Hello")),
                        200)
                .get("id")
                .toString();

        Map<String, Object> membersPage = ApiClient.json(
                ApiClient.get(alice.accessToken(), "/api/teams/" + teamId + "/members?first=20"), 200);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> members = (List<Map<String, Object>>) membersPage.get("items");
        assertTrue(members.stream().anyMatch(m -> "Bobby".equals(m.get("nickname"))));
        assertTrue(members.stream().anyMatch(m -> "Alice".equals(m.get("nickname"))));

        String aliceMemberId = members.stream()
                .filter(m -> "Alice".equals(m.get("nickname")))
                .map(m -> m.get("id").toString())
                .findFirst()
                .orElseThrow();

        ApiClient.json(
                ApiClient.post(
                        alice.accessToken(),
                        "/api/teams/" + teamId + "/tributes",
                        Map.of(
                                "recipientId", bobMemberId,
                                "text", "You made every rehearsal better.",
                                "anonymous", false,
                                "privateTribute", false)),
                200);

        String memoryId = ApiClient.json(
                ApiClient.post(
                        bob.accessToken(),
                        "/api/teams/" + teamId + "/memories",
                        Map.of(
                                "title", "First day",
                                "bodyText", "We laughed until dusk.",
                                "privateMemory", false)),
                200).get("id").toString();

        String topicId = ApiClient.json(
                        ApiClient.post(
                                alice.accessToken(),
                                "/api/teams/" + teamId + "/topics",
                                Map.of("title", "Most likely to start a band")),
                        200)
                .get("id")
                .toString();

        ApiClient.json(
                ApiClient.post(
                        bob.accessToken(),
                        "/api/topics/" + topicId + "/votes",
                        Map.of("nomineeId", aliceMemberId, "repetitions", 2)),
                200);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> standingItems = ApiClient.get(
                        alice.accessToken(), "/api/topics/" + topicId + "/standings")
                .statusCode(200)
                .extract()
                .as(List.class);
        assertFalse(standingItems.isEmpty());
        assertEquals(2, ((Number) standingItems.getFirst().get("score")).intValue());

        ApiClient.json(
                ApiClient.post(
                        alice.accessToken(),
                        "/api/members/" + bobMemberId + "/characteristics",
                        Map.of("title", "Optimistic")),
                200);

        Map<String, Object> searchPage = ApiClient.json(
                ApiClient.get(alice.accessToken(), "/api/teams/" + teamId + "/search?q=Bobby&first=10"),
                200);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> hits = (List<Map<String, Object>>) searchPage.get("items");
        assertTrue(hits.isEmpty() || hits.stream().anyMatch(h -> "TEAM_MEMBER".equals(h.get("type"))));

        ApiClient.json(
                ApiClient.patch(
                        alice.accessToken(),
                        "/api/teams/" + teamId + "/yearbook-settings",
                        Map.of("title", "Printed Memories", "theme", "MODERN", "showAwards", true)),
                200);

        Map<String, Object> yearbook = ApiClient.json(
                ApiClient.get(alice.accessToken(), "/api/teams/" + teamId + "/yearbook"), 200);
        assertEquals("Printed Memories", yearbook.get("title"));
        assertEquals("MODERN", yearbook.get("theme"));
        assertFalse(((List<?>) yearbook.get("members")).isEmpty());
        assertFalse(((List<?>) yearbook.get("memories")).isEmpty());

        String yearbookPath = "/api/teams/" + teamId + "/yearbook";
        String settingsPath = yearbookPath + "-settings";
        Map<String, Object> layouts = Map.of(
                "cover", "SPLIT",
                "coverTitleColor", "#F6CE58",
                "opening", "DEDICATION",
                "profiles", "PORTRAIT_AND_TEXT",
                "memories", "PHOTO_FIRST",
                "comments", "COMPACT",
                "profileOverrides", Map.of(bobMemberId, "CENTERED"),
                "memoryOverrides", Map.of(memoryId, "STORY_FIRST"));
        ApiClient.patch(alice.accessToken(), settingsPath, Map.of("layouts", layouts)).statusCode(200);
        ApiClient.patch(alice.accessToken(), settingsPath, Map.of("dedication", "For our team")).statusCode(200);

        var rendered = ApiClient.get(bob.accessToken(), yearbookPath).statusCode(200).extract().jsonPath();
        assertEquals(layouts, rendered.getMap("layouts"));
        assertEquals("For our team", rendered.getString("dedication"));
        assertEquals(memoryId, rendered.getString("memories[0].id"));
        assertEquals(bobMemberId, rendered.getString("members.find { it.nickname == 'Bobby' }.id"));

        ApiClient.patch(alice.accessToken(), settingsPath,
                Map.of("layouts", Map.of("memoryOverrides", Map.of(UUID.randomUUID().toString(), "STORY_FIRST"))))
                .statusCode(400);
        ApiClient.patch(alice.accessToken(), settingsPath,
                Map.of("layouts", Map.of("coverTitleColor", "invalid")))
                .statusCode(400);

        ApiClient.patch(alice.accessToken(), settingsPath, Map.of("layouts", Map.of("memories", "PHOTO_FIRST")))
                .statusCode(200);
        var reset = ApiClient.get(bob.accessToken(), yearbookPath).statusCode(200).extract().jsonPath();
        assertEquals("PHOTO_FIRST", reset.getString("layouts.memories"));
        assertTrue(reset.getMap("layouts.memoryOverrides").isEmpty());
        assertTrue(reset.getMap("layouts.profileOverrides").isEmpty());
    }

    @Test
    void domainApiRequiresAuthentication() {
        ApiClient.get(null, "/api/me").statusCode(401);
    }

    @Test
    void duplicateNicknameOnJoinIsRejected() {
        AuthSupport.AuthSession owner = AuthSupport.register(
                "owner-" + UUID.randomUUID() + "@example.com", "password123", "Owner");
        AuthSupport.AuthSession first = AuthSupport.register(
                "first-" + UUID.randomUUID() + "@example.com", "password123", "First");
        AuthSupport.AuthSession second = AuthSupport.register(
                "second-" + UUID.randomUUID() + "@example.com", "password123", "Second");

        String teamId = ApiClient.json(
                        ApiClient.post(
                                owner.accessToken(),
                                "/api/teams",
                                Map.of("name", "Team", "brandColor", "#111111")),
                        200)
                .get("id")
                .toString();

        String code1 = ApiClient.json(
                        ApiClient.post(
                                owner.accessToken(),
                                "/api/teams/" + teamId + "/invites",
                                Map.of("role", "MEMBER")),
                        200)
                .get("code")
                .toString();

        ApiClient.json(
                ApiClient.post(
                        first.accessToken(),
                        "/api/teams/join",
                        Map.of("code", code1, "nickname", "CoolKid")),
                200);

        String code2 = ApiClient.json(
                        ApiClient.post(
                                owner.accessToken(),
                                "/api/teams/" + teamId + "/invites",
                                Map.of("role", "MEMBER")),
                        200)
                .get("code")
                .toString();

        ApiClient.post(
                        second.accessToken(),
                        "/api/teams/join",
                        Map.of("code", code2, "nickname", "CoolKid"))
                .statusCode(409);
    }
}
