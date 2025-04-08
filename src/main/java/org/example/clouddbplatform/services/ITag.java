package org.example.clouddbplatform.services;

import org.example.clouddbplatform.entites.Tag;

import java.util.List;

public interface ITag {
    Tag createTag(Tag tag);
    List<Tag> getAllTags();
    Tag getTagById(Long id);
    Tag updateTag(Long id, Tag tag);
    void deleteTag(Long id);
}
