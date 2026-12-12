package com.scxd.gig.security.authentication.user.service;

import com.scxd.gig.organization.entity.Factory;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.repository.FactoryRepository;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authentication.user.vo.UserVo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 只读组装登录成功响应。组织标识只取已认证账号的绑定值，权限码仍来自认证主体。 */
@Service
@RequiredArgsConstructor
public class LoginProfileService {

    private final UserRepository userRepository;
    private final FactoryRepository factoryRepository;
    private final WorkshopRepository workshopRepository;

    /** 组织资料缺失或车间与绑定工厂不一致时，不展示对应名称，也不推断新的组织归属。 */
    @Transactional(readOnly = true)
    public UserVo profile(UserPrincipal principal, Integer sessionTimeoutSeconds) {
        UserInfo user = userRepository.findById(principal.id()).orElse(null);
        Long factoryId = user == null ? null : user.getFactoryId();
        Long workshopId = user == null ? null : user.getWorkshopId();
        String factoryName = factoryId == null ? null : factoryRepository.findById(factoryId)
                .map(Factory::getName).orElse(null);
        String workshopName = factoryName == null || workshopId == null ? null : workshopRepository.findById(workshopId)
                .filter(workshop -> factoryId.equals(workshop.getFactoryId()))
                .map(Workshop::getName).orElse(null);
        return UserVo.builder()
                .userId(principal.id())
                .username(principal.username())
                .email(principal.email())
                .employeeNo(user == null ? null : user.getEmployeeNo())
                .displayName(user == null ? null : user.displayLabel())
                .factoryId(factoryId)
                .workshopId(workshopId)
                .factoryName(factoryName)
                .workshopName(workshopName)
                .clientScope(user == null ? null : user.getClientScope())
                .roles(user == null || user.getRoles() == null ? List.of()
                        : user.getRoles().stream().map(RoleInfo::getRoleName).toList())
                .permissionCodes(principal.permissionCodes())
                .sessionTimeoutSeconds(sessionTimeoutSeconds)
                .build();
    }
}
