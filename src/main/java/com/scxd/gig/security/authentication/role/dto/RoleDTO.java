package com.scxd.gig.security.authentication.role.dto;

import com.scxd.gig.security.authentication.role.domain.PermissionInfo;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.BeanUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Getter
@Setter
public class RoleDTO {

    private Integer roleId;
    @NotEmpty(message = "角色名称不能为空！")
    private String roleName;
    private Set<PermissionDTO> permissions;

    public static List<RoleDTO> roleListToRoleDtoList(List<RoleInfo> roleInfoList) {
        List<RoleDTO> roleDTOList = new ArrayList<>();
        for (RoleInfo roleInfo : roleInfoList) {
            RoleDTO roleDto = new RoleDTO();
            BeanUtils.copyProperties(roleInfo, roleDto);
            Set<PermissionInfo> permissionInfos = roleInfo.getPermissionInfos();
            if (permissionInfos != null) {
                Set<PermissionDTO> permissionDtoSet = permissionInfos.stream()
                        .map(permissionInfo -> {
                            PermissionDTO permissionDto = new PermissionDTO();
                                    BeanUtils.copyProperties(permissionInfo, permissionDto);
                                    return permissionDto;
                                }
                        )
                        .collect(Collectors.toSet());
                roleDto.setPermissions(permissionDtoSet);
            }
            roleDTOList.add(roleDto);
        }
        return roleDTOList;
    }
}
