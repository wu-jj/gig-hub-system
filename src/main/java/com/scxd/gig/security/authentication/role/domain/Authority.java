package com.scxd.gig.security.authentication.role.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Setter;
import org.springframework.security.core.GrantedAuthority;

import java.util.Objects;


@Setter
public class Authority implements GrantedAuthority {

    public Authority() {

    }

    public Authority(String authority) {
        this.permission = authority;
    }

    @JsonProperty("authority")
    private String permission;


    @Override
    public String getAuthority() {
        return this.permission;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Authority authority1 = (Authority) o;
        return Objects.equals(permission, authority1.permission);
    }

    @Override
    public int hashCode() {
        return Objects.hash(permission);
    }
}
