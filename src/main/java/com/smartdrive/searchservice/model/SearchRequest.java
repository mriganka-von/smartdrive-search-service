package com.smartdrive.searchservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchRequest {
    
    @NotBlank(message = "Search query is required")
    private String query;
    
    private String userId;
    private String workspaceId;
    private List<String> fileTypes;
    private List<String> tags;
    private List<String> categories;
    private String dateFrom;
    private String dateTo;
    private Long minSize;
    private Long maxSize;
    private String sortBy; // name, size, date, relevance
    private String sortOrder; // asc, desc
    
    @Min(value = 1, message = "Page must be at least 1")
    private Integer page = 1;
    
    @Min(value = 1, message = "Size must be at least 1")
    private Integer size = 20;
    
    private Boolean includeShared = true;
    private Boolean includeDeleted = false;
    private String searchType; // text, image, document, all
}
