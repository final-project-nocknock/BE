package com.nocknock.global.health;

import com.nocknock.global.exception.CustomException;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Executor;

@Service
public class HealthService {

    private static final int QUERY_TIMEOUT_SECONDS = 1;
    private static final int NETWORK_TIMEOUT_MILLIS = 2_000;
    private static final Executor NETWORK_TIMEOUT_EXECUTOR = Runnable::run;

    private final DataSource dataSource;
    private final ThreadPoolTaskExecutor reviewExecutor;

    public HealthService(
            DataSource dataSource,
            @Qualifier("reviewExecutor")
            ThreadPoolTaskExecutor reviewExecutor
    ) {
        this.dataSource = dataSource;
        this.reviewExecutor = reviewExecutor;
    }

    public HealthResponse getReadiness() {
        try {
            var executor = reviewExecutor.getThreadPoolExecutor();

            if (executor.isShutdown() || executor.isTerminated()) {
                throw new CustomException(HealthErrorCode.NOT_READY);
            }
        } catch (IllegalStateException exception) {
            throw new CustomException(HealthErrorCode.NOT_READY);
        }

        try (var connection = dataSource.getConnection()) {
            try {
                int originalTimeout = connection.getNetworkTimeout();
                int probeTimeout = originalTimeout > 0
                        ? Math.min(originalTimeout, NETWORK_TIMEOUT_MILLIS)
                        : NETWORK_TIMEOUT_MILLIS;

                connection.setNetworkTimeout(
                        NETWORK_TIMEOUT_EXECUTOR,
                        probeTimeout
                );

                try (var statement = connection.prepareStatement("""
                        SELECT n.id, r.id, k.id
                        FROM needs n
                        LEFT JOIN reviews r ON r.need_id = n.id
                        LEFT JOIN knocks k ON k.need_id = n.id
                        WHERE 1 = 0
                        """)) {
                    statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);

                    try (var resultSet = statement.executeQuery()) {
                        resultSet.next();
                    }
                }

                connection.setNetworkTimeout(
                        NETWORK_TIMEOUT_EXECUTOR,
                        originalTimeout
                );
            } catch (SQLException | RuntimeException exception) {
                discardConnection(connection, exception);
                throw exception;
            }
        } catch (SQLException | RuntimeException exception) {
            throw new CustomException(HealthErrorCode.NOT_READY);
        }

        return new HealthResponse("UP");
    }

    private void discardConnection(Connection connection, Exception failure) {
        if (dataSource instanceof HikariDataSource hikariDataSource) {
            try {
                hikariDataSource.evictConnection(connection);
                return;
            } catch (RuntimeException exception) {
                failure.addSuppressed(exception);
            }
        }

        try {
            connection.abort(NETWORK_TIMEOUT_EXECUTOR);
        } catch (SQLException | RuntimeException exception) {
            failure.addSuppressed(exception);
        }
    }
}