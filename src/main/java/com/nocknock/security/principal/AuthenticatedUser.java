package com.nocknock.security.principal;

import java.security.Principal;
import java.util.Objects;

public record AuthenticatedUser(Long userId) implements Principal {

    public AuthenticatedUser {
        Objects.requireNonNull(userId);
    }

    @Override
    public String getName() {
        return userId.toString();
    }
}