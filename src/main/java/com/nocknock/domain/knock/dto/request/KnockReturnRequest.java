package com.nocknock.domain.knock.dto.request;

import com.nocknock.domain.knock.entity.ReturnReason;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.global.exception.CustomException;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.EnumSet;
import java.util.List;

public record KnockReturnRequest(
        @NotNull
        @ArraySchema(arraySchema = @Schema(description = "선택한 이유 목록. 건너뛰려면 빈 배열을 보냅니다."),
                schema = @Schema(implementation = ReturnReason.class))
        @JsonDeserialize(contentUsing = KnockReturnRequest.StringDeserializer.class)
        List<String> reasons,

        @Schema(description = "OTHER를 선택했을 때 작성하는 메모", maxLength = 50, nullable = true)
        @JsonDeserialize(using = KnockReturnRequest.StringDeserializer.class)
        String memo
) {
    public void validateFeedback() {
        var selectedReasons = EnumSet.noneOf(ReturnReason.class);
        for (String reason : reasons) {
            if (reason == null) {
                throw new CustomException(KnockErrorCode.INVALID_FEEDBACK);
            }
            try {
                if (!selectedReasons.add(ReturnReason.valueOf(reason))) {
                    throw new CustomException(KnockErrorCode.INVALID_FEEDBACK);
                }
            } catch (IllegalArgumentException exception) {
                throw new CustomException(KnockErrorCode.INVALID_FEEDBACK);
            }
        }

        boolean hasOtherReason = selectedReasons.contains(ReturnReason.OTHER);
        if ((memo != null) != hasOtherReason
                || (memo != null && (memo.isBlank() || memo.codePointCount(0, memo.length()) > 50))) {
            throw new CustomException(KnockErrorCode.INVALID_FEEDBACK);
        }
    }

    static class StringDeserializer extends ValueDeserializer<String> {
        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                return context.reportInputMismatch(String.class, "Expected a JSON string");
            }
            return parser.getString();
        }
    }
}
