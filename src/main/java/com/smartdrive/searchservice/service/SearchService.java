package com.smartdrive.searchservice.service;

import com.smartdrive.searchservice.model.SearchRequest;
import com.smartdrive.searchservice.model.SearchResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.NativeSearchQuery;
import org.springframework.data.elasticsearch.core.query.NativeSearchQueryBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SearchService {

    private final ElasticsearchOperations elasticsearchOperations;
    private final DynamoDbService dynamoDbService;

    @CircuitBreaker(name = "search-service", fallbackMethod = "searchFallback")
    @Cacheable(value = "search-results", key = "#request.cacheKey", unless = "#result.files.isEmpty()")
    public SearchResponse search(SearchRequest request) {
        long startTime = System.currentTimeMillis();
        log.info("Processing search request: {}", request.getQuery());
        
        try {
            // Build Elasticsearch query
            NativeSearchQueryBuilder queryBuilder = buildSearchQuery(request);
            NativeSearchQuery searchQuery = queryBuilder.build();
            
            // Execute search
            SearchHits<SearchResponse.FileDocument> searchHits = 
                elasticsearchOperations.search(searchQuery, SearchResponse.FileDocument.class);
            
            // Convert results
            List<SearchResponse.FileDocument> files = searchHits.getSearchHits().stream()
                    .map(SearchHit::getContent)
                    .collect(Collectors.toList());
            
            // Build response
            SearchResponse response = SearchResponse.builder()
                    .files(files)
                    .metadata(buildSearchMetadata(searchHits, request, System.currentTimeMillis() - startTime))
                    .cacheKey(generateCacheKey(request))
                    .fromCache(false)
                    .build();
            
            log.info("Search completed in {}ms, found {} results", 
                    System.currentTimeMillis() - startTime, files.size());
            
            return response;
            
        } catch (Exception e) {
            log.error("Error during search", e);
            throw new RuntimeException("Search failed", e);
        }
    }

    public SearchResponse searchFallback(SearchRequest request, Exception e) {
        log.warn("Search fallback triggered for query: {}", request.getQuery(), e);
        
        // Fallback to basic DynamoDB search
        List<SearchResponse.FileDocument> files = dynamoDbService.searchFiles(request);
        
        return SearchResponse.builder()
                .files(files)
                .metadata(SearchResponse.SearchMetadata.builder()
                        .totalHits((long) files.size())
                        .page(request.getPage())
                        .size(request.getSize())
                        .searchTimeMs(0L)
                        .searchTimestamp(Instant.now())
                        .build())
                .cacheKey(generateCacheKey(request))
                .fromCache(false)
                .build();
    }

    private NativeSearchQueryBuilder buildSearchQuery(SearchRequest request) {
        NativeSearchQueryBuilder queryBuilder = new NativeSearchQueryBuilder();
        
        // Main search query
        if (StringUtils.hasText(request.getQuery())) {
            queryBuilder.withQuery(org.elasticsearch.index.query.QueryBuilders.multiMatchQuery(
                    request.getQuery(),
                    "fileName^3", "extractedText^2", "summary^2", "tags", "keywords", "entities"
            ));
        }
        
        // User and workspace filtering
        if (StringUtils.hasText(request.getUserId())) {
            queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.termQuery("userId", request.getUserId()));
        }
        
        if (StringUtils.hasText(request.getWorkspaceId())) {
            queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.termQuery("workspaceId", request.getWorkspaceId()));
        }
        
        // File type filtering
        if (request.getFileTypes() != null && !request.getFileTypes().isEmpty()) {
            queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.termsQuery("contentType", request.getFileTypes()));
        }
        
        // Tags filtering
        if (request.getTags() != null && !request.getTags().isEmpty()) {
            queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.termsQuery("tags", request.getTags()));
        }
        
        // Categories filtering
        if (request.getCategories() != null && !request.getCategories().isEmpty()) {
            queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.termsQuery("categories", request.getCategories()));
        }
        
        // Date range filtering
        if (StringUtils.hasText(request.getDateFrom()) || StringUtils.hasText(request.getDateTo())) {
            org.elasticsearch.index.query.QueryBuilders.rangeQuery("uploadedAt")
                    .gte(request.getDateFrom())
                    .lte(request.getDateTo());
        }
        
        // Size range filtering
        if (request.getMinSize() != null || request.getMaxSize() != null) {
            org.elasticsearch.index.query.QueryBuilders.rangeQuery("size")
                    .gte(request.getMinSize())
                    .lte(request.getMaxSize());
        }
        
        // Exclude deleted files unless specifically requested
        if (!Boolean.TRUE.equals(request.getIncludeDeleted())) {
            queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.termQuery("isDeleted", false));
        }
        
        // Search type filtering
        if (StringUtils.hasText(request.getSearchType()) && !"all".equals(request.getSearchType())) {
            switch (request.getSearchType().toLowerCase()) {
                case "image":
                    queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.existsQuery("imageLabels"));
                    break;
                case "document":
                    queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.existsQuery("extractedText"));
                    break;
                case "text":
                    queryBuilder.withFilter(org.elasticsearch.index.query.QueryBuilders.existsQuery("extractedText"));
                    break;
            }
        }
        
        // Pagination
        int from = (request.getPage() - 1) * request.getSize();
        queryBuilder.withPageable(org.springframework.data.domain.PageRequest.of(from, request.getSize()));
        
        // Sorting
        if (StringUtils.hasText(request.getSortBy())) {
            String sortField = getSortField(request.getSortBy());
            String sortOrder = "desc".equalsIgnoreCase(request.getSortOrder()) ? "desc" : "asc";
            queryBuilder.withSort(org.springframework.data.elasticsearch.core.query.Sort.by(
                    org.springframework.data.elasticsearch.core.query.Sort.Direction.fromString(sortOrder),
                    sortField
            ));
        } else {
            // Default sort by relevance
            queryBuilder.withSort(org.springframework.data.elasticsearch.core.query.Sort.by(
                    org.springframework.data.elasticsearch.core.query.Sort.Direction.DESC,
                    "_score"
            ));
        }
        
        return queryBuilder;
    }

    private String getSortField(String sortBy) {
        return switch (sortBy.toLowerCase()) {
            case "name" -> "fileName.keyword";
            case "size" -> "size";
            case "date" -> "uploadedAt";
            case "modified" -> "lastModified";
            default -> "_score";
        };
    }

    private SearchResponse.SearchMetadata buildSearchMetadata(SearchHits<SearchResponse.FileDocument> searchHits, 
                                                             SearchRequest request, long searchTimeMs) {
        long totalHits = searchHits.getTotalHits();
        int totalPages = (int) Math.ceil((double) totalHits / request.getSize());
        
        return SearchResponse.SearchMetadata.builder()
                .totalHits(totalHits)
                .page(request.getPage())
                .size(request.getSize())
                .totalPages(totalPages)
                .searchTimeMs(searchTimeMs)
                .searchTimestamp(Instant.now())
                .build();
    }

    private String generateCacheKey(SearchRequest request) {
        return String.format("search:%s:%s:%s:%s:%s:%s:%s:%s:%s:%s:%s:%s:%s:%s:%s:%s",
                request.getQuery(),
                request.getUserId(),
                request.getWorkspaceId(),
                request.getFileTypes(),
                request.getTags(),
                request.getCategories(),
                request.getDateFrom(),
                request.getDateTo(),
                request.getMinSize(),
                request.getMaxSize(),
                request.getSortBy(),
                request.getSortOrder(),
                request.getPage(),
                request.getSize(),
                request.getIncludeShared(),
                request.getIncludeDeleted(),
                request.getSearchType()
        );
    }

    @Cacheable(value = "file-details", key = "#contentId")
    public SearchResponse.FileDocument getFileDetails(String contentId) {
        log.info("Getting file details for contentId: {}", contentId);
        
        // Try Elasticsearch first
        try {
            NativeSearchQuery query = new NativeSearchQueryBuilder()
                    .withQuery(org.elasticsearch.index.query.QueryBuilders.termQuery("contentId", contentId))
                    .build();
            
            SearchHits<SearchResponse.FileDocument> searchHits = 
                elasticsearchOperations.search(query, SearchResponse.FileDocument.class);
            
            if (!searchHits.isEmpty()) {
                return searchHits.getSearchHit(0).getContent();
            }
        } catch (Exception e) {
            log.warn("Elasticsearch lookup failed for contentId: {}", contentId, e);
        }
        
        // Fallback to DynamoDB
        return dynamoDbService.getFileDetails(contentId);
    }

    public void invalidateCache(String cacheKey) {
        log.info("Invalidating cache for key: {}", cacheKey);
        // This would typically use RedisTemplate to delete the key
        // For now, we'll rely on Spring's cache abstraction
    }
}
