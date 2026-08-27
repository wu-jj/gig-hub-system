package com.scxd.gig.security.authentication.user.domain;



import com.scxd.gig.security.authentication.role.domain.Authority;
import com.scxd.gig.security.authentication.role.domain.PermissionInfo;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

public interface Principal {

    Set<RoleInfo> getRoles();

    default List<GrantedAuthority> getAuthorities(Set<RoleInfo> roles) {
        if (CollectionUtils.isEmpty(roles)) {
            return Collections.emptyList();
        }
        return roles.stream().map(RoleInfo::getPermissionInfos)
                .flatMap(Collection::stream)
                .map(ai -> ai.getPermissions() == null ? new ArrayList<String>() : Arrays.asList(ai.getPermissions().split(",")))
                .flatMap(Collection::stream)
                .map(Authority::new).collect(Collectors.toList());

    }

    default List<Long> getAuthorityCodes(Set<RoleInfo> roles) {
        if (CollectionUtils.isEmpty(roles)) {
            return Collections.emptyList();
        }
        return roles.stream().map(RoleInfo::getPermissionInfos)
                .flatMap(Collection::stream)
                .map(PermissionInfo::getPermissionId)
                .distinct()
                .sorted()
                .collect(Collectors.toList());

    }
}
