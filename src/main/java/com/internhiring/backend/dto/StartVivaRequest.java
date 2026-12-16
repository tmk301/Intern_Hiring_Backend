package com.internhiring.backend.dto;

import com.internhiring.backend.entity.ArtifactType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record StartVivaRequest(
        @NotNull(message = "Artifact type is required") ArtifactType artifactType,
        @Size(max = 500) String githubUrl,
        @Size(max = 200) String title,
        @Size(max = 60) String codeLanguage,
        List<String> techStack,
        @Size(max = 35000) String content,
        Boolean practiceMode
) {
    public StartVivaRequest(
            ArtifactType artifactType,
            String githubUrl,
            String title,
            String codeLanguage,
            List<String> techStack,
            String content) {
        this(artifactType, githubUrl, title, codeLanguage, techStack, content, false);
    }
}
