package com.scxd.gig.security.authentication.user.domain;

import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Getter
@Entity
@Table(name = "user")
@Schema(description = "用户实体")
public class UserInfo implements UserDetails, Principal{

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Schema(description = "用户ID")
    private Long id;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "用户名")
    private String password;

    @Schema(description = "邮箱地址")
    private String email;

    @Schema(description = "昵称")
    private String nickname;

    @Schema(description = "头像URL")
    private String avatar;

    @Schema(description = "账号是否启用")
    private Boolean enabled = true;


    @Schema(description = "软删除标记", hidden = true)
    private Boolean deleted;

    @Column(updatable = false)
    private LocalDateTime createdTime;

    @Column(updatable = false)
    private String createdBy;

    private LocalDateTime updatedTime;

    private String updatedBy;


    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "user_role",
            joinColumns = {@JoinColumn(name = "user_id")},
            inverseJoinColumns = {@JoinColumn(name = "role_id")})
    private Set<RoleInfo> roles;

    public UserInfo() {
    }

    public UserInfo(String username,String password,String nickname,String email, LocalDateTime createdTime, LocalDateTime updatedTime){
        this.username = username;
        this.password = password;
        this.nickname = nickname;
        this.email = email;
        this.createdTime = createdTime;
        this.updatedTime = updatedTime;
    }

    public void disableUser(){
        this.enabled = true;
    }

    public void deleteUser(){
        this.deleted = true;
    }

    @Override
    public List<? extends GrantedAuthority> getAuthorities() {
        return getAuthorities(roles);
    }

    @Override
    public String getPassword() {
        return this.password;
    }

    @Override
    public String getUsername() {
        return this.username;
    }


}
