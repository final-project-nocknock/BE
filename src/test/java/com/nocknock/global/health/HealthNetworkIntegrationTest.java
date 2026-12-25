package com.nocknock.global.health;

import com.nocknock.global.exception.CustomException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

@Testcontainers
class HealthNetworkIntegrationTest {

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Test
    void boundsLostResponsesEvictsConnectionAndRecovers() throws Exception {
        var source = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(),
                MYSQL.getUsername(),
                MYSQL.getPassword()
        );

        new ResourceDatabasePopulator(
                new ClassPathResource("db/01_erdcloud_import.sql")
        ).execute(source);

        try (var proxy = new ResponseDroppingProxy(
                MYSQL.getHost(),
                MYSQL.getMappedPort(3306)
        )) {
            var config = new HikariConfig();
            config.setJdbcUrl(
                    "jdbc:mysql://127.0.0.1:" + proxy.port()
                            + "/" + MYSQL.getDatabaseName()
                            + "?sslMode=DISABLED"
                            + "&allowPublicKeyRetrieval=true"
                            + "&socketTimeout=7000"
            );
            config.setUsername(MYSQL.getUsername());
            config.setPassword(MYSQL.getPassword());
            config.setMinimumIdle(0);
            config.setMaximumPoolSize(1);
            config.setConnectionTimeout(5_000);
            config.setValidationTimeout(1_000);

            try (var pool = new HikariDataSource(config)) {
                var executor = new ThreadPoolTaskExecutor();
                executor.initialize();

                try {
                    long originalConnectionId;

                    try (var connection = pool.getConnection()) {
                        originalConnectionId = connectionId(connection);
                        assertEquals(
                                7_000,
                                connection.getNetworkTimeout()
                        );
                    }

                    assertEquals(
                            "UP",
                            new HealthService(pool, executor)
                                    .getReadiness().status()
                    );

                    try (var connection = pool.getConnection()) {
                        assertEquals(
                                originalConnectionId,
                                connectionId(connection)
                        );
                        assertEquals(
                                7_000,
                                connection.getNetworkTimeout()
                        );
                    }

                    var observedPool = spy(pool);

                    doAnswer(invocation -> {
                        Connection connection =
                                (Connection) invocation.callRealMethod();

                        // 연결 획득·검증 후부터 실제 서버 응답을 전달하지 않는다.
                        proxy.dropResponses = true;
                        return connection;
                    }).when(observedPool).getConnection();

                    var service = new HealthService(
                            observedPool,
                            executor
                    );

                    try {
                        assertTimeoutPreemptively(
                                Duration.ofSeconds(6),
                                () -> {
                                    var failure = assertThrows(
                                            CustomException.class,
                                            service::getReadiness
                                    );
                                    assertSame(
                                            HealthErrorCode.NOT_READY,
                                            failure.getErrorCode()
                                    );
                                }
                        );
                    } finally {
                        proxy.dropResponses = false;
                    }

                    try (var connection = pool.getConnection()) {
                        assertNotEquals(
                                originalConnectionId,
                                connectionId(connection)
                        );
                        assertEquals(
                                7_000,
                                connection.getNetworkTimeout()
                        );
                    }

                    assertEquals(
                            "UP",
                            new HealthService(pool, executor)
                                    .getReadiness().status()
                    );
                } finally {
                    executor.shutdown();
                }
            }
        }
    }

    private long connectionId(Connection connection) throws Exception {
        try (
                var statement = connection.createStatement();
                var result = statement.executeQuery(
                        "SELECT CONNECTION_ID()"
                )
        ) {
            assertTrue(result.next());
            return result.getLong(1);
        }
    }

    private static final class ResponseDroppingProxy
            implements AutoCloseable {

        private final ServerSocket listener;
        private final ExecutorService workers =
                Executors.newVirtualThreadPerTaskExecutor();
        private final List<Socket> sockets =
                new CopyOnWriteArrayList<>();

        private final String host;
        private final int upstreamPort;

        private volatile boolean dropResponses;
        private volatile boolean closed;

        private ResponseDroppingProxy(
                String host,
                int upstreamPort
        ) throws IOException {
            this.host = host;
            this.upstreamPort = upstreamPort;

            listener = new ServerSocket(
                    0,
                    50,
                    InetAddress.getByName("127.0.0.1")
            );

            workers.submit(this::acceptConnections);
        }

        private int port() {
            return listener.getLocalPort();
        }

        private void acceptConnections() {
            while (!closed) {
                try {
                    Socket client = listener.accept();
                    sockets.add(client);

                    Socket server = new Socket(host, upstreamPort);
                    sockets.add(server);

                    workers.submit(() -> relay(client, server, false));
                    workers.submit(() -> relay(server, client, true));
                } catch (IOException exception) {
                    if (!closed) {
                        throw new IllegalStateException(
                                "테스트 프록시 연결 실패",
                                exception
                        );
                    }
                }
            }
        }

        private void relay(
                Socket from,
                Socket to,
                boolean serverResponse
        ) {
            try {
                byte[] buffer = new byte[8192];
                int count;

                while ((count = from.getInputStream().read(buffer)) != -1) {
                    if (!serverResponse || !dropResponses) {
                        to.getOutputStream().write(buffer, 0, count);
                        to.getOutputStream().flush();
                    }
                }
            } catch (IOException ignored) {
                // 타임아웃 또는 테스트 정리에 따른 소켓 종료를 허용한다.
            } finally {
                closeSocket(from);
                closeSocket(to);
            }
        }

        private void closeSocket(Socket socket) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // 나머지 테스트 소켓도 계속 정리한다.
            }
        }

        @Override
        public void close() throws Exception {
            closed = true;
            listener.close();
            sockets.forEach(this::closeSocket);

            workers.shutdownNow();
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
        }
    }
}