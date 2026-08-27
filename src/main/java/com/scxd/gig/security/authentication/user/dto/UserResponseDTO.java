package com.scxd.gig.security.authentication.user.dto;

import com.scxd.gig.security.authentication.user.domain.UserInfo;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 用户响应DTO
 * 
 * @author kevin
 */
@Schema(description = "用户信息响应")
public record UserResponseDTO(
        @Schema(description = "用户ID")
        Long id,
        @Schema(description = "用户名")
        String username,
        @Schema(description = "邮箱")
        String email,
        @Schema(description = "昵称")
        String nickname,
        @Schema(description = "头像")
        String avatar

) {
        public static UserResponseDTO of(UserInfo userInfo) {
                return new UserResponseDTO(
                        userInfo.getId(),
                        userInfo.getUsername(),
                        userInfo.getEmail(),
                        userInfo.getNickname(),
                        userInfo.getAvatar()
                );
        }
}