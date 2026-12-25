package com.nocknock.global.health;

import com.nocknock.global.exception.CustomException;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HealthServiceTest {

    private DataSource dataSource;
    private Connection connection;
    private PreparedStatement statement;
    private ResultSet resultSet;

    private ThreadPoolTaskExecutor reviewExecutor;
    private HealthService healthService;

    @BeforeEach
    void setUp() {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        statement = mock(PreparedStatement.class);
        resultSet = mock(ResultSet.class);

        reviewExecutor = new ThreadPoolTaskExecutor();
        reviewExecutor.setCorePoolSize(1);
        reviewExecutor.setMaxPoolSize(1);
        reviewExecutor.setQueueCapacity(1);
        reviewExecutor.initialize();

        healthService = new HealthService(
                dataSource,
                reviewExecutor
        );
    }

    @AfterEach
    void tearDown() {
        reviewExecutor.shutdown();
    }

    @Test
    void returnsUpWhenDatabaseAndExecutorAreReady() throws SQLException {
        stubDatabaseQuery();

        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(false);

        HealthResponse response = healthService.getReadiness();

        assertEquals("UP", response.status());

        verify(statement).setQueryTimeout(1);
        verify(statement).executeQuery();

        verify(resultSet).close();
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void returnsNotReadyWhenDatabaseConnectionFails() throws SQLException {
        when(dataSource.getConnection())
                .thenThrow(new SQLException(
                        "internal database connection detail"
                ));

        CustomException exception = assertThrows(
                CustomException.class,
                () -> healthService.getReadiness()
        );

        assertSame(
                HealthErrorCode.NOT_READY,
                exception.getErrorCode()
        );

        verifyNoInteractions(connection, statement, resultSet);
    }

    @Test
    void returnsNotReadyWhenDatabaseQueryFails() throws SQLException {
        stubDatabaseQuery();

        when(statement.executeQuery())
                .thenThrow(new SQLException(
                        "internal schema or permission detail"
                ));

        CustomException exception = assertThrows(
                CustomException.class,
                () -> healthService.getReadiness()
        );

        assertSame(
                HealthErrorCode.NOT_READY,
                exception.getErrorCode()
        );

        verify(statement).close();
        verify(connection).close();
        verifyNoInteractions(resultSet);
    }

    @Test
    void returnsNotReadyWhenDatabaseQueryTimesOut() throws SQLException {
        stubDatabaseQuery();

        when(statement.executeQuery())
                .thenThrow(new SQLTimeoutException(
                        "internal query timeout detail"
                ));

        CustomException exception = assertThrows(
                CustomException.class,
                () -> healthService.getReadiness()
        );

        assertSame(
                HealthErrorCode.NOT_READY,
                exception.getErrorCode()
        );

        verify(statement).setQueryTimeout(1);
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void returnsNotReadyWhenExecutorIsNotInitialized() {
        var uninitializedExecutor =
                new ThreadPoolTaskExecutor();

        var service = new HealthService(
                dataSource,
                uninitializedExecutor
        );

        CustomException exception = assertThrows(
                CustomException.class,
                () -> service.getReadiness()
        );

        assertSame(
                HealthErrorCode.NOT_READY,
                exception.getErrorCode()
        );

        verifyNoInteractions(
                dataSource,
                connection,
                statement,
                resultSet
        );
    }

    @Test
    void returnsNotReadyWhenExecutorIsShutdown() {
        reviewExecutor.shutdown();

        CustomException exception = assertThrows(
                CustomException.class,
                () -> healthService.getReadiness()
        );

        assertSame(
                HealthErrorCode.NOT_READY,
                exception.getErrorCode()
        );

        verifyNoInteractions(
                dataSource,
                connection,
                statement,
                resultSet
        );
    }

    @Test
    void restoresOriginalNetworkTimeoutBeforeReturningConnection()
            throws SQLException {
        stubDatabaseQuery();
        when(connection.getNetworkTimeout()).thenReturn(5_000);
        when(statement.executeQuery()).thenReturn(resultSet);

        healthService.getReadiness();

        var order = inOrder(connection, statement, resultSet);
        order.verify(connection).getNetworkTimeout();
        order.verify(connection).setNetworkTimeout(any(), eq(2_000));
        order.verify(connection).prepareStatement(anyString());
        order.verify(statement).setQueryTimeout(1);
        order.verify(statement).executeQuery();
        order.verify(resultSet).next();
        order.verify(resultSet).close();
        order.verify(statement).close();
        order.verify(connection).setNetworkTimeout(any(), eq(5_000));
        order.verify(connection).close();
    }

    @Test
    void keepsAShorterExistingNetworkTimeout() throws SQLException {
        stubDatabaseQuery();
        when(connection.getNetworkTimeout()).thenReturn(500);
        when(statement.executeQuery()).thenReturn(resultSet);

        healthService.getReadiness();

        verify(connection, org.mockito.Mockito.times(2))
                .setNetworkTimeout(any(), eq(500));
    }

    @Test
    void abortsConnectionWhenNetworkTimeoutCannotBeSet()
            throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        doThrow(new SQLException("cannot set timeout"))
                .when(connection).setNetworkTimeout(any(), eq(2_000));

        assertSame(
                HealthErrorCode.NOT_READY,
                assertThrows(
                        CustomException.class,
                        healthService::getReadiness
                ).getErrorCode()
        );

        verify(connection).abort(any());
        verify(connection).close();
        verifyNoInteractions(statement, resultSet);
    }

    @Test
    void evictsHikariConnectionWhenTimeoutRestorationFails()
            throws SQLException {
        var hikari = mock(HikariDataSource.class);
        when(hikari.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);

        doThrow(new SQLException("cannot restore timeout"))
                .when(connection).setNetworkTimeout(any(), eq(0));

        var service = new HealthService(hikari, reviewExecutor);

        assertSame(
                HealthErrorCode.NOT_READY,
                assertThrows(
                        CustomException.class,
                        service::getReadiness
                ).getErrorCode()
        );

        verify(hikari).evictConnection(connection);
        verify(connection).close();
    }

    @Test
    void abortsConnectionWhenQueryFails() throws SQLException {
        stubDatabaseQuery();
        when(statement.executeQuery())
                .thenThrow(new SQLException("query failed"));

        assertThrows(CustomException.class, healthService::getReadiness);

        verify(connection).abort(any());
        verify(connection).close();
    }

    private void stubDatabaseQuery() throws SQLException {
        when(dataSource.getConnection())
                .thenReturn(connection);

        when(connection.prepareStatement(anyString()))
                .thenReturn(statement);
    }
}