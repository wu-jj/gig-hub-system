package com.scxd.gig.workflow.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.ReportingLine;
import com.scxd.gig.workflow.repository.ReportingLineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.scxd.gig.security.authorization.BizRole.*;

/**
 * 维修业务使用的实时组织范围与当班人解析。
 * 管理员维护组织和班次，本身不具有代办权；每次办理都按当时的车间、岗位和有效期重新判断。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RosterService {

    private final WorkshopRepository workshops;
    private final UserRepository users;
    private final ShiftRepository shifts;
    private final ReportingLineRepository lines;

    /** 厂长管理本厂，生产经理仅管理已明确授权的车间，主任仅管理本车间。 */
    public Set<Long> managedWorkshops(OperatorContext op) {
        if (op.factoryId() == null || !op.hasAny(WORKSHOP_DIRECTOR, PRODUCTION_MANAGER, FACTORY_DIRECTOR)) {
            return Set.of();
        }
        LocalDateTime now = TimeUtil.now();
        Set<Long> delegated = new HashSet<>();
        if (op.has(PRODUCTION_MANAGER)) {
            lines.findByLeaderIdAndStatus(op.userId(), "ENABLED").stream()
                    .filter(line -> line.appliesAt(now))
                    .map(ReportingLine::getWorkshopId).forEach(delegated::add);
        }
        Set<Long> scope = new HashSet<>();
        for (Workshop shop : workshops.findByFactoryIdAndStatusOrderByIdAsc(op.factoryId(), AssetStatus.ENABLED)) {
            if (op.has(FACTORY_DIRECTOR) || delegated.contains(shop.getId())
                    || (op.has(WORKSHOP_DIRECTOR) && shop.getId().equals(op.workshopId()))) {
                scope.add(shop.getId());
            }
        }
        return Set.copyOf(scope);
    }

    public boolean manages(OperatorContext op, Long workshopId) {
        return workshopId != null && managedWorkshops(op).contains(workshopId);
    }

    /** 规则维护仅接受生产经理当前有效的车间授权，不能借用其他岗位的管理范围。 */
    boolean delegatedToManager(OperatorContext op, Long workshopId) {
        if (!op.has(PRODUCTION_MANAGER)) return false;
        LocalDateTime now = TimeUtil.now();
        return lines.findByLeaderIdAndStatus(op.userId(), "ENABLED").stream()
                .anyMatch(line -> workshopId.equals(line.getWorkshopId()) && line.appliesAt(now));
    }

    /** 按当前班、下一班的顺序选择；无排班的老车间可按派出时间计算应答时限。 */
    public EmployeeShiftSchedule shiftFor(Long employeeId, Long workshopId, LocalDateTime at) {
        return shiftFor(employeeId, workshopId, at, null);
    }

    /** 返工时原员工若明确请假且无后续有效班次，应转交主任，不能让验收事务回滚。 */
    public boolean availableForDispatch(Long employeeId, Long workshopId, LocalDateTime at) {
        try {
            shiftFor(employeeId, workshopId, at);
            return true;
        } catch (ServiceException unavailable) {
            return false;
        }
    }

    /** 手选班次时禁止绑定其他人、其他车间或已经结束的班次。 */
    public EmployeeShiftSchedule shiftFor(Long employeeId, Long workshopId, LocalDateTime at, Long scheduleId) {
        List<EmployeeShiftSchedule> future = shifts.future(employeeId, workshopId, at);
        for (EmployeeShiftSchedule shift : future) {
            if (employeeId.equals(shift.workerId()) && (scheduleId == null || scheduleId.equals(shift.getId()))) {
                return shift;
            }
        }
        if (scheduleId != null) {
            throw new ServiceException("该班次已结束、已换班或不属于所选人员，请重新选择");
        }
        if (future.stream().anyMatch(shift -> employeeId.equals(shift.getEmployeeId()))) {
            throw new ServiceException("该员工已休假、休息或调班，请另选人员或先补充有效排班");
        }
        return null;
    }

    /** 常规现场异常由有协调权限的经办人核实。 */
    public Long dutyLeader(Long employeeId, Long workshopId, LocalDateTime at) {
        return dutyLeader(employeeId, workshopId, at, new HandlerSelection(HandlerSelection.COORDINATE, null));
    }

    /** 首次提交验收也应选择有验收权限的负责人，避免空等一轮。 */
    public Long confirmationLeader(Long employeeId, Long workshopId, LocalDateTime at) {
        return dutyLeader(employeeId, workshopId, at, new HandlerSelection(HandlerSelection.CONFIRM, null));
    }

    /** 借人时在对方车间查找审批人，全程排除申请人本人。 */
    public Long approvalLeader(Long employeeId, Long workshopId, LocalDateTime at, Long applicant) {
        return dutyLeader(employeeId, workshopId, at, new HandlerSelection(HandlerSelection.APPROVE, applicant));
    }

    /** 优先选本人当班负责人；未排班时使用本车间当班主任、直属上级或仍有办理权的主任。 */
    Long dutyLeader(Long employeeId, Long workshopId, LocalDateTime at, HandlerSelection selection) {
        Workshop shop = enabledShop(workshopId);
        if (shop == null) {
            return null;
        }
        List<EmployeeShiftSchedule> active = shifts.active(workshopId, at);
        Long duty = active.stream().filter(shift -> shift.workerId() != null)
                .sorted(Comparator.comparing(shift -> !Objects.equals(shift.workerId(), employeeId)))
                .map(EmployeeShiftSchedule::getDutyLeaderId).distinct()
                .filter(id -> !id.equals(employeeId) && available(id, shop, active, selection, WORKSHOP_DIRECTOR))
                .findFirst().orElse(null);
        if (duty != null) {
            return duty;
        }
        Long leader = superior(employeeId, workshopId, at, selection);
        if (leader != null) {
            return leader;
        }
        Long director = users.findEnabledByWorkshopAndRoleIds(workshopId, List.of(WORKSHOP_DIRECTOR.getRoleId()))
                .stream().map(UserInfo::getId)
                .filter(id -> !id.equals(employeeId) && available(id, shop, active, selection, WORKSHOP_DIRECTOR))
                .findFirst().orElse(null);
        if (director != null) return director;
        return lines.findByWorkshopIdOrderByIdDesc(workshopId).stream().filter(line -> line.appliesAt(at))
                .map(ReportingLine::getLeaderId)
                .filter(id -> !id.equals(employeeId) && available(id, shop, active, selection, PRODUCTION_MANAGER))
                .findFirst().orElseGet(() -> factoryDirector(shop, active, employeeId, selection));
    }

    /** 同一时间代理优先于临时授权，最后才是直属上级。停用、离岗和收权的节点向上跳过。 */
    Long superior(Long userId, Long workshopId, LocalDateTime at, HandlerSelection selection) {
        Workshop shop = enabledShop(workshopId);
        if (shop == null || userId == null) {
            return null;
        }
        List<ReportingLine> active = lines.findByWorkshopIdOrderByIdDesc(workshopId).stream()
                .filter(line -> line.appliesAt(at))
                .sorted(Comparator.comparingInt(line -> switch (line.getRelationType()) {
                    case "PROXY" -> 0;
                    case "TEMP" -> 1;
                    default -> 2;
                })).toList();
        List<EmployeeShiftSchedule> shiftsNow = shifts.active(workshopId, at);
        int rank = users.findById(userId).map(RosterService::rank).orElse(0);
        Long leader = nextLeader(userId, shop, active, shiftsNow, new HashSet<>(), selection, rank);
        if (leader != null) return leader;
        // 主任以上缺少中间层时，仅允许本厂的厂长兜底，不能横向越过车间或工厂。
        return rank == 1 || rank == 2 ? factoryDirector(shop, shiftsNow, userId, selection) : null;
    }

    private Long factoryDirector(Workshop shop, List<EmployeeShiftSchedule> active, Long original,
                                 HandlerSelection selection) {
        return users.findEnabledByRoleIds(List.of(FACTORY_DIRECTOR.getRoleId())).stream()
                .map(UserInfo::getId).filter(id -> !id.equals(original)
                        && available(id, shop, active, selection, FACTORY_DIRECTOR))
                .findFirst().orElse(null);
    }

    private Long nextLeader(Long id, Workshop shop, List<ReportingLine> active,
                            List<EmployeeShiftSchedule> shiftsNow, Set<Long> visited,
                            HandlerSelection selection, int priorRank) {
        if (!visited.add(id)) {
            return null;
        }
        for (ReportingLine line : active) {
            Long candidate = line.getLeaderId();
            if (!id.equals(line.getUserId()) || visited.contains(candidate)) {
                continue;
            }
            UserInfo person = users.findById(candidate).orElse(null);
            if (person != null && rank(person) > priorRank
                    && available(candidate, shop, shiftsNow, selection, WORKSHOP_DIRECTOR, PRODUCTION_MANAGER, FACTORY_DIRECTOR)) {
                return candidate;
            }
            // 中间人被撤岗或降级后仍以原经办人为下限，不能绕回同级或下级。
            Long higher = nextLeader(candidate, shop, active, shiftsNow, visited, selection,
                    person == null ? priorRank : Math.max(priorRank, rank(person)));
            if (higher != null) {
                return higher;
            }
        }
        return null;
    }

    private Workshop enabledShop(Long id) {
        return id == null ? null : workshops.findById(id)
                .filter(shop -> shop.getStatus() == AssetStatus.ENABLED).orElse(null);
    }

    /** 超时执行时复查原经办人与接替人，账号停用、调岗、代理到期或被收权后不再收到业务内容。 */
    public boolean needsReplacement(Long userId, Long workshopId, long permission, LocalDateTime at) {
        Workshop shop = enabledShop(workshopId);
        if (shop == null || userId == null || !available(userId, shop, shifts.active(workshopId, at),
                new HandlerSelection(permission, null), WORKSHOP_DIRECTOR, PRODUCTION_MANAGER, FACTORY_DIRECTOR)) return true;
        UserInfo user = users.findById(userId).orElseThrow();
        if (hasRole(user, FACTORY_DIRECTOR)
                || (hasRole(user, WORKSHOP_DIRECTOR) && workshopId.equals(user.getWorkshopId()))) {
            return false;
        }
        return lines.findByLeaderIdAndStatus(userId, "ENABLED").stream()
                .noneMatch(line -> workshopId.equals(line.getWorkshopId()) && line.appliesAt(at));
    }

    private boolean available(Long id, Workshop shop, List<EmployeeShiftSchedule> active,
                              HandlerSelection selection, BizRole... roles) {
        if (active.stream().anyMatch(s -> id.equals(s.getEmployeeId()) && !id.equals(s.workerId()))) {
            return false;
        }
        return users.findById(id).filter(UserInfo::isEnabled)
                .filter(user -> !hasRole(user, ADMIN))
                .filter(user -> shop.getFactoryId().equals(user.getFactoryId()))
                .filter(user -> eligibleRole(user, shop, roles))
                .filter(user -> selection.permits(id, user))
                .isPresent();
    }

    /** 值班主任必须仍在本车间。兼任上级岗位时也不能借旧排班绕过有效汇报关系。 */
    private boolean eligibleRole(UserInfo user, Workshop shop, BizRole... roles) {
        for (BizRole role : roles) {
            if (hasRole(user, role) && (role != WORKSHOP_DIRECTOR
                    || shop.getId().equals(user.getWorkshopId()))) {
                return true;
            }
        }
        return false;
    }

    /** 严格向上汇报，禁止同级互指和跨级回指形成环。 */
    static int rank(UserInfo user) {
        if (hasRole(user, FACTORY_DIRECTOR)) return 3;
        if (hasRole(user, PRODUCTION_MANAGER)) return 2;
        if (hasRole(user, WORKSHOP_DIRECTOR)) return 1;
        return 0;
    }

    static boolean hasRole(UserInfo user, BizRole... roles) {
        if (user.getRoles() == null) {
            return false;
        }
        for (BizRole role : roles) {
            if (user.getRoles().stream().anyMatch(item -> Objects.equals(item.getRoleId(), role.getRoleId()))) {
                return true;
            }
        }
        return false;
    }
}
