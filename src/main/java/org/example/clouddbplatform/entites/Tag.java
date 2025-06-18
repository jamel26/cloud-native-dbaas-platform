package org.example.clouddbplatform.entites;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;

import java.util.List;


@NoArgsConstructor
@Entity
@Table(name = "tag")
public class Tag {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tag_key")
    private String key;
    private String value;

    @ManyToMany(mappedBy = "tags")
    @JsonBackReference
    private List<DBinstance> taggedDatabases;
    // Getters
    public Long getId() {
        return id;
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }

    public List<DBinstance> getTaggedDatabases() {
        return taggedDatabases;
    }

    // Setters
    public void setId(Long id) {
        this.id = id;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public void setTaggedDatabases(List<DBinstance> taggedDatabases) {
        this.taggedDatabases = taggedDatabases;
    }
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Tag)) return false;
        Tag tag = (Tag) o;
        return key != null && key.equals(tag.key) &&
                value != null && value.equals(tag.value);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(key, value);
    }

    public Tag(Long id, String key, String value, List<DBinstance> taggedDatabases) {
        this.id = id;
        this.key = key;
        this.value = value;
        this.taggedDatabases = taggedDatabases;
    }


}
