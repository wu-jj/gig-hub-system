package com.scxd.gig.security.authentication.user.controller;


import com.scxd.gig.application.request.Request;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.security.authentication.user.command.query.QueryUserCommand;
import com.scxd.gig.security.authentication.user.command.write.CreateUserCommand;
import com.scxd.gig.security.authentication.user.command.write.DeleteUserCommand;
import com.scxd.gig.security.authentication.user.command.write.UpdateUserAuthorityCommand;
import com.scxd.gig.security.authentication.user.dto.UserAccountDTO;
import com.scxd.gig.security.authentication.user.dto.UserAdminDTO;
import com.scxd.gig.security.authentication.user.dto.UserResponseDTO;
import com.scxd.gig.security.authentication.user.service.UserAuthorityService;
import com.scxd.gig.security.authentication.user.service.UserCommandService;
import com.scxd.gig.security.authentication.user.service.UserDomainService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "用户管理", description = "用户信息相关接口")
@RestController
@RequestMapping("/user")
public class UserController {
    private final UserCommandService userCommandService;
    private final UserDomainService userDomainService;
    private final UserAuthorityService userAuthorityService;

    public UserController(UserCommandService userCommandService,
                          UserDomainService userDomainService,
                          UserAuthorityService userAuthorityService) {
        this.userCommandService = userCommandService;
        this.userDomainService = userDomainService;
        this.userAuthorityService = userAuthorityService;
    }

    @Operation(summary = "用户注册", description = "新用户注册")
    @PostMapping("/register")
    public Response<String> register(@Valid @RequestBody CreateUserCommand command) {
        userCommandService.createUser(command);
        return Response.success();
    }


    @Operation(summary = "获取当前用户信息", description = "获取当前登录用户的详细信息")
    @GetMapping("/me")
    public Response<UserResponseDTO> getCurrentUser() {
        UserResponseDTO response = userDomainService.getCurrentUser();
        return Response.success(response);
    }

    @Operation(summary = "根据查询获取用户信息", description = "返回账号状态与当前授权资料，仅超级管理员可用")
    @PostMapping("/all")
    public Response<Page<UserAdminDTO>> getUser(@RequestBody Request<QueryUserCommand> command) {
        return Response.success(userCommandService.getUser(command));
    }


    @Operation(summary = "禁用用户", description = "禁用用户")
    @PostMapping("/delete")
    public Response<String> deleteUser(@RequestBody DeleteUserCommand command) {
        userCommandService.deleteUser(command);
        return Response.success();
    }

    @Operation(summary = "维护账号授权", description = "维护工号、展示称呼、工厂/车间归属、可用端、业务角色与启停用；仅超级管理员可用")
    @PutMapping("/authority")
    public Response<UserAccountDTO> updateAuthority(@Valid @RequestBody UpdateUserAuthorityCommand command) {
        return Response.success(userAuthorityService.updateAuthority(command));
    }

    @Operation(summary = "查询派工候选人员", description = "按角色与车间返回启用中的人员；非超级管理员只能查询本车间")
    @GetMapping("/candidates")
    public Response<List<UserAccountDTO>> candidates(@RequestParam List<Integer> roleIds,
                                                     @RequestParam(required = false) Long workshopId) {
        return Response.success(userAuthorityService.candidates(roleIds, workshopId));
    }
}
