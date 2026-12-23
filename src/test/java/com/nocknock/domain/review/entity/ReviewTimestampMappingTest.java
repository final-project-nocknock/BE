package com.nocknock.domain.review.entity;

import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.mapping.BasicValue;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.LocalDateTimeJavaType;
import org.hibernate.type.descriptor.jdbc.LocalDateTimeJdbcType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReviewTimestampMappingTest {

    @ParameterizedTest
    @ValueSource(strings = {"startedAt", "completedAt"})
    void mapsReviewTimestampsDirectlyToMysqlDatetime(String propertyName) {
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", MySQLDialect.class.getName())
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .build();
        try {
            var metadata = new MetadataSources(registry).addAnnotatedClass(Review.class).buildMetadata();
            var property = metadata.getEntityBinding(Review.class.getName()).getProperty(propertyName);
            var jdbcType = ((BasicValue) property.getValue()).resolve().getJdbcType();

            assertInstanceOf(LocalDateTimeJdbcType.class, jdbcType);
            assertEquals(SqlTypes.TIMESTAMP, jdbcType.getDdlTypeCode());
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    @Test
    void bindsAndReadsUtcDateTimeWithoutApplyingAJdbcCalendar() throws Exception {
        var utcTime = LocalDateTime.parse("2026-12-20T03:27:27.784303");
        var options = mock(WrapperOptions.class);
        when(options.getJdbcTimeZone()).thenReturn(TimeZone.getTimeZone("UTC"));
        var statement = mock(PreparedStatement.class);
        var row = mock(ResultSet.class);
        when(row.getObject(1, LocalDateTime.class)).thenReturn(utcTime);
        var jdbcType = LocalDateTimeJdbcType.INSTANCE;
        var javaType = LocalDateTimeJavaType.INSTANCE;

        jdbcType.getBinder(javaType).bind(statement, utcTime, 1, options);
        var value = jdbcType.getExtractor(javaType).extract(row, 1, options);

        verify(statement).setObject(1, utcTime, SqlTypes.TIMESTAMP);
        assertEquals(utcTime, value);
    }
}
