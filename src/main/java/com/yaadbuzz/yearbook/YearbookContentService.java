package com.yaadbuzz.yearbook;

import com.yaadbuzz.domain.Characteristic;
import com.yaadbuzz.domain.Comment;
import com.yaadbuzz.domain.Memory;
import com.yaadbuzz.domain.Team;
import com.yaadbuzz.domain.TeamMember;
import com.yaadbuzz.domain.Topic;
import com.yaadbuzz.domain.TopicVote;
import com.yaadbuzz.domain.Tribute;
import com.yaadbuzz.domain.User;
import com.yaadbuzz.enums.YearbookTheme;
import com.yaadbuzz.service.AccessService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.Hibernate;

@ApplicationScoped
public class YearbookContentService {

    @Inject
    AccessService accessService;

    @Transactional
    public YearbookContent loadForTeam(UUID teamId, User user) {
        accessService.requireTeamMember(teamId, user);
        Team team = accessService.requireTeam(teamId);
        return assemble(team);
    }

    public YearbookContent assemble(Team team) {
        YearbookEditorial editorial = team.yearbookEditorial == null ? YearbookEditorial.DEFAULT : team.yearbookEditorial;
        Set<UUID> excludedMembers = Set.copyOf(editorial.excludedMembers());
        Set<UUID> excludedMemories = Set.copyOf(editorial.excludedMemories());
        Set<UUID> excludedTopics = Set.copyOf(editorial.excludedTopics());

        List<TeamMember> members = TeamMember.list(
                "team.id = ?1 and deletedAt is null order by nickname asc", team.id);
        // Exclude private tributes from shared yearbook (recipient-only; not admin-visible either).
        List<Tribute> tributes = Tribute.list(
                "team.id = ?1 and deletedAt is null and privateTribute = false and hidden = false order by createdAt asc",
                team.id);
        List<Memory> memories = Memory.list(
                "team.id = ?1 and deletedAt is null and privateMemory = false order by createdAt asc", team.id);
        List<Topic> topics = Topic.list(
                "team.id = ?1 and deletedAt is null order by createdAt asc", team.id);

        Map<UUID, List<YearbookContent.Tribute>> tributesByRecipient = new HashMap<>();
        for (Tribute tribute : tributes) {
            tributesByRecipient
                    .computeIfAbsent(tribute.recipient.id, k -> new ArrayList<>())
                    .add(tributeView(tribute));
        }

        List<YearbookContent.Member> memberViews = members.stream()
                .filter(m -> !excludedMembers.contains(m.id))
                .map(m -> memberView(m, tributesByRecipient.getOrDefault(m.id, List.of())))
                .toList();

        List<YearbookContent.Topic> topicViews = topics.stream()
                .filter(t -> !excludedTopics.contains(t.id))
                .map(t -> {
                    List<TopicVote> votes = TopicVote.list("topic.id", t.id);
                    Map<UUID, Integer> scores = new HashMap<>();
                    Map<UUID, TeamMember> nominees = new HashMap<>();
                    for (TopicVote vote : votes) {
                        scores.merge(vote.nominee.id, vote.repetitions, Integer::sum);
                        nominees.put(vote.nominee.id, vote.nominee);
                    }
                    List<YearbookContent.Standing> standings = scores.entrySet().stream()
                            .sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed())
                            .limit(3)
                            .map(e -> new YearbookContent.Standing(nominees.get(e.getKey()).nickname, e.getValue()))
                            .toList();
                    return new YearbookContent.Topic(t.id, t.title, standings);
                }).toList();

        memories = memories.stream().filter(memory -> !excludedMemories.contains(memory.id)).toList();
        Map<UUID, List<YearbookContent.Comment>> commentsByMemory = new HashMap<>();
        if (!memories.isEmpty()) {
            List<UUID> memoryIds = memories.stream().map(m -> m.id).toList();
            List<Comment> comments = Comment.list(
                    "memory.id in ?1 and deletedAt is null order by createdAt asc", memoryIds);
            for (Comment comment : comments) {
                Hibernate.initialize(comment.pictures);
                List<String> commentImages = comment.pictures == null
                        ? List.of()
                        : comment.pictures.stream().map(a -> a.url).toList();
                commentsByMemory
                        .computeIfAbsent(comment.memory.id, k -> new ArrayList<>())
                        .add(new YearbookContent.Comment(
                                comment.text, comment.writer.nickname, commentImages));
            }
        }

        List<YearbookContent.Memory> memoryViews = memories.stream()
                .sorted(Comparator.comparing((Memory m) -> m.createdAt))
                .map(m -> {
                    Hibernate.initialize(m.pictures);
                    List<String> imageUrls = m.pictures == null
                            ? List.of()
                            : m.pictures.stream().map(a -> a.url).toList();
                    return new YearbookContent.Memory(
                            m.id,
                            m.title == null ? "" : m.title,
                            m.bodyText,
                            m.writer.nickname,
                            imageUrls,
                            commentsByMemory.getOrDefault(m.id, List.of()));
                })
                .toList();

        String brand = team.brandColor == null ? "#0F766E" : team.brandColor;
        String logoUrl = "";
        String coverUrl = team.coverMedia == null ? "" : team.coverMedia.url;
        YearbookTheme theme = team.yearbookTheme == null ? YearbookTheme.CLASSIC : team.yearbookTheme;

        String title = blankToNull(team.yearbookTitle) != null
                ? team.yearbookTitle.trim()
                : team.name + " Yearbook";
        String subtitle = blankToNull(team.yearbookSubtitle) != null
                ? team.yearbookSubtitle.trim()
                : team.name;

        Set<UUID> visibleMemories = memoryViews.stream().map(YearbookContent.Memory::id).collect(Collectors.toSet());
        List<YearbookEditorial.MemoryChapter> chapters = editorial.chapters().stream()
                .map(chapter -> new YearbookEditorial.MemoryChapter(chapter.title(),
                        chapter.memoryIds().stream().filter(visibleMemories::contains).toList()))
                .filter(chapter -> !chapter.memoryIds().isEmpty())
                .toList();

        YearbookLayouts layouts = team.yearbookLayouts == null ? YearbookLayouts.DEFAULT
                : team.yearbookLayouts.forVisibleContent(
                        memberViews.stream().map(YearbookContent.Member::id).collect(Collectors.toSet()),
                        visibleMemories);

        return new YearbookContent(
                team.id,
                team.name,
                team.name,
                title,
                subtitle,
                team.yearbookDedication == null ? "" : team.yearbookDedication,
                theme.name(),
                brand,
                logoUrl,
                coverUrl,
                team.yearbookShowMembers,
                team.yearbookShowTributes,
                team.yearbookShowCharacteristics,
                team.yearbookShowMemories,
                team.yearbookShowAwards,
                layouts,
                new YearbookEditorial.Structure(editorial.sections(), chapters),
                memberViews,
                memoryViews,
                topicViews);
    }

    static YearbookContent.Member memberView(TeamMember member, List<YearbookContent.Tribute> tributes) {
        List<Characteristic> characteristics = Characteristic.list(
                "teamMember.id = ?1 order by count desc", member.id);
        return new YearbookContent.Member(
                member.id,
                member.nickname,
                member.bio == null ? "" : member.bio,
                member.avatar == null ? "" : member.avatar.url,
                characteristics.stream()
                        .map(c -> new YearbookContent.Characteristic(c.title, c.count))
                        .toList(),
                tributes);
    }

    static YearbookContent.Tribute tributeView(Tribute tribute) {
        return new YearbookContent.Tribute(tribute.text, tribute.anonymous ? "Anonymous" : tribute.writer.nickname);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
