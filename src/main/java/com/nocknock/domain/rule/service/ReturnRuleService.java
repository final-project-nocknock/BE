package com.nocknock.domain.rule.service;

import com.nocknock.domain.knock.entity.ReturnReason;
import com.nocknock.domain.rule.entity.Rule;
import com.nocknock.domain.rule.repository.RuleRepository;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReturnRuleService {

    private final RuleRepository ruleRepository;
    private final UserRepository userRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void createRules(long userId, long categoryId, long knockId, long productId, long advertiserId,
                            List<String> reasons, String memo) {
        if (reasons.contains(ReturnReason.UNWANTED_BRAND.name())) {
            // Different needs must share a lock even before the first block exists.
            userRepository.findByIdForUpdate(userId)
                    .orElseThrow(() -> new CustomException(GlobalErrorCode.INTERNAL_SERVER_ERROR));
            if (ruleRepository.countActiveAdvertiserBlocks(userId, Long.toString(advertiserId)) == 0) {
                ruleRepository.save(new Rule(userId, null, Rule.Type.BLOCK_ADVERTISER,
                        Map.of("advertiserId", advertiserId), knockId));
            }
        }
        if (reasons.contains(ReturnReason.DESIGN_MISMATCH.name())) {
            ruleRepository.save(new Rule(userId, categoryId, Rule.Type.AVOID_DESIGN,
                    Map.of("productId", productId), knockId));
        }
        if (reasons.contains(ReturnReason.SIMILAR_OWNED.name())) {
            ruleRepository.save(new Rule(userId, categoryId, Rule.Type.SIMILAR_OWNED,
                    Map.of("productId", productId), knockId));
        }
        if (reasons.contains(ReturnReason.OTHER.name())) {
            ruleRepository.save(new Rule(userId, categoryId, Rule.Type.MEMO, Map.of("memo", memo), knockId));
        }
    }
}
