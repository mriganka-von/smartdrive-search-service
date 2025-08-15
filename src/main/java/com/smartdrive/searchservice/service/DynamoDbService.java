package com.smartdrive.searchservice.service;

import com.smartdrive.searchservice.model.SearchRequest;
import com.smartdrive.searchservice.model.SearchResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DynamoDbService {

    private final RestTemplate restTemplate;

    @Value("${app.metadata-service.url:http://localhost:8085}")
    private String metadataServiceUrl;

    public List<SearchResponse.FileDocument> searchFiles(SearchRequest request) {
        log.info("Searching files via metadata service for query: {}", request.getQuery());
        
        try {
            // Call metadata service API
            SearchResponse response = restTemplate.postForObject(
                    metadataServiceUrl + "/api/v1/metadata/search",
                    request,
                    SearchResponse.class
            );
            
            return response != null ? response.getFiles() : List.of();
            
        } catch (Exception e) {
            log.error("Error calling metadata service", e);
            return List.of();
        }
    }

    public SearchResponse.FileDocument getFileDetails(String contentId) {
        log.info("Getting file details via metadata service for contentId: {}", contentId);
        
        try {
            // Call metadata service API
            return restTemplate.getForObject(
                    metadataServiceUrl + "/api/v1/metadata/files/" + contentId,
                    SearchResponse.FileDocument.class
            );
            
        } catch (Exception e) {
            log.error("Error getting file details from metadata service", e);
            return null;
        }
    }
}
