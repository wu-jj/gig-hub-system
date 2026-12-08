package com.scxd.gig.security.authentication.user.domain;

import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authorization.ClientType;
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

    @Schema(description = "工号，工厂内唯一")
    private String employeeNo;

    @Schema(description = "展示称呼（职务编号或姓名）")
    private String displayName;

    @Schema(description = "所属工厂")
    private Long factoryId;

    @Schema(description = "所属车间，业务岗位必填")
    private Long workshopId;

    @Schema(description = "可用端：APP/WEB/BOTH")
    private String clientScope = "BOTH";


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

    /**
     * 启停用账号。停用后不能登录，既有会话的下一次业务请求同样被拒绝，历史记录保留。
     */
    public void changeEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 维护账号授权资料（工号、展示称呼、工厂/车间归属、可用端）。
     * 归属组织的存在性与一致性由调用方校验后再传入，此处不做存在性判断。
     */
    public void changeAuthority(String employeeNo, String displayName, Long factoryId, Long workshopId, String clientScope) {
        this.employeeNo = employeeNo;
        this.displayName = displayName;
        this.factoryId = factoryId;
        this.workshopId = workshopId;
        this.clientScope = clientScope;
    }

    /**
     * 整体替换授权角色集合。角色存在性与业务岗位车间约束由调用方校验。
     */
    public void changeRoles(Set<RoleInfo> roles) {
        this.roles = roles;
    }

    /**
     * 记录本次维护的操作人与时间。
     */
    public void markUpdated(String operator, LocalDateTime time) {
        this.updatedBy = operator;
        this.updatedTime = time;
    }

    /**
     * 账号是否允许在指定端使用。
     */
    public boolean allowsClient(ClientType clientType) {
        String scope = clientScope == null ? "BOTH" : clientScope.trim().toUpperCase();
        return "BOTH".equals(scope) || scope.equals(clientType.name());
    }

    /**
     * 展示称呼：优先展示称呼，其次昵称，最后登录账号。
     */
    public String displayLabel() {
        if (displayName != null && !displayName.isBlank()) {
            return displayName;
        }
        if (nickname != null && !nickname.isBlank()) {
            return nickname;
        }
        return username;
    }

    @Override
    public boolean isEnabled() {
        return Boolean.TRUE.equals(this.enabled) && !Boolean.TRUE.equals(this.deleted);
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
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
