package com.nocknock.domain.knock.dto.response;

import com.nocknock.domain.knock.entity.Knock;

public record KnockAdmitResponse(long knockId, Knock.Status status) {
}
