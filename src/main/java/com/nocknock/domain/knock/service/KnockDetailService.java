package com.nocknock.domain.knock.service;

import com.nocknock.domain.knock.dto.response.KnockDetailResponse;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.Check;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.Feature;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.ProductDetail;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.knock.repository.KnockQueryRepository;
import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class KnockDetailService {

    private final KnockRepository knockRepository;
    private final KnockQueryRepository knockQueryRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional
    public KnockDetailResponse getKnock(long userId, long knockId) {
        if (knockId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        var knock = knockRepository.findOwnedByIdForUpdate(knockId, userId)
                .orElseThrow(() -> new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));
        var product = knockQueryRepository.findProductDetails(knock.getProductId())
                .orElseThrow(() -> new IllegalStateException("지원서 상품을 찾을 수 없습니다."));
        var features = readFeatures(product.features());
        var color = features.stream()
                .filter(feature -> "색상".equals(feature.name()))
                .map(Feature::value)
                .filter(value -> !value.isBlank())
                .findFirst().orElse(null);
        var checks = knock.getChecks().stream()
                .map(check -> new Check(
                        (String) check.get("conditionType"), (String) check.get("content"),
                        (String) check.get("result"), (String) check.get("evidence")
                )).toList();
        knock.open(LocalDateTime.now(clock));
        return new KnockDetailResponse(knock.getId(), knock.getNeedId(), knock.getReviewId(), knock.getStatus(),
                new ProductDetail(product.name(), product.advertiserName(), product.price(), color,
                        product.imageUrl(), features), checks);
    }

    private List<Feature> readFeatures(String json) {
        var array = objectMapper.readTree(json);
        if (!array.isArray()) {
            throw new IllegalStateException("지원서 상품 특징은 JSON 배열이어야 합니다.");
        }

        List<Feature> features = new ArrayList<>();
        for (var feature : array) {
            if (feature.isString()) {
                String[] parts = feature.asString().split(":", 2);
                String value = parts.length == 2 ? parts[1].strip() : "";
                features.add(new Feature(parts[0].strip(), value));
            } else {
                var name = feature.path("name");
                var value = feature.path("value");
                if (!name.isString() || !value.isString()) {
                    throw new IllegalStateException("지원서 상품 특징 형식이 올바르지 않습니다.");
                }
                features.add(new Feature(name.asString(), value.asString()));
            }
        }
        return List.copyOf(features);
    }
}
