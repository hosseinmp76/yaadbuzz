package com.yaadbuzz.yearbook;

import com.yaadbuzz.common.ApiException;
import com.yaadbuzz.domain.Memory;
import com.yaadbuzz.domain.Team;
import com.yaadbuzz.domain.TeamMember;
import com.yaadbuzz.domain.Topic;
import com.yaadbuzz.domain.User;
import com.yaadbuzz.service.AccessService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@ApplicationScoped
public class YearbookEditorialService {

    public record Candidate(UUID id, String title) {}

    public record EditorView(
            YearbookEditorial editorial, List<Candidate> members, List<Candidate> memories, List<Candidate> topics) {}

    @Inject
    AccessService accessService;

    @Transactional
    public EditorView load(UUID teamId, User user) {
        accessService.requireTeamAdmin(teamId, user);
        return loadEditorView(accessService.requireTeam(teamId));
    }

    @Transactional
    public EditorView update(UUID teamId, User user, YearbookEditorial request) {
        accessService.requireTeamAdmin(teamId, user);
        Team team = accessService.requireTeam(teamId);
        EditorView view = loadEditorView(team);
        if (request == null || request.sections() == null
                || request.sections().size() != YearbookEditorial.DEFAULT_SECTIONS.size()
                || !new HashSet<>(request.sections()).equals(Set.copyOf(YearbookEditorial.DEFAULT_SECTIONS))) {
            throw ApiException.badRequest("Choose an order for all yearbook sections");
        }

        Set<UUID> memoryIds = ids(view.memories());
        Set<UUID> assigned = new HashSet<>();
        List<YearbookEditorial.MemoryChapter> chapters = request.chapters();
        if (chapters == null || chapters.size() > 50) {
            throw ApiException.badRequest("A yearbook can have up to 50 memory chapters");
        }
        for (var chapter : chapters) {
            if (chapter == null || chapter.title() == null || chapter.title().isBlank()
                    || chapter.title().length() > 100 || chapter.memoryIds() == null) {
                throw ApiException.badRequest("Each chapter needs a title of up to 100 characters and a memory list");
            }
            for (UUID id : chapter.memoryIds()) {
                if (!memoryIds.contains(id) || !assigned.add(id)) {
                    throw ApiException.badRequest("A chapter can contain only shared memories, each assigned once");
                }
            }
        }

        validateExclusions(request.excludedMembers(), ids(view.members()));
        validateExclusions(request.excludedMemories(), memoryIds);
        validateExclusions(request.excludedTopics(), ids(view.topics()));
        team.yearbookEditorial = request;
        return new EditorView(request, view.members(), view.memories(), view.topics());
    }

    private EditorView loadEditorView(Team team) {
        List<TeamMember> members = TeamMember.list("team.id = ?1 and deletedAt is null order by nickname", team.id);
        List<Memory> memories = Memory.list("team.id = ?1 and deletedAt is null and privateMemory = false order by createdAt", team.id);
        List<Topic> topics = Topic.list("team.id = ?1 and deletedAt is null order by createdAt", team.id);
        YearbookEditorial saved = team.yearbookEditorial == null ? YearbookEditorial.DEFAULT : team.yearbookEditorial;
        List<Candidate> memberOptions = members.stream().map(m -> new Candidate(m.id, m.nickname)).toList();
        List<Candidate> memoryOptions = memories.stream().map(m -> new Candidate(m.id, m.title)).toList();
        List<Candidate> topicOptions = topics.stream().map(t -> new Candidate(t.id, t.title)).toList();

        Set<UUID> memoryIds = ids(memoryOptions);
        YearbookEditorial editorial = new YearbookEditorial(
                saved.sections(),
                saved.chapters().stream().map(chapter -> new YearbookEditorial.MemoryChapter(
                        chapter.title(), available(chapter.memoryIds(), memoryIds))).toList(),
                available(saved.excludedMembers(), ids(memberOptions)),
                available(saved.excludedMemories(), memoryIds),
                available(saved.excludedTopics(), ids(topicOptions)));
        return new EditorView(editorial, memberOptions, memoryOptions, topicOptions);
    }

    private static Set<UUID> ids(List<Candidate> items) {
        Set<UUID> ids = new HashSet<>();
        for (Candidate item : items) ids.add(item.id());
        return ids;
    }

    private static List<UUID> available(List<UUID> ids, Set<UUID> available) {
        return ids.stream().filter(available::contains).toList();
    }

    private static void validateExclusions(List<UUID> excluded, Set<UUID> available) {
        if (excluded == null || excluded.stream().anyMatch(Objects::isNull)
                || excluded.size() != new HashSet<>(excluded).size() || !available.containsAll(excluded)) {
            throw ApiException.badRequest("Yearbook selections must refer to available team content");
        }
    }
}
