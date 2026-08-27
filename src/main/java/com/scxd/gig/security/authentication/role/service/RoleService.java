package com.scxd.gig.security.authentication.role.service;


import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authentication.role.domain.PermissionInfo;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.role.dto.PermissionDTO;
import com.scxd.gig.security.authentication.role.dto.RoleDTO;
import com.scxd.gig.security.authentication.role.repository.RoleRepository;
import com.scxd.gig.util.SecurityHolder;
import jakarta.persistence.EntityNotFoundException;
import lombok.AllArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class RoleService {


    private final RoleRepository roleRepository;
    private final PermissionService permissionService;


    public List<RoleInfo> getAllRoles() {
        return roleRepository.findAll(Sort.by(new Sort.Order(Sort.Direction.ASC, "roleId")));
    }

    public RoleInfo getRoleById(Integer roleId) {
        return roleRepository.getReferenceById(roleId);
    }

    public void createRole(RoleDTO roleDto) {
        if (null != roleDto.getRoleId()) {
            throw new ServiceException("角色已存在！");
        }
        Optional<RoleInfo> roleInDB = roleRepository.getRoleInfoByRoleName(roleDto.getRoleName());
        if (roleInDB.isPresent()) {
            throw new ServiceException(String.format("角色名称[%s]已被占用！", roleInDB.get().getRoleName()));
        }
        RoleInfo roleInfo = new RoleInfo();
        BeanUtils.copyProperties(roleDto, roleInfo);
        if (null != roleDto.getPermissions()) {
            List<PermissionInfo> permissionInfoList = permissionService.getPermissionsPrior(roleDto.getPermissions().stream().map(PermissionDTO::getPermissionId).collect(Collectors.toSet()));
            roleInfo.setPermissionInfos(new HashSet<>(permissionInfoList));
        }
        roleInfo.setCreatedBy(SecurityHolder.currentUserId().toString());
        roleInfo.setUpdatedBy(SecurityHolder.currentUserId().toString());
        roleRepository.save(roleInfo);
    }

    public void updateRole(RoleDTO roleDto) {
        if (null == roleDto.getRoleId()) {
            throw new ServiceException("角色ID不允许为空！");
        }
        if (Objects.equals(roleDto.getRoleId(), 10000)) {
            throw new ServiceException("ADMIN不允许被修改！");
        }
        try {
            RoleInfo roleToUpdate = roleRepository.getReferenceById(roleDto.getRoleId());
            if (!Objects.equals(roleDto.getRoleName(), roleToUpdate.getRoleName())) {
                roleToUpdate.setRoleName(roleDto.getRoleName());
            }
            List<PermissionInfo> permissionInfoList = permissionService.getPermissionsPrior(roleDto.getPermissions().stream().map(PermissionDTO::getPermissionId).collect(Collectors.toSet()));
            roleToUpdate.setPermissionInfos(new HashSet<>(permissionInfoList));
            if (!Objects.equals(roleDto.getRoleName(), roleToUpdate.getRoleName())) {
                Optional<RoleInfo> roleInDB = roleRepository.getRoleInfoByRoleName(roleDto.getRoleName());
                if (roleInDB.isPresent()) {
                    throw new ServiceException(String.format("角色名称[%s]已被占用！", roleInDB.get().getRoleName()));
                }
                roleToUpdate.setRoleName(roleDto.getRoleName());
            }
            roleToUpdate.setUpdatedBy(SecurityHolder.currentUserId().toString());
            roleRepository.save(roleToUpdate);
        } catch (EntityNotFoundException e) {
            throw new ServiceException("角色不存在！");
        }
    }

    public void deleteRole(Integer roleId) {
        if (null == roleId) {
            throw new ServiceException("角色ID不能为空！");
        }
        if (roleId.equals(10000)) {
            throw new ServiceException("ADMIN不允许被删除！");
        }
        roleRepository.deleteById(roleId);
    }



}
