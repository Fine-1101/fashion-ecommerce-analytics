package org.example.fashion.requirement.dto;


public record RelationView(
        Long fromId,
        Long toId,
        String relationType) {
}
