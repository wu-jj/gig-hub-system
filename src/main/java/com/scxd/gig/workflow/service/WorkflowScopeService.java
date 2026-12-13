package com.scxd.gig.workflow.service;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.workflow.repository.RosterLockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;

import static com.scxd.gig.security.authorization.BizRole.*;

/** 领导管理的车间范围。菜单权限、组织归属、临时授权分别校验，不授予工单办理权。 */
@Service
@RequiredArgsConstructor
public class WorkflowScopeService {

    private final CurrentOperatorService operators;
    private final WorkshopRepository workshops;
    private final RosterLockRepository locks;
    private final RosterService roster;

    /** 查询和编辑均需具备车间列表及领导管理查询权限。 */
    public Workshop readable(Long workshopId) {
        return readable(operators.current(), workshopId);
    }

    Workshop readable(OperatorContext op, Long workshopId) {
        if (!op.hasPermissions(Set.of(100216L, 100219L)) || (!op.isAdmin() && !roster.manages(op, workshopId))) {
            throw denied();
        }
        return workshops.findById(workshopId).filter(shop -> shop.getStatus() == AssetStatus.ENABLED)
                .orElseThrow(this::denied);
    }

    /** 主任兼任生产经理时，本车间的主任身份不能代替生产经理的有效授权。 */
    boolean editable(OperatorContext op, Workshop shop) {
        if (!"WEB".equals(op.clientType()) || !op.permissionCodes().contains(100220L)) return false;
        if (op.isAdmin()) return true;
        return shop.getFactoryId().equals(op.factoryId())
                && (op.has(FACTORY_DIRECTOR) || roster.delegatedToManager(op, shop.getId()));
    }

    /** 先校验范围再锁定车间，首次设置也能串行比较版本。等待锁期间授权可能已失效。 */
    OperatorContext lockForSave(Long workshopId) {
        OperatorContext op = operators.current();
        if (!editable(op, readable(op, workshopId))) throw denied();
        Workshop locked = locks.lockForRule(workshopId);
        OperatorContext current = operators.current();
        if (locked == null || locked.getStatus() != AssetStatus.ENABLED
                || !current.hasPermissions(Set.of(100216L, 100219L)) || !editable(current, locked)) throw denied();
        return current;
    }

    private ForbiddenException denied() {
        return new ForbiddenException("车间不可用或无权执行该领导管理操作");
    }
}
