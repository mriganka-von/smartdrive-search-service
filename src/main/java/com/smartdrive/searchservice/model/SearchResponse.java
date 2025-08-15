package com.smartdrive.searchservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchResponse {
    
    private List<FileDocument> files;
    private SearchMetadata metadata;
    private String cacheKey;
    private Boolean fromCache;
    
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SearchMetadata {
        private Long totalHits;
        private Integer page;
        private Integer size;
        private Integer totalPages;
        private Long searchTimeMs;
        private Instant searchTimestamp;
    }
    
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FileDocument {
        private String contentId;
        private String fileName;
        private String contentType;
        private Long size;
        private String s3Key;
        private String userId;
        private String workspaceId;
        private Instant uploadedAt;
        private Instant lastModified;
        private String processingStatus;
        
        // AI Generated Metadata
        private String extractedText;
        private List<String> tags;
        private List<String> categories;
        private String summary;
        private List<String> keywords;
        private List<String> entities;
        
        // Image specific
        private List<String> imageLabels;
        private List<String> imageObjects;
        private List<String> imageText;
        
        // Permissions
        private String ownerId;
        private List<String> sharedWith;
        private String permission; // read, write, admin
        
        // File metadata
        private String thumbnailUrl;
        private String previewUrl;
        private Boolean isPublic;
        private Boolean isDeleted;
    }
}
