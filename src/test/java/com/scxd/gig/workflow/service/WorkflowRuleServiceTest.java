package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.workflow.command.SaveWorkflowRuleCommand;
import com.scxd.gig.workflow.dto.WorkflowRuleDTO;
import com.scxd.gig.workflow.entity.WorkflowRule;
import com.scxd.gig.workflow.repository.WorkflowRuleRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.math.BigDecimal.valueOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 验证车间规则的默认值、版本与审计，授权范围由 WorkflowScopeService 单独验证。 */
class WorkflowRuleServiceTest {

    private final WorkflowRuleRepository rules = mock(WorkflowRuleRepository.class);
    private final WorkflowScopeService scope = mock(WorkflowScopeService.class);
    private final CurrentOperatorService operators = mock(CurrentOperatorService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final WorkflowRuleService service = new WorkflowRuleService(rules, scope, operators, users, audit);
    private final OperatorContext operator = new OperatorContext(8L, "manager", null, "张经理",
            3L, 5L, Set.of(), "WEB", Set.of());
    private final LocalDateTime originalTime = LocalDateTime.of(2026, 12, 1, 8, 30);

    @Test
    @DisplayName("未配置车间按默认分钟数返回版本零，读取不建记录")
    void defaultsAreReadOnly() {
        readable(5L, false);
        assertThat(service.get(5L)).isEqualTo(new WorkflowRuleDTO(5L, 10, 15, 30, 30, 30, 15,
                0, null, null, null, false));
        verify(rules).findById(5L);
        verifyNoMoreInteractions(rules);
        verifyNoInteractions(audit, users);
    }

    @Test
    @DisplayName("只读取指定车间已保存的规则和维护人，后台计时读取其他车间仍取默认值")
    void readsByWorkshop() {
        readable(5L, true);
        existingRule();
        assertThat(service.get(5L)).isEqualTo(originalDto());
        WorkflowRule fallback = service.effective(6L);
        assertThat(fallback.getWorkshopId()).isEqualTo(6L);
        assertThat(fallback.getReceiptTimeoutMinutes()).isEqualTo(30);
        assertThat(fallback.getVersion()).isZero();
        verify(operators, only()).current();
        verify(rules, never()).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("首次调整保存版本一并在同一条审计中保留调整前后规则")
    void savesFirstChangeAndAuditsBothSnapshots() {
        when(scope.lockForSave(5L)).thenReturn(operator);
        when(rules.save(any(WorkflowRule.class))).thenAnswer(call -> call.getArgument(0));
        WorkflowRuleDTO result = service.save(command(12, 28, 0));
        assertThat(result.updatedAt()).isNotNull();
        assertThat(result).isEqualTo(new WorkflowRuleDTO(5L, 9, 12, 28, 40, 45, 16,
                1, 8L, "张经理", result.updatedAt(), true));
        var writes = inOrder(scope, rules, audit);
        writes.verify(scope).lockForSave(5L);
        writes.verify(rules).findById(5L);
        writes.verify(rules).save(any(WorkflowRule.class));
        var event = ArgumentCaptor.forClass(AuditCommand.class);
        writes.verify(audit).record(event.capture());
        verifyNoMoreInteractions(audit);
        assertThat(event.getValue().businessType()).isEqualTo(AuditBusinessType.ACCOUNT);
        assertThat(event.getValue().businessNo()).isEqualTo("WORKFLOW_RULE-5");
        assertThat(event.getValue().action()).isEqualTo("WORKFLOW_RULE_SAVE");
        WorkflowRuleDTO before = new WorkflowRuleDTO(5L, 10, 15, 30, 30, 30, 15,
                0, null, null, null, true);
        assertThat(event.getValue().detail()).containsSubsequence(JsonUtil.writeAsString(before),
                JsonUtil.writeAsString(result));
    }

    @Test
    @DisplayName("版本过期时即使提交值相同也报告冲突，不能覆盖既有记录")
    void staleVersionCannotOverwrite() {
        when(scope.lockForSave(5L)).thenReturn(operator);
        WorkflowRule rule = existingRule();
        for (int timeout : new int[]{28, 35}) {
            assertThatThrownBy(() -> service.save(command(12, timeout, 0)))
                    .isInstanceOf(BusinessConflictException.class).hasMessageContaining("重新加载");
        }
        assertThat(WorkflowRuleDTO.of(rule, "李厂长", true)).isEqualTo(originalDto());
        verify(rules, never()).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("原样提交默认值或已配置值不落库，不更新版本、维护人和时间，不生成审计")
    void unchangedRulesDoNotWrite() {
        when(scope.lockForSave(5L)).thenReturn(operator);
        WorkflowRuleDTO result = service.save(new SaveWorkflowRuleCommand(5L, valueOf(10), valueOf(15),
                valueOf(30), valueOf(30), valueOf(30), valueOf(15), 0L));
        assertThat(result.version()).isZero();
        assertThat(result.updatedAt()).isNull();
        WorkflowRule rule = existingRule();
        assertThat(service.save(command(12, 28, 1))).isEqualTo(originalDto());
        assertThat(WorkflowRuleDTO.of(rule, "李厂长", true)).isEqualTo(originalDto());
        verify(rules, never()).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("接单催办等于或晚于未回应上报时拒绝保存")
    void reminderMustPrecedeTimeout() {
        when(scope.lockForSave(5L)).thenReturn(operator);
        for (int reminder : new int[]{30, 31}) {
            assertThatThrownBy(() -> service.save(command(reminder, 30, 0)))
                    .isInstanceOf(ServiceException.class).hasMessageContaining("必须早于");
        }
        verify(rules, never()).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("表单要求正车间编号、非负版本和六个必填整数分钟，分别检查上下界")
    void validatesEveryField() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            var type = SaveWorkflowRuleCommand.class;
            assertThat(validator.validate(command(12, 28, 0))).isEmpty();
            assertThat(validator.validateValue(type, "workshopId", null)).isNotEmpty();
            assertThat(validator.validateValue(type, "workshopId", 0L)).isNotEmpty();
            assertThat(validator.validateValue(type, "version", null)).isNotEmpty();
            assertThat(validator.validateValue(type, "version", -1L)).isNotEmpty();
            Map.of("beforeShiftMinutes", 180, "handoverMinutes", 180, "receiptReminderMinutes", 1440,
                    "receiptTimeoutMinutes", 1440, "confirmationTimeoutMinutes", 1440, "escalationMinutes", 1440)
                    .forEach((field, max) -> {
                        assertThat(validator.validateValue(type, field, BigDecimal.ONE)).as(field).isEmpty();
                        assertThat(validator.validateValue(type, field, valueOf(max))).as(field).isEmpty();
                        assertThat(validator.validateValue(type, field, null)).as(field).isNotEmpty();
                        assertThat(validator.validateValue(type, field, BigDecimal.ZERO)).as(field).isNotEmpty();
                        assertThat(validator.validateValue(type, field, valueOf(max + 1))).as(field).isNotEmpty();
                        assertThat(validator.validateValue(type, field, new BigDecimal("1.5"))).as(field).isNotEmpty();
                    });
        }
    }

    @Test
    @DisplayName("JSON 小数在反序列化后仍由表单校验拒绝，不能截断为整数")
    void decimalJsonIsNotTruncated() throws Exception {
        SaveWorkflowRuleCommand input = JsonUtil.readType("""
                {"workshopId":5,"version":0,"beforeShiftMinutes":10,"receiptReminderMinutes":12.5,
                 "receiptTimeoutMinutes":30,"confirmationTimeoutMinutes":30,"escalationMinutes":30,
                 "handoverMinutes":15}
                """, SaveWorkflowRuleCommand.class);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(input))
                    .extracting(violation -> violation.getPropertyPath().toString())
                    .containsExactly("receiptReminderMinutes");
        }
    }

    @Test
    @DisplayName("车间标识和版本号不能把小数截断成其他合法编号")
    void fractionalIdentifiersAreRejected() {
        for (String field : Set.of("workshopId", "version")) {
            String input = "{\"" + field + "\":5.9}";
            assertThatThrownBy(() -> JsonUtil.SERIALIZER.readValue(input, SaveWorkflowRuleCommand.class))
                    .hasRootCauseInstanceOf(ArithmeticException.class);
        }
    }

    private void readable(Long id, boolean editable) {
        Workshop workshop = new Workshop();
        workshop.setId(id);
        when(operators.current()).thenReturn(operator);
        when(scope.readable(operator, id)).thenReturn(workshop);
        when(scope.editable(operator, workshop)).thenReturn(editable);
    }

    private WorkflowRule existingRule() {
        WorkflowRule rule = WorkflowRule.defaults(5L);
        rule.change(9, 12, 28, 40, 45, 16, 7L, originalTime);
        when(rules.findById(5L)).thenReturn(Optional.of(rule));
        UserInfo author = mock(UserInfo.class);
        when(author.displayLabel()).thenReturn("李厂长");
        when(users.findById(7L)).thenReturn(Optional.of(author));
        return rule;
    }

    private WorkflowRuleDTO originalDto() {
        return new WorkflowRuleDTO(5L, 9, 12, 28, 40, 45, 16, 1, 7L, "李厂长", originalTime, true);
    }

    private SaveWorkflowRuleCommand command(int reminder, int timeout, long version) {
        return new SaveWorkflowRuleCommand(5L, valueOf(9), valueOf(reminder), valueOf(timeout),
                valueOf(40), valueOf(45), valueOf(16), version);
    }
}
