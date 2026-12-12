package com.scxd.gig.security.authentication.user.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.entity.Factory;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.FactoryRepository;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.role.repository.RoleRepository;
import com.scxd.gig.security.authentication.user.command.write.UpdateUserAuthorityCommand;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.domain.UserDutyChanged;
import com.scxd.gig.security.authentication.user.dto.UserAccountDTO;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 账号授权维护与派工候选服务。
 *
 * <p>授权维护仅超级管理员可执行；派工候选按车间隔离，车间主任与维修主管只能读取本车间人员。
 * 停用账号不进入候选集，历史记录中的身份快照不随本次维护变化。</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserAuthorityService {

    private static final Set<String> CLIENT_SCOPES = Set.of("APP", "WEB", "BOTH");

    private final UserRepository userRepository;

    private final RoleRepository roleRepository;

    private final FactoryRepository factoryRepository;

    private final WorkshopRepository workshopRepository;

    private final CurrentOperatorService currentOperatorService;

    private final AuditService auditService;
    private final ApplicationEventPublisher events;

    // ------------------------------------------------------------------
    // 派工候选
    // ------------------------------------------------------------------

    /**
     * 按角色与车间查询启用中的候选人员。
     *
     * @param roleIds    角色标识集合，必填且必须为已知业务角色
     * @param workshopId 车间标识；非超级管理员只能查询本车间，缺省取本人所属车间
     */
    public List<UserAccountDTO> candidates(List<Integer> roleIds, Long workshopId) {
        OperatorContext operator = currentOperatorService.current();
        Set<Integer> normalizedRoles = normalizeRoleIds(roleIds);
        Long scope = resolveCandidateScope(operator, workshopId);
        List<UserInfo> users = null == scope
                ? userRepository.findEnabledByRoleIds(normalizedRoles)
                : userRepository.findEnabledByWorkshopAndRoleIds(scope, normalizedRoles);
        return users.stream().map(UserAccountDTO::of).toList();
    }

    // ------------------------------------------------------------------
    // 授权维护
    // ------------------------------------------------------------------

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserAccountDTO updateAuthority(UpdateUserAuthorityCommand command) {
        OperatorContext operator = requireAdmin();
        UserInfo user = userRepository.findById(command.userId())
                .orElseThrow(() -> new ServiceException("账号不存在"));
        if (Boolean.TRUE.equals(user.getDeleted())) {
            throw new ServiceException("账号已删除，不能继续维护授权");
        }

        String previousState = user.isEnabled() ? "ENABLED" : "DISABLED";
        String employeeNo = resolveEmployeeNo(user, command.employeeNo());
        String displayName = resolveDisplayName(user, command.displayName());
        String clientScope = resolveClientScope(user, command.clientScope());
        Set<RoleInfo> roles = resolveRoles(user, command.roleIds());
        Workshop workshop = resolveWorkshop(user, command.workshopId());
        Long factoryId = resolveFactoryId(user, command.factoryId(), workshop);
        requireWorkshopForBusinessRoles(roles, workshop, factoryId);

        boolean self = operator.userId().equals(user.getId());
        if (self && Boolean.FALSE.equals(command.enabled())) {
            throw new ServiceException("不能停用当前登录账号");
        }
        if (self && null != command.roleIds() && roles.stream().noneMatch(role -> BizRole.ADMIN.getRoleId() == role.getRoleId())) {
            throw new ServiceException("不能移除当前登录账号的超级管理员角色");
        }

        boolean moved = !Objects.equals(user.getFactoryId(), factoryId)
                || !Objects.equals(user.getWorkshopId(), workshop == null ? null : workshop.getId());
        user.changeAuthority(employeeNo, displayName, factoryId,
                null == workshop ? null : workshop.getId(), clientScope);
        user.changeRoles(roles);
        if (null != command.enabled()) {
            user.changeEnabled(command.enabled());
        }
        user.markUpdated(String.valueOf(operator.userId()), TimeUtil.now());
        // 先完成账号行更新，再让订阅方读取刚提交的在途邀请。
        UserInfo saved = userRepository.saveAndFlush(user);
        if (moved || !saved.isEnabled() || command.roleIds() != null) {
            events.publishEvent(new UserDutyChanged(saved.getId(), moved));
        }

        recordAudit(saved, command, previousState, saved.isEnabled() ? "ENABLED" : "DISABLED");
        return UserAccountDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private OperatorContext requireAdmin() {
        OperatorContext operator = currentOperatorService.current();
        if (!operator.isAdmin()) {
            throw new ForbiddenException("账号授权维护仅超级管理员可执行");
        }
        return operator;
    }

    private Long resolveCandidateScope(OperatorContext operator, Long workshopId) {
        if (operator.isAdmin()) {
            return workshopId;
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无法查询派工候选");
        }
        if (null != workshopId && !operator.workshopId().equals(workshopId)) {
            throw new ForbiddenException("无权查询其他车间的人员候选");
        }
        return operator.workshopId();
    }

    private Set<Integer> normalizeRoleIds(List<Integer> roleIds) {
        if (null == roleIds || roleIds.isEmpty()) {
            throw new ServiceException("角色标识不能为空");
        }
        Set<Integer> normalized = new LinkedHashSet<>(roleIds);
        for (Integer roleId : normalized) {
            if (null == roleId || null == BizRole.of(roleId, null)) {
                throw new ServiceException(String.format("无效的角色标识【%s】", roleId));
            }
        }
        return normalized;
    }

    private String resolveEmployeeNo(UserInfo user, String employeeNo) {
        if (null == employeeNo) {
            return user.getEmployeeNo();
        }
        String normalized = employeeNo.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        userRepository.findByEmployeeNo(normalized)
                .filter(existing -> !existing.getId().equals(user.getId()))
                .ifPresent(existing -> {
                    throw new ServiceException(String.format("工号【%s】已被其他账号使用", normalized));
                });
        return normalized;
    }

    private String resolveDisplayName(UserInfo user, String displayName) {
        if (null == displayName) {
            return user.getDisplayName();
        }
        String normalized = displayName.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private String resolveClientScope(UserInfo user, String clientScope) {
        if (null == clientScope) {
            return user.getClientScope();
        }
        String normalized = clientScope.trim().toUpperCase();
        if (!CLIENT_SCOPES.contains(normalized)) {
            throw new ServiceException(String.format("未知的可用端【%s】，仅支持 APP / WEB / BOTH", clientScope));
        }
        return normalized;
    }

    private Set<RoleInfo> resolveRoles(UserInfo user, List<Integer> roleIds) {
        if (null == roleIds) {
            return null == user.getRoles() ? Set.of() : new LinkedHashSet<>(user.getRoles());
        }
        if (roleIds.isEmpty()) {
            throw new ServiceException("至少需要保留一个业务角色");
        }
        Set<Integer> normalized = normalizeRoleIds(roleIds);
        List<RoleInfo> roles = roleRepository.findAllById(normalized);
        if (roles.size() != normalized.size()) {
            throw new ServiceException("存在未在系统中配置的角色标识");
        }
        return new LinkedHashSet<>(roles);
    }

    private Workshop resolveWorkshop(UserInfo user, Long workshopId) {
        Long target = null == workshopId ? user.getWorkshopId() : workshopId;
        if (null == target) {
            return null;
        }
        Workshop workshop = workshopRepository.findById(target)
                .orElseThrow(() -> new ServiceException("车间不存在"));
        if (AssetStatus.DISABLED == workshop.getStatus()) {
            throw new ServiceException(String.format("车间【%s】已停用，不能作为人员归属", workshop.getName()));
        }
        return workshop;
    }

    private Long resolveFactoryId(UserInfo user, Long factoryId, Workshop workshop) {
        if (null != workshop) {
            if (null != factoryId && !workshop.getFactoryId().equals(factoryId)) {
                throw new ServiceException("所属工厂必须与车间归属一致");
            }
            return workshop.getFactoryId();
        }
        Long target = null == factoryId ? user.getFactoryId() : factoryId;
        if (null == target) {
            return null;
        }
        if (null != user.getWorkshopId()) {
            throw new ServiceException("已有车间归属时不能单独变更所属工厂");
        }
        Factory factory = factoryRepository.findById(target)
                .orElseThrow(() -> new ServiceException("工厂不存在"));
        if (AssetStatus.DISABLED == factory.getStatus()) {
            throw new ServiceException(String.format("工厂【%s】已停用，不能作为人员归属", factory.getName()));
        }
        return factory.getId();
    }

    /**
     * 派工类业务岗位必须归属明确车间，否则无法进入候选集，也无法做车间数据隔离。
     */
    private void requireWorkshopForBusinessRoles(Set<RoleInfo> roles, Workshop workshop, Long factoryId) {
        Set<Integer> factoryRoles = Set.of(BizRole.PRODUCTION_MANAGER.getRoleId(), BizRole.FACTORY_DIRECTOR.getRoleId());
        if (factoryId == null && roles.stream().anyMatch(role -> factoryRoles.contains(role.getRoleId()))) {
            throw new ServiceException("生产经理、厂长必须归属明确工厂");
        }
        boolean businessRole = roles.stream().anyMatch(role -> BizRole.ADMIN.getRoleId() != role.getRoleId()
                && !factoryRoles.contains(role.getRoleId()));
        if (businessRole && null == workshop) {
            throw new ServiceException("派工类业务角色必须归属明确车间");
        }
    }

    private void recordAudit(UserInfo user, UpdateUserAuthorityCommand command,
                             String previousState, String nextState) {
        auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.ACCOUNT)
                .businessNo(user.getUsername())
                .action("USER_AUTHORITY_UPDATE")
                .previousState(previousState)
                .nextState(nextState)
                .detail(JsonUtil.writeAsString(command))
                .build());
    }
}
