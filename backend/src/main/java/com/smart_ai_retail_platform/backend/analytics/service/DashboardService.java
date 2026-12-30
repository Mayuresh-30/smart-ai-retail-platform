package com.smart_ai_retail_platform.backend.analytics.service;

import com.smart_ai_retail_platform.backend.analytics.dto.DashboardResponse;

public interface DashboardService {

    DashboardResponse getDashboard(Long shopId);
}
