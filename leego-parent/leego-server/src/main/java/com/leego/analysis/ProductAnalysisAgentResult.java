package com.leego.analysis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ProductAnalysisAgentResult(
        String analysis,
        String legalWarning,
        String culturalHeritage,
        String zeroCostAlternative,
        List<String> risks,
        List<String> alternatives,
        LigouScoreInput scores,
        List<String> usedEvidenceIds,
        List<String> missingEvidence
) {
}
