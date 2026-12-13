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
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.command.SaveWorkflowRuleCommand;
import com.scxd.gig.workflow.dto.WorkflowRuleDTO;
import com.scxd.gig.workflow.entity.WorkflowRule;
import com.scxd.gig.workflow.repository.WorkflowRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 车间计时规则。调整仅影响后续新建的计时，已登记任务以各自的触发时间为准。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkflowRuleService {

    private final WorkflowRuleRepository rules;
    private final WorkflowScopeService scope;
    private final CurrentOperatorService operators;
    private final UserRepository users;
    private final AuditService audit;

    /** 供同事务内派工与后台调度读取，后台任务没有交互登录会话。 */
    WorkflowRule effective(Long workshopId) {
        return rules.findById(workshopId).orElseGet(() -> WorkflowRule.defaults(workshopId));
    }

    /** 仅返回当前操作者有权查看的车间规则和维护信息。 */
    public WorkflowRuleDTO get(Long workshopId) {
        OperatorContext op = operators.current();
        Workshop shop = scope.readable(op, workshopId);
        return describe(effective(workshopId), scope.editable(op, shop));
    }

    /** 以车间为粒度比较版本，防止两名领导同时编辑时后保存者覆盖先保存者。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public WorkflowRuleDTO save(SaveWorkflowRuleCommand command) {
        OperatorContext op = scope.lockForSave(command.workshopId());
        if (command.receiptReminderMinutes().compareTo(command.receiptTimeoutMinutes()) >= 0) {
            throw new ServiceException("接单催办时间必须早于未回应上报时间");
        }
        WorkflowRule rule = effective(command.workshopId());
        if (rule.getVersion() != command.version()) {
            throw new BusinessConflictException("该车间的规则已被其他人调整，请重新加载后再修改");
        }
        WorkflowRuleDTO before = describe(rule, true);
        boolean changed = rule.change(command.beforeShiftMinutes().intValueExact(),
                command.receiptReminderMinutes().intValueExact(), command.receiptTimeoutMinutes().intValueExact(),
                command.confirmationTimeoutMinutes().intValueExact(), command.escalationMinutes().intValueExact(),
                command.handoverMinutes().intValueExact(), op.userId(), TimeUtil.now());
        if (!changed) return before;
        WorkflowRuleDTO after = WorkflowRuleDTO.of(rules.save(rule), op.displayLabel(), true);
        audit.record(AuditCommand.builder().businessType(AuditBusinessType.ACCOUNT)
                .businessNo("WORKFLOW_RULE-" + command.workshopId()).action("WORKFLOW_RULE_SAVE")
                .detail("调整前：" + JsonUtil.writeAsString(before) + "，调整后：" + JsonUtil.writeAsString(after)).build());
        return after;
    }

    private WorkflowRuleDTO describe(WorkflowRule rule, boolean editable) {
        String name = rule.getUpdatedBy() == null ? null
                : users.findById(rule.getUpdatedBy()).map(UserInfo::displayLabel).orElse(null);
        return WorkflowRuleDTO.of(rule, name, editable);
    }
}
