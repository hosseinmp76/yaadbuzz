package com.yaadbuzz.rest;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import com.yaadbuzz.support.ApiClient;
import com.yaadbuzz.support.AuthSupport;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
class YearbookEditorialKeepsakeTest {

    @Test
    void editorialSelectionsAndChaptersAreAppliedOnlyToTheSharedBook() {
        var team = createTeam();
        String story = memory(team, "First trip", false);
        String excluded = memory(team, "Team chat only", false);
        String privateMemory = memory(team, "Private story", true);
        String path = team.path() + "/yearbook";
        var chapter = Map.of("title", "Trips", "memoryIds", List.of(story));
        var editorial = Map.of(
                "sections", List.of("MEMORIES", "MEMBERS", "AWARDS"),
                "chapters", List.of(chapter),
                "excludedMembers", List.of(team.memberId()),
                "excludedMemories", List.of(excluded),
                "excludedTopics", List.of());

        ApiClient.get(team.member(), path + "/editorial").statusCode(403);
        put(team.member(), path + "/editorial", editorial).statusCode(403);
        ApiClient.get(team.admin(), path + "/editorial").statusCode(200)
                .body("memories.id", contains(story, excluded));
        put(team.admin(), path + "/editorial", editorial).statusCode(200);

        ApiClient.get(team.member(), path).statusCode(200)
                .body("structure.sections", contains("MEMORIES", "MEMBERS", "AWARDS"))
                .body("structure.chapters[0].title", equalTo("Trips"))
                .body("structure.chapters[0].memoryIds", contains(story))
                .body("memories.id", contains(story))
                .body("members.nickname", contains("Editor"));
        ApiClient.get(team.member(), path + "/keepsake").statusCode(200)
                .body("nickname", equalTo("Member"));
        ApiClient.get(team.member(), path + "/outline").statusCode(200)
                .header("Cache-Control", equalTo("private, no-store"))
                .body("sections.type", contains("MEMORIES", "MEMBERS", "AWARDS"))
                .body("sections.itemCount", contains(1, 1, 0))
                .body("memoryChapters[0].title", equalTo("Trips"))
                .body("memoryChapters[0].memoryCount", equalTo(1))
                .body("memories", org.hamcrest.Matchers.nullValue())
                .body("pages", org.hamcrest.Matchers.nullValue());
        ApiClient.get(null, path + "/outline").statusCode(401);
        String outsider = AuthSupport.register("visitor-" + UUID.randomUUID() + "@example.com", "password123", "Visitor")
                .accessToken();
        ApiClient.get(outsider, path + "/outline").statusCode(403);


        var invalid = new java.util.HashMap<>(editorial);
        invalid.put("chapters", List.of(Map.of("title", "Private", "memoryIds", List.of(privateMemory))));
        put(team.admin(), path + "/editorial", invalid).statusCode(400);
        invalid.put("chapters", List.of(chapter, chapter));
        put(team.admin(), path + "/editorial", invalid).statusCode(400);

        String newMemory = memory(team, "New memory", false);
        ApiClient.get(team.member(), path).statusCode(200)
                .body("memories.id", contains(story, newMemory))
                .body("structure.chapters[0].memoryIds", contains(story));
    }

    @Test
    void keepsakePagesAndPhotosAreOwnerOnlyAndNeverInSharedOutput() {
        var team = createTeam();
        String path = team.path() + "/yearbook";
        String keepsake = path + "/keepsake";
        ApiClient.post(team.admin(), team.path() + "/tributes", Map.of(
                "recipientId", team.memberId(), "text", "Just for you",
                "anonymous", true, "privateTribute", true)).statusCode(200);

        byte[] photo = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAACklEQVR4nGMAAQAABQABDQottAAAAABJRU5ErkJggg==");
        String body = "A".repeat(4000);
        String id = given().auth().oauth2(team.member())
                .multiPart("title", "My private page").multiPart("body", body)
                .multiPart("photo", "photo.png", photo, "image/png")
                .post(keepsake + "/pages").then().statusCode(200)
                .body("hasPhoto", equalTo(true)).extract().path("id");
        String page = keepsake + "/pages/" + id;

        var ownerPhoto = ApiClient.get(team.member(), page + "/photo").statusCode(200)
                .header("Cache-Control", equalTo("private, no-store"))
                .contentType(startsWith("image/png")).extract().asByteArray();
        assertArrayEquals(photo, ownerPhoto);
        ApiClient.get(team.member(), keepsake).statusCode(200)
                .body("tributes[0].text", equalTo("Just for you"))
                .body("tributes[0].writer", equalTo("Anonymous"))
                .body("pages[0].body", equalTo(body));
        ApiClient.get(team.admin(), keepsake).statusCode(200)
                .body("tributes", empty()).body("pages", empty());
        ApiClient.get(team.admin(), page + "/photo").statusCode(404);
        ApiClient.get(null, page + "/photo").statusCode(401);
        given().auth().oauth2(team.admin()).multiPart("title", "Override")
                .put(page).then().statusCode(404);
        ApiClient.delete(team.admin(), page).statusCode(404);
        ApiClient.get(team.member(), path).statusCode(200)
                .body("members.find { it.nickname == 'Member' }.tributes", empty());

        given().auth().oauth2(team.member()).multiPart("title", "Updated")
                .multiPart("removePhoto", "true").put(page).then().statusCode(200)
                .body("hasPhoto", equalTo(false));
        ApiClient.get(team.member(), page + "/photo").statusCode(404);
        ApiClient.delete(team.member(), page).statusCode(204);
        ApiClient.get(team.member(), keepsake).statusCode(200).body("pages", empty());
    }

    private record TeamFixture(String path, String admin, String member, String memberId) {}

    private static TeamFixture createTeam() {
        String admin = AuthSupport.register("editor-" + UUID.randomUUID() + "@example.com", "password123", "Editor")
                .accessToken();
        String member = AuthSupport.register("member-" + UUID.randomUUID() + "@example.com", "password123", "Member")
                .accessToken();
        String id = ApiClient.post(admin, "/api/teams", Map.of("name", "Class Book"))
                .statusCode(200).extract().path("id");
        String path = "/api/teams/" + id;
        String code = ApiClient.post(admin, path + "/invites", Map.of("role", "MEMBER"))
                .statusCode(200).extract().path("code");
        String memberId = ApiClient.post(member, "/api/teams/join", Map.of("code", code, "nickname", "Member"))
                .statusCode(200).extract().path("id");
        return new TeamFixture(path, admin, member, memberId);
    }

    private static String memory(TeamFixture team, String title, boolean privateMemory) {
        return ApiClient.post(team.member(), team.path() + "/memories", Map.of(
                "title", title, "bodyText", title, "privateMemory", privateMemory))
                .statusCode(200).extract().path("id");
    }

    private static io.restassured.response.ValidatableResponse put(String token, String path, Object body) {
        return given().auth().oauth2(token).contentType(ContentType.JSON).body(body).put(path).then();
    }
}
