package com.yaadbuzz.yearbook;

import com.yaadbuzz.common.ApiException;
import com.yaadbuzz.domain.Team;
import com.yaadbuzz.domain.TeamMember;
import com.yaadbuzz.domain.Tribute;
import com.yaadbuzz.domain.User;
import com.yaadbuzz.domain.YearbookKeepsakePage;
import com.yaadbuzz.service.AccessService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jboss.resteasy.reactive.multipart.FileUpload;

@ApplicationScoped
public class YearbookKeepsakeService {

    private static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;
    private static final String ENCRYPTED_TYPE = "application/octet-stream";
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");

    public record ReceivedTribute(String text, String writer, List<String> imageUrls) {}

    public record Page(UUID id, String title, String body, boolean hasPhoto) {
        static Page from(YearbookKeepsakePage page) {
            return new Page(page.id, page.title, page.body, page.photoType != null);
        }
    }

    public record Keepsake(String nickname, String bio, String avatarUrl, List<ReceivedTribute> tributes, List<Page> pages) {}

    public record Photo(byte[] bytes, String mimeType) {}

    @Inject
    AccessService accessService;

    @Transactional
    public Keepsake load(UUID teamId, User user) {
        TeamMember owner = owner(teamId, user);
        List<Tribute> received = Tribute.list(
                "team.id = ?1 and recipient.id = ?2 and deletedAt is null order by createdAt, id",
                teamId, owner.id);
        List<ReceivedTribute> tributes = received.stream()
                .map(t -> new ReceivedTribute(t.text, t.anonymous ? "Anonymous" : t.writer.nickname,
                        t.pictures.stream().map(p -> p.url).toList()))
                .toList();
        List<YearbookKeepsakePage> pages = YearbookKeepsakePage.list(
                "owner.id = ?1 and deletedAt is null order by createdAt, id", owner.id);
        return new Keepsake(owner.nickname, owner.bio, owner.avatar == null ? null : owner.avatar.url,
                tributes, pages.stream().map(Page::from).toList());
    }

    @Transactional
    public Page save(UUID teamId, User user, UUID id, String title, String body, FileUpload photo, boolean removePhoto)
            throws IOException {
        TeamMember owner = owner(teamId, user);
        boolean encrypted = owner.team.encryptionEnabled;
        YearbookKeepsakePage page = id == null ? new YearbookKeepsakePage() : findPage(owner, id);
        boolean hasPhoto = photo != null || (!removePhoto && page.photoType != null);
        if ((title == null || title.isBlank()) && (body == null || body.isBlank()) && !hasPhoto) {
            throw ApiException.badRequest("Add a title, text, or a photo to this page");
        }

        page.owner = owner;
        page.title = field(title, 120, encrypted);
        page.body = field(body, 4000, encrypted);
        if (photo != null) {
            String type = photo.contentType();
            if (type == null || (encrypted ? !ENCRYPTED_TYPE.equals(type) : !IMAGE_TYPES.contains(type))) {
                throw ApiException.badRequest("Choose a JPEG, PNG, WebP, or GIF image");
            }
            if (photo.size() <= 0 || photo.size() > MAX_PHOTO_BYTES) {
                throw ApiException.badRequest("Photo must be no larger than 5 MB");
            }
            page.photo = Files.readAllBytes(photo.uploadedFile());
            page.photoType = type;
        } else if (removePhoto) {
            page.photo = null;
            page.photoType = null;
        }
        if (id == null) page.persist();
        return Page.from(page);
    }

    @Transactional
    public Photo photo(UUID teamId, User user, UUID id) {
        var page = findPage(owner(teamId, user), id);
        if (page.photoType == null) throw ApiException.notFound("No photo on this page");
        return new Photo(page.photo, page.photoType);
    }

    @Transactional
    public void delete(UUID teamId, User user, UUID id) {
        findPage(owner(teamId, user), id).delete();
    }

    private TeamMember owner(UUID teamId, User user) {
        accessService.requireTeam(teamId);
        return accessService.requireTeamMember(teamId, user);
    }

    private static YearbookKeepsakePage findPage(TeamMember owner, UUID id) {
        return YearbookKeepsakePage.<YearbookKeepsakePage>find(
                "owner.id = ?1 and id = ?2 and deletedAt is null", owner.id, id)
                .firstResultOptional()
                .orElseThrow(() -> ApiException.notFound("Keepsake page not found"));
    }

    private static String field(String value, int limit, boolean encrypted) {
        if (value == null || value.isBlank()) return "";
        if (encrypted && !value.startsWith("yb1.")) {
            throw ApiException.badRequest("Keepsake text must be encrypted for this team");
        }
        if (value.length() > (encrypted ? limit * 6 + 100 : limit)) {
            throw ApiException.badRequest("Keepsake text is too long");
        }
        return value;
    }
}
