package com.healthcare.security.principal;

import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/** Principal built from the database account; the role always comes from the database, never from the token. */
@Getter
@AllArgsConstructor
public class AuthenticatedUser implements UserDetails {

    private final User user;

    public Long getUserId() {
        return user.getId();
    }

    public Role getRole() {
        return user.getRole();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return user.getFirebaseUid();
    }

    @Override
    public boolean isEnabled() {
        return user.isActive();
    }
}
