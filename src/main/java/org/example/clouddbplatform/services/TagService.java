package org.example.clouddbplatform.services;

import lombok.AllArgsConstructor;
import org.example.clouddbplatform.Repositories.TagRepository;
import org.example.clouddbplatform.entites.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@AllArgsConstructor
public class TagService implements ITag {

    @Autowired
    private TagRepository tagRepository;
    @Override
    public Tag createTag(Tag tag) {
        return tagRepository.save(tag);
    }

    @Override
    public List<Tag> getAllTags() {
        return tagRepository.findAll();
    }

    @Override
    public Tag getTagById(Long id) {
        return tagRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Tag not found with id: " + id));
    }

    @Override
    public Tag updateTag(Long id, Tag tag) {
        Tag existingTag = getTagById(id); // Assumes this method retrieves a Tag or throws an exception if not found
        if (existingTag == null) {
            throw new RuntimeException("Tag with ID " + id + " not found");
        }
        existingTag.setKey(tag.getKey());
        existingTag.setValue(tag.getValue());
        return tagRepository.save(existingTag);
    }

    @Override
    public void deleteTag(Long id) {
        tagRepository.deleteById(id);

    }
}
