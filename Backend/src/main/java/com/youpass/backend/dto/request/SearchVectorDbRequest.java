package com.youpass.backend.dto.request;


import lombok.Builder;
import lombok.Getter;
import lombok.Setter;


@Getter
@Builder
public class SearchVectorDbRequest {
    private String query;
    private String skill;
    private String category;
    private int topK;
    private double similarityThreshold;
}

/*

* String query, String skill, String category, int topK, double threshold*/