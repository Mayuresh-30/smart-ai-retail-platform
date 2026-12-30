package com.smart_ai_retail_platform.backend.billing.mapper;

import com.smart_ai_retail_platform.backend.billing.dto.BillItemResponse;
import com.smart_ai_retail_platform.backend.billing.dto.BillResponse;
import com.smart_ai_retail_platform.backend.billing.dto.BillSummaryResponse;
import com.smart_ai_retail_platform.backend.billing.entity.Bill;
import com.smart_ai_retail_platform.backend.billing.entity.BillItem;
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import java.util.Locale;

@Mapper(
        componentModel = "spring",
        injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface BillMapper {

    @Mapping(target = "billNumber", expression = "java(formatBillNumber(bill.getId()))")
    @Mapping(target = "shopId", source = "shop.id")
    @Mapping(target = "customerId", source = "customer.id")
    BillResponse toResponse(Bill bill);

    @Mapping(target = "billNumber", expression = "java(formatBillNumber(bill.getId()))")
    @Mapping(target = "shopId", source = "shop.id")
    @Mapping(target = "customerId", source = "customer.id")
    @Mapping(target = "customerName", source = "customer.name")
    BillSummaryResponse toSummary(Bill bill);

    @Mapping(target = "productId", source = "product.id")
    BillItemResponse toItemResponse(BillItem item);

    default String formatBillNumber(Long id) {
        return String.format(Locale.ROOT, "BILL-%08d", id);
    }
}
