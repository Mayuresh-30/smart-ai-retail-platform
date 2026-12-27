package com.smart_ai_retail_platform.backend.auth.service;

import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.owner.entity.Owner;
import com.smart_ai_retail_platform.backend.owner.repository.OwnerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OwnerUserDetailsService implements UserDetailsService {

    private final OwnerRepository ownerRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) {
        Owner owner = ownerRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid email or password"));
        return OwnerPrincipal.from(owner);
    }

    @Transactional(readOnly = true)
    public OwnerPrincipal loadByOwnerId(Long ownerId) {
        Owner owner = ownerRepository.findById(ownerId)
                .orElseThrow(() -> new UsernameNotFoundException("Owner no longer exists"));
        return OwnerPrincipal.from(owner);
    }
}
