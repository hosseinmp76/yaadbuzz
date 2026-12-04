package com.yaadbuzz.yearbook;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** A null section choice follows the theme. Overrides are keyed by content ID. */
public record YearbookLayouts(
        CoverLayout cover,
        String coverTitleColor,
        OpeningLayout opening,
        ProfileLayout profiles,
        MemoryLayout memories,
        CommentLayout comments,
        Map<UUID, ProfileLayout> profileOverrides,
        Map<UUID, MemoryLayout> memoryOverrides
) {
    public enum CoverLayout { CENTERED, PHOTO_LED, SPLIT }
    public enum OpeningLayout { ON_COVER, DEDICATION, PHOTO_AND_TEXT }
    public enum ProfileLayout { CENTERED, PORTRAIT_AND_TEXT }
    public enum MemoryLayout { PHOTO_FIRST, STORY_FIRST }
    public enum CommentLayout { SPACIOUS, COMPACT }

    public static final YearbookLayouts DEFAULT = new YearbookLayouts(null, null, null, null, null, null, null, null);

    public YearbookLayouts {
        profileOverrides = profileOverrides == null ? Map.of() : profileOverrides;
        memoryOverrides = memoryOverrides == null ? Map.of() : memoryOverrides;
    }

    public YearbookLayouts forVisibleContent(Set<UUID> profileIds, Set<UUID> memoryIds) {
        return new YearbookLayouts(
                cover, coverTitleColor, opening, profiles, memories, comments,
                visibleOverrides(profileOverrides, profileIds),
                visibleOverrides(memoryOverrides, memoryIds));
    }

    private static <T> Map<UUID, T> visibleOverrides(Map<UUID, T> overrides, Set<UUID> ids) {
        return overrides.entrySet().stream()
                .filter(entry -> ids.contains(entry.getKey()))
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
