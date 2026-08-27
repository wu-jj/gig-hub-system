package com.scxd.gig.security.authentication.role.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;

@Setter
@Getter
@Entity
@Table(name = "permission")
public class PermissionInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "ID")
    private Long permissionId;
    @Column(name = "NAME")
    private String permissionName;
    private String permissions;
    private Long parentId;
}
