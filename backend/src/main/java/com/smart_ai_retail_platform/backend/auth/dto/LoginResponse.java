package com.smart_ai_retail_platform.backend.auth.dto;

import com.smart_ai_retail_platform.backend.owner.dto.OwnerResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {
    private String accessToken;
    private String tokenType;
    private long expiresInSeconds;
    private OwnerResponse owner;
}
