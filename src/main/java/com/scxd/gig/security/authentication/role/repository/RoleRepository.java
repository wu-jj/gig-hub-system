package com.scxd.gig.security.authentication.role.repository;

import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RoleRepository extends JpaRepository<RoleInfo, Integer> {

    Optional<RoleInfo> getRoleInfoByRoleName(String roleName);

}
