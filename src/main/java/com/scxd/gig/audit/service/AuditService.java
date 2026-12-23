package com.scxd.gig.audit.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.command.query.AuditQueryCommand;
import com.scxd.gig.audit.dto.AuditDTO;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.repository.BizEventRepository;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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

    /** 一次性动作在持有主单写锁的事务中判重，不能使用普通快照查询。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean hasActionForUpdate(AuditBusinessType type, String businessNo, String action) {
        return bizEventRepository.findFirstByBusinessTypeAndBusinessNoAndAction(type, businessNo, action).isPresent();
    }

    /**
     * 详情服务先校验主单的车间和人员权限，再传入主单类型及库内单号。
     * 单号仅在各自主表内唯一，调试单还包含同一主单的准备与检验事件。
     */
    @Transactional(readOnly = true)
    public List<AuditDTO> trace(AuditBusinessType orderType, String businessNo) {
        if (orderType == null || !StringUtils.hasText(businessNo)) {
            throw new ServiceException("主单类型和业务单号不能为空");
        }
        List<AuditBusinessType> types = switch (orderType) {
            case DEBUG -> List.of(AuditBusinessType.DEBUG, AuditBusinessType.PREP, AuditBusinessType.INSPECTION);
            case REPAIR, PURCHASE -> List.of(orderType);
            default -> throw new ServiceException("不支持的主单类型");
        };
        return bizEventRepository.findByBusinessNoAndBusinessTypeInOrderByOccurredAtAscIdAsc(businessNo, types).stream()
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
