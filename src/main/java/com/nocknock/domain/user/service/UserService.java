package com.nocknock.domain.user.service;

import com.nocknock.domain.user.dto.response.UserResponse;
import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public UserResponse getUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new CustomException(GlobalErrorCode.UNAUTHORIZED)
                );

        return UserResponse.from(user);
    }
}