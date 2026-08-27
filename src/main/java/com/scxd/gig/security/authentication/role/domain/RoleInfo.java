package com.scxd.gig.security.authentication.role.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Set;

@Getter
@Setter
@Entity
@Table(name = "role")
public class RoleInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ID")
    private Integer roleId;
    @Column(name = "NAME")
    private String roleName;
    @Column(updatable = false)
    private String createdBy;
    @Column(updatable = false, insertable = false)
    private LocalDateTime createdTime;
    @Column(updatable = false)
    private String updatedBy;
    @Column(updatable = false, insertable = false)
    private LocalDateTime updatedTime;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "ROLE_PERMISSION",
            joinColumns = {@JoinColumn(name = "ROLE_ID")},
            inverseJoinColumns = {@JoinColumn(name = "PERMISSION_ID")})
    private Set<PermissionInfo> permissionInfos;
}
