package com.scxd.gig.security.authentication.role.service;


import com.scxd.gig.security.authentication.role.domain.PermissionInfo;
import com.scxd.gig.security.authentication.role.repository.PermissionRepository;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;


@AllArgsConstructor
@Service
public class PermissionService {


    private final PermissionRepository permissionRepository;

    public List<PermissionInfo> getAvailablePermissions() {
        return permissionRepository.findAll();
    }

    public PermissionInfo getPermissionInfo(Long authorityId) {
        return permissionRepository.getReferenceById(authorityId);
    }

    public List<PermissionInfo> getPermissionsPrior(Set<Long> authorityIds) {
        return permissionRepository.getPermissionInfoPrior(authorityIds);
    }

}
