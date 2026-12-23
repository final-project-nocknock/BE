package com.nocknock.domain.review.dto;

import com.nocknock.domain.rule.entity.Rule;

import java.util.List;

public record ReviewPreference(Rule.Type type, List<String> exampleFeatures, String memo) {
}
