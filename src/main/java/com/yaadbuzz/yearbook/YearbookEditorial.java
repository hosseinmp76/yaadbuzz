package com.yaadbuzz.yearbook;

import java.util.List;
import java.util.UUID;

public record YearbookEditorial(
        List<Section> sections,
        List<MemoryChapter> chapters,
        List<UUID> excludedMembers,
        List<UUID> excludedMemories,
        List<UUID> excludedTopics
) {
    public enum Section { MEMBERS, MEMORIES, AWARDS }

    public record MemoryChapter(String title, List<UUID> memoryIds) {}

    public record Structure(List<Section> sections, List<MemoryChapter> chapters) {}

    public static final List<Section> DEFAULT_SECTIONS = List.of(Section.MEMBERS, Section.MEMORIES, Section.AWARDS);
    public static final YearbookEditorial DEFAULT = new YearbookEditorial(
            DEFAULT_SECTIONS, List.of(), List.of(), List.of(), List.of());
}
