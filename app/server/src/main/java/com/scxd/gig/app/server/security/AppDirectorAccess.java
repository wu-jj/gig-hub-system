package com.scxd.gig.app.server.security;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.ClientType;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.security.authorization.WorkOrderPermissions;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.function.Supplier;

/**
 * App 主任接口的岗位与车间校验，使用每次请求重新读取的有效授权。
 */
@Component
@RequiredArgsConstructor
public class AppDirectorAccess {

    private static final AuthenticationTrustResolverImpl TRUST_RESOLVER = new AuthenticationTrustResolverImpl();

    private final CurrentOperatorService currentOperatorService;

    public AuthorizationManager<RequestAuthorizationContext> workbenchAuthorization() {
        return (authentication, context) -> check(authentication, context, WorkOrderPermissions.WORKSHOP_WORKBENCH);
    }

    public AuthorizationManager<RequestAuthorizationContext> dispatchAuthorization() {
        return (authentication, context) -> check(authentication, context, WorkOrderPermissions.CREATE_AND_PUBLISH_DEBUG);
    }

    public AuthorizationManager<RequestAuthorizationContext> inspectionHistoryAuthorization() {
        return (authentication, context) -> check(authentication, context, Set.of(100111L), this::isInspector);
    }

    public OperatorContext requireInspectionHistory() {
        OperatorContext operator = currentOperatorService.current();
        if (!isInspector(operator) || !operator.hasPermissions(Set.of(100111L))) {
            throw new ForbiddenException("仅具有调试查询权限的本车间 App 检验员可查看本人检验记录");
        }
        return operator;
    }

    private boolean isInspector(OperatorContext operator) {
        return ClientType.APP.name().equals(operator.clientType()) && operator.userId() != null
                && operator.has(BizRole.INSPECTOR) && operator.workshopId() != null;
    }

    public AuthorizationManager<RequestAuthorizationContext> statisticsAuthorization(boolean debug) {
        return (supplier, context) -> {
            Authentication authentication = supplier.get();
            ClientType client = ClientType.of(context.getRequest());
            if (!TRUST_RESOLVER.isAuthenticated(authentication) || client != ClientType.APP) {
                return new AuthorizationDecision(false);
            }
            try {
                statisticsScope(currentOperatorService.resolve(authentication, client), debug);
                return new AuthorizationDecision(true);
            } catch (ForbiddenException exception) {
                return new AuthorizationDecision(false);
            }
        };
    }

    public StatisticsScope requireStatistics(boolean debug) {
        return statisticsScope(currentOperatorService.current(), debug);
    }

    private StatisticsScope statisticsScope(OperatorContext operator, boolean debug) {
        boolean workshop = operator.has(BizRole.WORKSHOP_DIRECTOR)
                || (!debug && operator.has(BizRole.REPAIR_SUPERVISOR));
        boolean personal = operator.has(debug ? BizRole.DEBUGGER : BizRole.REPAIRER);
        if (!ClientType.APP.name().equals(operator.clientType()) || operator.workshopId() == null
                || operator.userId() == null || (!workshop && !personal)
                || !operator.hasPermissions(Set.of(debug ? 100111L : 100207L))) {
            throw new ForbiddenException("当前岗位没有相应的 App 统计权限");
        }
        return new StatisticsScope(operator.workshopId(), workshop ? null : operator.userId());
    }

    public record StatisticsScope(long workshopId, Long assigneeId) {
    }

    private AuthorizationDecision check(Supplier<Authentication> authenticationSupplier, RequestAuthorizationContext context,
                                        Set<Long> requiredPermissions) {
        return check(authenticationSupplier, context, requiredPermissions, this::isDirector);
    }

    private AuthorizationDecision check(Supplier<Authentication> authenticationSupplier, RequestAuthorizationContext context,
                                        Set<Long> requiredPermissions, java.util.function.Predicate<OperatorContext> role) {
        Authentication authentication = authenticationSupplier.get();
        ClientType client = ClientType.of(context.getRequest());
        if (!TRUST_RESOLVER.isAuthenticated(authentication) || client != ClientType.APP) {
            return new AuthorizationDecision(false);
        }
        try {
            OperatorContext operator = currentOperatorService.resolve(authentication, client);
            return new AuthorizationDecision(role.test(operator) && operator.hasPermissions(requiredPermissions));
        } catch (ForbiddenException exception) {
            return new AuthorizationDecision(false);
        }
    }

    /**
     * 返回 App 当前主任的实际操作范围，供应用服务限定查询与写入。
     */
    public OperatorContext requireWorkbenchDirector() {
        OperatorContext operator = currentOperatorService.current();
        if (!isDirector(operator) || !operator.hasPermissions(WorkOrderPermissions.WORKSHOP_WORKBENCH)) {
            throw new ForbiddenException("仅具有调试和维修查询权限的本车间 App 主任可访问工作台");
        }
        return operator;
    }

    private boolean isDirector(OperatorContext operator) {
        return ClientType.APP.name().equals(operator.clientType())
                && operator.has(BizRole.WORKSHOP_DIRECTOR)
                && operator.workshopId() != null;
    }
}
