package com.scxd.gig.app.server.workbench.repository;

import com.scxd.gig.debug.entity.DebugOrder;
import jakarta.persistence.EntityManager;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.LocalDateTimeJavaType;
import org.hibernate.type.descriptor.jdbc.JdbcType;
import org.springframework.jdbc.core.SqlTypeValue;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/** 以现有工单实体的 Hibernate 时间映射读写工作台查询参数和结果。 */
public record WorkbenchTimestamp(JdbcType jdbcType, WrapperOptions options) {

    public static WorkbenchTimestamp from(EntityManager entityManager) {
        SharedSessionContractImplementor session = entityManager.unwrap(SharedSessionContractImplementor.class);
        JdbcType jdbcType = session.getFactory().getMappingMetamodel().getEntityDescriptor(DebugOrder.class)
                .findAttributeMapping("createdTime").getSingleJdbcMapping().getJdbcType();
        return new WorkbenchTimestamp(jdbcType, session);
    }

    public SqlTypeValue parameter(LocalDateTime time) {
        return (statement, index, sqlType, typeName) ->
                jdbcType.getBinder(LocalDateTimeJavaType.INSTANCE).bind(statement, time, index, options);
    }

    public LocalDateTime read(ResultSet row, String column) throws SQLException {
        return jdbcType.getExtractor(LocalDateTimeJavaType.INSTANCE).extract(row, row.findColumn(column), options);
    }
}
