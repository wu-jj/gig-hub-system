package com.scxd.gig.audit.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.command.query.AuditQueryCommand;
import com.scxd.gig.audit.dto.AuditDTO;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.repository.BizEventRepository;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 审计事件服务。
 * 全项目统一的操作留痕入口：任何业务写动作都必须通过本服务登记事件，
 * 不允许各业务模块自建操作日志表。
 *
 * <p>登记与业务状态变更在同一个事务内完成：动作回滚时事件一并回滚，
 * 因此不会出现「单据已变但流水缺失」或「流水有但单据未变」的中间态。</p>
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final BizEventRepository bizEventRepository;

    private final SequenceService sequenceService;

    private final CurrentOperatorService currentOperatorService;

    /**
     * 登记一条业务事件，返回带操作流水的记录。
     * 操作人身份取当前请求的实时上下文，并以快照形式固化。
     */
    @Transactional
    public BizEvent record(AuditCommand command) {
        return persist(command, currentOperatorService.current());
    }

    /** 仅用于定时任务等内部入口，不从请求体推断系统身份。 */
    @Transactional
    public BizEvent recordSystem(AuditCommand command) {
        return persist(command, null);
    }

    private BizEvent persist(AuditCommand command, OperatorContext operator) {
        if (null == command || null == command.businessType()
                || !StringUtils.hasText(command.businessNo()) || !StringUtils.hasText(command.action())) {
            throw new ServiceException("审计事件必须包含业务域、业务单号与动作标识");
        }
        BizEvent event = BizEvent.of(sequenceService.nextOperationNo(), command, operator);
        return bizEventRepository.save(event);
    }

    /**
     * 取某个业务单号的完整过程链，按业务生效时间升序。
     */
    @Transactional(readOnly = true)
    public List<AuditDTO> trace(String businessNo) {
        if (!StringUtils.hasText(businessNo)) {
            throw new ServiceException("业务单号不能为空");
        }
        return bizEventRepository.findByBusinessNoOrderByOccurredAtAscIdAsc(businessNo).stream()
                .map(AuditDTO::of)
                .toList();
    }

    /**
     * 审计流水分页查询，仅超级管理员可用（由 URI 权限 100504 控制）。
     */
    @Transactional(readOnly = true)
    public Page<AuditDTO> query(Request<AuditQueryCommand> request) {
        return bizEventRepository.findAll(bizEventRepository.toSpecification(request.body()), request.pageRequest())
                .map(AuditDTO::of);
    }
}
