package com.scxd.gig.security.authentication.role.repository;

import com.scxd.gig.security.authentication.role.domain.PermissionInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface PermissionRepository extends JpaRepository<PermissionInfo, Long> {


    @Query(value = """
                FROM PermissionInfo ai
                where ai.permissionId in (:#{#PermissionIds})
                union
                select ai
                FROM PermissionInfo ai, PermissionInfo parent
                where ai.parentId = parent.permissionId and ai.permissionId in (:#{#PermissionIds})
            """)
    List<PermissionInfo> getPermissionInfoPrior(Collection<Long> PermissionIds);
}
