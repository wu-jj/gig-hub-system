package com.scxd.gig.security.authentication.role.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.security.authentication.role.dto.RoleDTO;
import com.scxd.gig.security.authentication.role.service.RoleService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/role")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService roleService;

    @GetMapping
    public Response<List<RoleDTO>> getAllRoles() {
        return Response.success(RoleDTO.roleListToRoleDtoList(roleService.getAllRoles()));
    }

    @Operation(summary = "创建角色")
    @PostMapping
    public Response<String> createRole(@RequestBody RoleDTO roleDto) {
        roleService.createRole(roleDto);
        return Response.success();
    }

    @Operation(summary = "编辑角色")
    @PutMapping
    public Response<String> updateRole(@RequestBody RoleDTO roleDto) {
        roleService.updateRole(roleDto);
        return Response.success();
    }

    @Operation(summary = "删除角色")
    @DeleteMapping("{roleId}")
    public Response<String> deleteRole(@PathVariable Integer roleId) {
        roleService.deleteRole(roleId);
        return Response.success();
    }
}
