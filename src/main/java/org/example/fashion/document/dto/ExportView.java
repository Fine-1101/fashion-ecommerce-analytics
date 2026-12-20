package org.example.fashion.document.dto;


public record ExportView(
        Long documentId,
        Long versionId,
        String docType,
        String previewUrl,
        String downloadUrl) {
}
