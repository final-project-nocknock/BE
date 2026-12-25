package com.nocknock.global.health;

import com.nocknock.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.SQLException;

@Service
public class HealthService {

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

        try (
                var connection = dataSource.getConnection();
                var statement = connection.prepareStatement("""
                        SELECT n.id, r.id, k.id
                        FROM needs n
                        LEFT JOIN reviews r ON r.need_id = n.id
                        LEFT JOIN knocks k ON k.need_id = n.id
                        WHERE 1 = 0
                        """)
        ) {
            statement.setQueryTimeout(1);

            try (var resultSet = statement.executeQuery()) {
                resultSet.next();
            }
        } catch (SQLException exception) {
            throw new CustomException(HealthErrorCode.NOT_READY);
        }

        return new HealthResponse("UP");
    }
}