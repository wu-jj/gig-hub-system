package com.scxd.gig.security.authentication.user.controller;


import com.scxd.gig.application.request.Request;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.security.authentication.user.command.query.QueryUserCommand;
import com.scxd.gig.security.authentication.user.command.write.CreateUserCommand;
import com.scxd.gig.security.authentication.user.command.write.DeleteUserCommand;
import com.scxd.gig.security.authentication.user.dto.UserResponseDTO;
import com.scxd.gig.security.authentication.user.service.UserCommandService;
import com.scxd.gig.security.authentication.user.service.UserDomainService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

@Tag(name = "用户管理", description = "用户信息相关接口")
@RestController
@RequestMapping("/user")
public class UserController {
    private final UserCommandService userCommandService;
    private final UserDomainService userDomainService;

    public UserController(UserCommandService userCommandService, UserDomainService userDomainService) {
        this.userCommandService = userCommandService;
        this.userDomainService = userDomainService;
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

    @Operation(summary = "根据查询获取用户信息", description = "根据查询获取用户信息")
    @PostMapping("/all")
    public Response<Page<UserResponseDTO>> getUser(@RequestBody Request<QueryUserCommand> command) {
        return Response.success(userCommandService.getUser(command));
    }


    @Operation(summary = "禁用用户", description = "禁用用户")
    @PostMapping("/delete")
    public Response<String> deleteUser(@RequestBody DeleteUserCommand command) {
        userCommandService.deleteUser(command);
        return Response.success();
    }
}
