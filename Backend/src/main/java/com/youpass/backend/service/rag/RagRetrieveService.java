package com.youpass.backend.service.rag;


import com.youpass.backend.dto.request.SearchVectorDbRequest;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;

// chuc chinh la tiem kiem tai lieu roi tra ve List<Document>
@Service
@RequiredArgsConstructor
public class RagRetrieveService {

    private final VectorStore vectorStore;

    public List<Document> searchDocument(@NonNull SearchVectorDbRequest request) {


        String filter;
        if (request.getSkill() != null && !request.getSkill().isBlank()) {
            filter = String.format("skill == '%s' && category == '%s'",
                    request.getSkill().toUpperCase(),
                    request.getCategory().toLowerCase());
        } else {
            filter = String.format("category == '%s'",
                    request.getCategory().toLowerCase());
        }
        return vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(request.getQuery())
                        .topK(request.getTopK())
                        .filterExpression(filter)
                        .similarityThreshold(request.getSimilarityThreshold())
                        .build()
        );
    }
}
