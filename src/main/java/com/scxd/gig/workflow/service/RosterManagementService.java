package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.workflow.command.CopyWeekCommand;
import com.scxd.gig.workflow.dto.ReportingLineDTO;
import com.scxd.gig.workflow.dto.ShiftDTO;
import com.scxd.gig.workflow.dto.WorkflowPersonDTO;
import com.scxd.gig.workflow.dto.WorkflowWorkshopDTO;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.ReportingLine;
import com.scxd.gig.workflow.repository.ReportingLineRepository;
import com.scxd.gig.workflow.repository.RosterLockRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

import static com.scxd.gig.security.authorization.BizRole.*;

/**
 * 车间排班与逐级汇报关系维护。
 * 管理员可维护组织关系，其他管理人员只可在实时授权范围内维护排班。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RosterManagementService {

    private final CurrentOperatorService operators;
    private final RosterService roster;
    private final WorkshopRepository workshops;
    private final RosterLockRepository locks;
    private final UserRepository users;
    private final ShiftRepository shifts;
    private final ReportingLineRepository lines;
    private final AuditService audit;
    private final DeadlineService deadlines;

    public List<WorkflowWorkshopDTO> workshops() {
        OperatorContext op = require(100216L);
        List<Workshop> visible = op.isAdmin() ? workshops.findAll() : workshops.findAllById(roster.managedWorkshops(op));
        return visible.stream().filter(shop -> shop.getStatus() == AssetStatus.ENABLED)
                .sorted(Comparator.comparing(Workshop::getId)).map(WorkflowWorkshopDTO::of).toList();
    }

    public List<WorkflowPersonDTO> people(Long workshopId) {
        OperatorContext op = require(100216L);
        Workshop shop = readable(op, workshopId);
        List<Integer> roles = Arrays.stream(BizRole.values()).filter(role -> role != ADMIN)
                .map(BizRole::getRoleId).toList();
        List<UserInfo> people = new ArrayList<>(users.findEnabledByWorkshopAndRoleIds(workshopId, roles));
        if (op.isAdmin()) {
            users.findEnabledByRoleIds(List.of(PRODUCTION_MANAGER.getRoleId(), FACTORY_DIRECTOR.getRoleId()))
                    .stream().filter(user -> !workshopId.equals(user.getWorkshopId())).forEach(people::add);
        }
        return people.stream().filter(user -> shop.getFactoryId().equals(user.getFactoryId()))
                .map(WorkflowPersonDTO::of).toList();
    }

    public List<ShiftDTO> shifts(Long workshopId, LocalDate from, LocalDate to) {
        readable(require(100216L), workshopId);
        if (to.isBefore(from) || to.isAfter(from.plusDays(92))) {
            throw new ServiceException("请按起班日选择不超过 93 天的查询区间");
        }
        return shifts.findByWorkshopIdAndShiftDateBetweenOrderByStartAtAscIdAsc(workshopId, from, to)
                .stream().map(ShiftDTO::of).toList();
    }

    public List<ReportingLineDTO> lines(Long workshopId) {
        readable(require(100216L), workshopId);
        return lines.findByWorkshopIdOrderByIdDesc(workshopId).stream().map(ReportingLineDTO::of).toList();
    }

    /** 复制目标周之前的常规班次；任意时间冲突均整批回滚。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<ShiftDTO> copy(CopyWeekCommand command) {
        LocalDate start = command.weekStart();
        if (start.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new ServiceException("请选择目标周的周一");
        }
        Workshop shop = writable(command.workshopId());
        List<ShiftDTO> items = shifts.findByWorkshopIdAndShiftDateBetweenOrderByStartAtAscIdAsc(
                        shop.getId(), start.minusWeeks(1), start.minusDays(1)).stream()
                .filter(s -> Set.of("DAY", "NIGHT").contains(s.getShiftType()))
                .map(ShiftDTO::of).map(ShiftDTO::nextWeek).toList();
        if (items.isEmpty()) {
            throw new ServiceException("上周没有可复制的常规班次");
        }
        return saveBatch(shop, items);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<ShiftDTO> saveShifts(List<ShiftDTO> items) {
        return saveBatch(writable(items.get(0).workshopId()), items);
    }

    /** 使用批次内的最终状态校验调班，避免把另一条正在调出的记录当成冲突。 */
    private List<ShiftDTO> saveBatch(Workshop shop, List<ShiftDTO> items) {
        Set<Long> ids = new HashSet<>();
        for (ShiftDTO dto : items) {
            if (!shop.getId().equals(dto.workshopId()) || (dto.id() != null && !ids.add(dto.id()))) {
                throw new ServiceException("同一批次不能跨车间或重复修改同一班次");
            }
        }
        Map<Long, EmployeeShiftSchedule> existing = new HashMap<>();
        for (EmployeeShiftSchedule shift : shifts.findAllById(ids)) {
            if (shop.getId().equals(shift.getWorkshopId())) {
                existing.put(shift.getId(), shift);
            }
        }
        if (existing.size() != ids.size()) {
            throw new ServiceException("所选班次不存在或不属于当前车间");
        }
        // 获得车间写锁后逐条核对原版本，整批通过才开始写入。旧页面没有携带版本时也要求刷新。
        for (ShiftDTO dto : items) {
            if (dto.id() != null && !ShiftDTO.versionOf(existing.get(dto.id())).equals(dto.version())) {
                throw new BusinessConflictException("该班次记录已更新，请刷新后再操作");
            }
        }
        Map<Long, List<ShiftDTO>> byPerson = new HashMap<>();
        for (ShiftDTO dto : items) {
            validateShift(shop, dto);
            byPerson.computeIfAbsent(dto.employeeId(), k -> new ArrayList<>()).add(dto);
            if (dto.substituteId() != null) {
                byPerson.computeIfAbsent(dto.substituteId(), k -> new ArrayList<>()).add(dto);
            }
        }
        for (EmployeeShiftSchedule shift : shifts.overlapping(List.copyOf(byPerson.keySet()),
                items.stream().map(ShiftDTO::startAt).min(Comparator.naturalOrder()).orElseThrow(),
                items.stream().map(ShiftDTO::endAt).max(Comparator.naturalOrder()).orElseThrow())) {
            if (!ids.contains(shift.getId())) {
                for (Long id : Arrays.asList(shift.getEmployeeId(), shift.getSubstituteId())) {
                    if (byPerson.containsKey(id)) byPerson.get(id).add(ShiftDTO.of(shift));
                }
            }
        }
        byPerson.values().forEach(RosterManagementService::checkOverlaps);
        List<ShiftDTO> saved = new ArrayList<>();
        Map<EmployeeShiftSchedule, ShiftDTO> changed = new LinkedHashMap<>();
        for (ShiftDTO dto : items) {
            EmployeeShiftSchedule shift = dto.id() == null ? new EmployeeShiftSchedule() : existing.get(dto.id());
            ShiftDTO old = dto.id() == null ? null : ShiftDTO.of(shift);
            if (old != null && !old.employeeId().equals(dto.employeeId())) {
                throw new ServiceException("不能替换班次原员工，请填写代班人或调整各自班次");
            }
            shift.setEmployeeId(dto.employeeId());
            shift.setWorkshopId(shop.getId());
            shift.setShiftDate(dto.shiftDate());
            shift.setShiftType(dto.shiftType());
            shift.setStartAt(dto.startAt());
            shift.setEndAt(dto.endAt());
            shift.setAttendanceStatus(dto.attendanceStatus());
            shift.setDutyLeaderId(dto.dutyLeaderId());
            shift.setSubstituteId(dto.substituteId());
            ShiftDTO result = ShiftDTO.of(shifts.save(shift));
            saved.add(result);
            if (!result.equals(old)) {
                record("SHIFT", result.id(), old, result);
                changed.put(shift, old);
            }
        }
        // 先写完本批全部记录，再从最早的有效班次开始绑定，避免先选到次日或漏掉同批加班。
        changed.keySet().stream().sorted(Comparator.comparing(EmployeeShiftSchedule::getStartAt))
                .forEach(shift -> deadlines.shiftChanged(shift, changed.get(shift)));
        return saved;
    }

    /** 相邻的正常班与加班可首尾相接，夜班跨日一并校验。 */
    static void checkOverlaps(List<ShiftDTO> person) {
        person.sort(Comparator.comparing(ShiftDTO::startAt));
        for (int i = 1; i < person.size(); i++) {
            if (person.get(i).startAt().isBefore(person.get(i - 1).endAt())) {
                throw new ServiceException("该员工或代班人的班次时间重叠，请核对排班");
            }
        }
    }

    private void validateShift(Workshop shop, ShiftDTO dto) {
        if (!Set.of("DAY", "NIGHT", "TEMP", "OVERTIME").contains(dto.shiftType())
                || !Set.of("NORMAL", "LEAVE", "REST", "TRANSFERRED").contains(dto.attendanceStatus())) {
            throw new ServiceException("班次或出勤状态无效");
        }
        if (!dto.startAt().toLocalDate().equals(dto.shiftDate()) || !dto.startAt().isBefore(dto.endAt())
                || dto.endAt().isAfter(dto.startAt().plusDays(1))) {
            throw new ServiceException("起班日须与上班时间一致，班次时长须大于零且不超过 24 小时");
        }
        UserInfo employee = localEmployee(shop, dto.employeeId());
        if (!RosterService.hasRole(localEmployee(shop, dto.dutyLeaderId()), WORKSHOP_DIRECTOR)) {
            throw new ServiceException("当班负责人必须是本车间在职主任");
        }
        if ("TRANSFERRED".equals(dto.attendanceStatus()) && dto.substituteId() == null) {
            throw new ServiceException("调班时请选择代班人");
        }
        if (dto.substituteId() != null) {
            if ("NORMAL".equals(dto.attendanceStatus()) || "REST".equals(dto.attendanceStatus())
                    || dto.employeeId().equals(dto.substituteId())) {
                throw new ServiceException("只有请假或调班时可以指定其他代班人");
            }
            UserInfo replacement = localEmployee(shop, dto.substituteId());
            boolean sameRole = Arrays.stream(BizRole.values()).filter(role -> role != ADMIN)
                    .anyMatch(role -> RosterService.hasRole(employee, role) && RosterService.hasRole(replacement, role));
            if (!sameRole) throw new ServiceException("代班人须具备原员工的岗位");
        }
    }

    /** 先校验车间与账号归属，再验证有效期和层级。停用失效账号的旧关系仍应允许。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReportingLineDTO saveLine(ReportingLineDTO dto) {
        if (!require(100218L).isAdmin()) throw new ForbiddenException("仅管理员可维护汇报关系");
        Workshop shop = requireEnabled(locks.lock(dto.workshopId()));
        ReportingLine line = dto.id() == null ? new ReportingLine() : lines.findById(dto.id())
                .filter(old -> shop.getId().equals(old.getWorkshopId()))
                .orElseThrow(() -> new ServiceException("汇报关系不存在或不属于当前车间"));
        ReportingLineDTO old = line.getId() == null ? null : ReportingLineDTO.of(line);
        if ("DISABLED".equals(dto.status()) && old != null) {
            line.setStatus("DISABLED");
        } else {
            validateLine(dto, shop);
            line.setWorkshopId(shop.getId());
            line.setUserId(dto.userId());
            line.setLeaderId(dto.leaderId());
            line.setRelationType(dto.relationType());
            line.setEffectiveFrom(dto.effectiveFrom());
            line.setEffectiveTo(dto.effectiveTo());
            line.setStatus("ENABLED");
        }
        ReportingLineDTO result = ReportingLineDTO.of(lines.save(line));
        record("REPORTING_LINE", result.id(), old, result);
        return result;
    }

    private void validateLine(ReportingLineDTO dto, Workshop shop) {
        if (!"ENABLED".equals(dto.status()) || !Set.of("DIRECT", "PROXY", "TEMP").contains(dto.relationType())
                || (dto.effectiveTo() != null && !dto.effectiveFrom().isBefore(dto.effectiveTo()))) {
            throw new ServiceException("请检查汇报关系类型、状态与生效时间范围");
        }
        UserInfo subject = participant(shop, dto.userId());
        UserInfo leader = participant(shop, dto.leaderId());
        if (dto.userId().equals(dto.leaderId()) || RosterService.rank(subject) >= RosterService.rank(leader)) {
            throw new ServiceException("上级必须高于下级岗位，不允许自指或循环汇报");
        }
        boolean conflict = lines.findByWorkshopIdOrderByIdDesc(shop.getId()).stream()
                .filter(line -> !line.getId().equals(dto.id()) && "ENABLED".equals(line.getStatus()))
                .filter(line -> line.getUserId().equals(dto.userId()) && line.getRelationType().equals(dto.relationType()))
                .anyMatch(line -> (dto.effectiveTo() == null || line.getEffectiveFrom().isBefore(dto.effectiveTo()))
                        && (line.getEffectiveTo() == null || dto.effectiveFrom().isBefore(line.getEffectiveTo())));
        if (conflict) throw new ServiceException("同一员工同类汇报关系的生效时间不能重叠");
    }

    private UserInfo participant(Workshop shop, Long id) {
        UserInfo user = enabledPerson(shop, id);
        if (RosterService.rank(user) < 2 && !shop.getId().equals(user.getWorkshopId())) {
            throw new ServiceException("所选账号不属于本车间");
        }
        return user;
    }

    private UserInfo localEmployee(Workshop shop, Long id) {
        UserInfo user = enabledPerson(shop, id);
        if (!shop.getId().equals(user.getWorkshopId())) throw new ServiceException("所选员工须属于本车间");
        return user;
    }

    private UserInfo enabledPerson(Workshop shop, Long id) {
        return users.findById(id).filter(UserInfo::isEnabled)
                .filter(user -> shop.getFactoryId().equals(user.getFactoryId()))
                .orElseThrow(() -> new ServiceException("所选账号已失效或不属于本厂"));
    }

    private OperatorContext require(long permission) {
        OperatorContext op = operators.current();
        if (!op.permissionCodes().contains(permission)) throw new ForbiddenException("缺少排班或汇报关系权限");
        return op;
    }

    private Workshop readable(OperatorContext op, Long id) {
        checkScope(op, id);
        return requireEnabled(workshops.findById(id).orElse(null));
    }

    private Workshop writable(Long id) {
        OperatorContext op = require(100217L);
        checkScope(op, id);
        return requireEnabled(locks.lock(id));
    }

    private void checkScope(OperatorContext op, Long id) {
        if (!op.isAdmin() && !roster.manages(op, id)) throw new ForbiddenException("无权操作该车间的排班");
    }

    private Workshop requireEnabled(Workshop shop) {
        if (shop == null || shop.getStatus() != AssetStatus.ENABLED) throw new ServiceException("车间不存在或已停用");
        return shop;
    }

    private void record(String kind, Long id, Object before, Object after) {
        audit.record(AuditCommand.builder().businessType(AuditBusinessType.ACCOUNT)
                .businessNo(kind + "-" + id).action(kind + "_SAVE")
                .detail("调整前：" + JsonUtil.writeAsString(before) + "，调整后：" + JsonUtil.writeAsString(after)).build());
    }
}
