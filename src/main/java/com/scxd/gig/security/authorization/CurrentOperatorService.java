package com.scxd.gig.security.authorization;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 当前操作者上下文服务。
 * 每次请求都重新读取账号有效状态、角色与车间归属，不信任登录时的会话快照，
 * 因此停用、收权或换岗后旧会话无法继续办理动作。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CurrentOperatorService {

    private final UserRepository userRepository;

    public OperatorContext current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return resolve(authentication, ClientType.current());
    }

    /**
     * 用安全过滤器传入的认证信息和请求端加载实时业务身份。
     */
    public OperatorContext resolve(Authentication authentication, ClientType clientType) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new ForbiddenException("当前会话无效，请重新登录");
        }
        UserInfo user = userRepository.findById(principal.id())
                .orElseThrow(() -> new ForbiddenException("账号不存在"));
        if (!user.isEnabled()) {
            throw new ForbiddenException("账号已停用，不能继续办理业务");
        }
        if (!user.allowsClient(clientType)) {
            throw new ForbiddenException("当前账号无该端使用权限");
        }
        Set<BizRole> roles = user.getRoles() == null ? Set.of() : user.getRoles().stream()
                .map(this::toBizRole)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (roles.isEmpty()) {
            throw new ForbiddenException("当前账号未授予业务角色");
        }
        String displayName = user.displayLabel();
        return new OperatorContext(user.getId(), user.getUsername(), user.getEmployeeNo(), displayName,
                user.getFactoryId(), user.getWorkshopId(), roles, clientType.name(), Set.copyOf(user.getAuthorityCodes(user.getRoles())));
    }

    private BizRole toBizRole(RoleInfo roleInfo) {
        return BizRole.of(roleInfo.getRoleId(), roleInfo.getRoleName());
    }
}
