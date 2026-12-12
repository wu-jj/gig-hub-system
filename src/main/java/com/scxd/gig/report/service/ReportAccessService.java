package com.scxd.gig.report.service;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.report.dto.ReportWorkshopDTO;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.scxd.gig.security.authorization.BizRole.REPAIR_SUPERVISOR;
import static com.scxd.gig.security.authorization.BizRole.WORKSHOP_DIRECTOR;

/**
 * 报表独立授权。查询、生成、轮询与下载均核对实时岗位和车间范围。
 * 生产经理或厂长的督办权限不能推导出统计和导出权限。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportAccessService {
    private static final long DEBUG_REPORT = 100601L;
    private static final long REPAIR_REPORT = 100602L;
    private static final long EXPORT = 100603L;

    private final CurrentOperatorService operators;
    private final WorkshopRepository workshops;

    /** 仅在服务端保存的快照，用于生成和下载时比较归属。 */
    public record Scope(Long owner, Set<Long> ids, String label) {}

    public List<ReportWorkshopDTO> workshops() {
        OperatorContext op = operators.current();
        if (!canRead(op, "DEBUG") && !canRead(op, "REPAIR") && !canRead(op, "PURCHASE")) throw denied();
        return visible(op).stream().map(ReportWorkshopDTO::of).toList();
    }

    /** 每个业务域同时要求报表权限与原单查询权。无权车间须拒绝，不能退回全部范围。 */
    public Scope resolve(String domain, Long workshopId, boolean export) {
        OperatorContext op = operators.current();
        if (!canRead(op, domain) || export && !op.permissionCodes().contains(EXPORT)) throw denied();
        List<Workshop> shops = visible(op).stream()
                .filter(shop -> workshopId == null || workshopId.equals(shop.getId())).toList();
        if (shops.isEmpty()) throw denied();
        Set<Long> ids = shops.stream().map(Workshop::getId).collect(Collectors.toUnmodifiableSet());
        String label = shops.stream().map(shop -> shop.getName() + "（#" + shop.getId() + "）")
                .collect(Collectors.joining("、"));
        return new Scope(op.userId(), ids, label);
    }

    private boolean canRead(OperatorContext op, String domain) {
        if (!"WEB".equals(op.clientType())) return false;
        boolean director = op.isAdmin() || op.has(WORKSHOP_DIRECTOR);
        return switch (domain) {
            case "DEBUG" -> director && op.hasPermissions(Set.of(DEBUG_REPORT, 100112L));
            case "REPAIR" -> (director || op.has(REPAIR_SUPERVISOR))
                    && op.hasPermissions(Set.of(REPAIR_REPORT, 100208L));
            case "PURCHASE" -> (director || op.has(REPAIR_SUPERVISOR))
                    && op.hasPermissions(Set.of(REPAIR_REPORT, 100307L));
            default -> false;
        };
    }

    /** 绑定工厂的管理员限本厂。未绑定工厂的系统管理员沿用现有跨厂管理范围。 */
    private List<Workshop> visible(OperatorContext op) {
        if (op.isAdmin()) {
            if (op.factoryId() != null) {
                return workshops.findByFactoryIdAndStatusOrderByIdAsc(op.factoryId(), AssetStatus.ENABLED);
            }
            return workshops.findAll().stream().filter(s -> s.getStatus() == AssetStatus.ENABLED)
                    .sorted(Comparator.comparing(Workshop::getId)).toList();
        }
        if (op.factoryId() == null || op.workshopId() == null) throw denied();
        return workshops.findById(op.workshopId()).filter(s -> s.getStatus() == AssetStatus.ENABLED
                && op.factoryId().equals(s.getFactoryId())).stream().toList();
    }

    private ForbiddenException denied() {
        return new ForbiddenException("无权访问该报表或所选车间");
    }
}
