package com.nocknock.domain.user.entity;

import com.nocknock.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.util.Objects;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(
        name = "users",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_users_email",
                        columnNames = "email"
                )
        }
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "user_type", nullable = false, length = 20)
    private UserType userType;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "onboarding_completed_at")
    private LocalDateTime onboardingCompletedAt;

    private User(String email, String passwordHash) {
        this.userType = UserType.MEMBER;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public static User createMember(String email, String passwordHash) {
        return new User(email, passwordHash);
    }

    public void updateOnboardingCompletion(LocalDateTime completedAt) {
        Objects.requireNonNull(completedAt, "온보딩 완료 시각은 필수입니다.");

        if (onboardingCompletedAt == null) {
            onboardingCompletedAt = completedAt;
        }
    }
}