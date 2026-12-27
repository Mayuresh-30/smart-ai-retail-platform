package com.smart_ai_retail_platform.backend.auth.principal;

import com.smart_ai_retail_platform.backend.owner.entity.Owner;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public final class OwnerPrincipal implements UserDetails {

    private final Long ownerId;
    private final String email;
    private final String passwordHash;
    private final String sessionId;

    private OwnerPrincipal(Long ownerId, String email, String passwordHash, String sessionId) {
        this.ownerId = ownerId;
        this.email = email;
        this.passwordHash = passwordHash;
        this.sessionId = sessionId;
    }

    public static OwnerPrincipal from(Owner owner) {
        return new OwnerPrincipal(owner.getId(), owner.getEmail(), owner.getPassword(), null);
    }

    public OwnerPrincipal withSessionId(String sessionId) {
        return new OwnerPrincipal(ownerId, email, passwordHash, sessionId);
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getSessionId() {
        return sessionId;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of();
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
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
    public boolean isEnabled() {
        return true;
    }
}
