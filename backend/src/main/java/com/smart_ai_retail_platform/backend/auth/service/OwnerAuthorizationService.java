package com.smart_ai_retail_platform.backend.auth.service;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Objects;

@Service
public class OwnerAuthorizationService {

    public void requireOwner(Long requestedOwnerId, Long authenticatedOwnerId) {
        if (!Objects.equals(requestedOwnerId, authenticatedOwnerId)) {
            throw new AccessDeniedException("You cannot access another owner's data");
        }
    }
}
