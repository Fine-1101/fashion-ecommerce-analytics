package org.example.fashion.material.dto;

import org.example.fashion.material.entity.Material;

import java.time.LocalDate;

public record MaterialView(String materialId, String runId, String code, String revision,
                           String sourceType, String title, String sourceRef, LocalDate sourceDate,
                           String accessScope, String ownerName, String simulationBasis,
                           String rawText, String importState) {
    public static MaterialView of(Material m) {
        return new MaterialView(m.getId().toString(), m.getRunId().toString(), m.getCode(),
                m.getRevision(), m.getSourceType(), m.getTitle(), m.getSourceRef(), m.getSourceDate(),
                m.getAccessScope(), m.getOwnerName(), m.getSimulationBasis(), m.getRawText(), m.getImportState());
    }
}
