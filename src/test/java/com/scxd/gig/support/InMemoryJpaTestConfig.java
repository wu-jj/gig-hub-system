package com.scxd.gig.support;

import com.scxd.gig.audit.repository.BizEventRepository;
import com.scxd.gig.debug.repository.DebugDefectRepository;
import com.scxd.gig.debug.repository.DebugDispatchRepository;
import com.scxd.gig.debug.repository.DebugFeedbackRepository;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugPrepRecordRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.idempotency.repository.BizRequestRepository;
import com.scxd.gig.notification.repository.BizMessageRepository;
import com.scxd.gig.purchase.repository.PurchaseItemRepository;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;

/**
 * 复测专用的独立内存数据库。仅加载指定实体和仓储，不启动业务应用，
 * 不读取项目数据源配置，不运行初始化脚本或定时任务。
 */
@TestConfiguration(proxyBeanMethods = false)
@EnableTransactionManagement
@EnableJpaRepositories(
        basePackageClasses = {DebugOrderRepository.class, BizRequestRepository.class, PurchaseOrderRepository.class,
                ShiftRepository.class, RepairOrderRepository.class, BizEventRepository.class, BizMessageRepository.class},
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = {
                DebugOrderRepository.class, DebugRoundRepository.class, DebugFeedbackRepository.class,
                DebugDispatchRepository.class, DebugDefectRepository.class, DebugPrepRecordRepository.class, BizRequestRepository.class,
                PurchaseOrderRepository.class, PurchaseItemRepository.class, ShiftRepository.class, DeadlineRepository.class,
                RepairOrderRepository.class, RepairAssignmentRepository.class, BizEventRepository.class, BizMessageRepository.class}))
public class InMemoryJpaTestConfig {

    /** 每个测试上下文使用独立的 H2 库，允许两个事务在不同连接上争用同一行。 */
    @Bean
    DataSource dataSource() {
        return new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;NON_KEYWORDS=USER,ROLE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
    }

    /** 按项目既有物理列名映射建表，关闭上下文时清理。 */
    @Bean
    LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("com.scxd.gig.debug.entity", "com.scxd.gig.idempotency.entity",
                "com.scxd.gig.purchase.entity", "com.scxd.gig.workflow.entity", "com.scxd.gig.organization.entity",
                "com.scxd.gig.repair.entity", "com.scxd.gig.audit.entity", "com.scxd.gig.notification.entity",
                "com.scxd.gig.security.authentication.user.domain", "com.scxd.gig.security.authentication.role.domain");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop",
                "hibernate.physical_naming_strategy", CamelCaseToUnderscoresNamingStrategy.class.getName()));
        return factory;
    }

    @Bean
    JpaTransactionManager transactionManager(EntityManagerFactory factory) {
        return new JpaTransactionManager(factory);
    }
}
