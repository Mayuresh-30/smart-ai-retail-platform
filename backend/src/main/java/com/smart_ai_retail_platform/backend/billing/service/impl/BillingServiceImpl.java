package com.smart_ai_retail_platform.backend.billing.service.impl;

import com.smart_ai_retail_platform.backend.billing.dto.BillResponse;
import com.smart_ai_retail_platform.backend.billing.dto.BillHistoryFilter;
import com.smart_ai_retail_platform.backend.billing.dto.BillSummaryResponse;
import com.smart_ai_retail_platform.backend.billing.dto.DailyBillingMetrics;
import com.smart_ai_retail_platform.backend.billing.dto.ProductSalesSummary;
import com.smart_ai_retail_platform.backend.billing.dto.CreateBillItemRequest;
import com.smart_ai_retail_platform.backend.billing.dto.CreateBillRequest;
import com.smart_ai_retail_platform.backend.billing.entity.Bill;
import com.smart_ai_retail_platform.backend.billing.entity.BillItem;
import com.smart_ai_retail_platform.backend.billing.entity.BillStatus;
import com.smart_ai_retail_platform.backend.billing.entity.PaymentMethod;
import com.smart_ai_retail_platform.backend.billing.exception.BillConflictException;
import com.smart_ai_retail_platform.backend.billing.exception.InvalidBillHistoryFilterException;
import com.smart_ai_retail_platform.backend.billing.mapper.BillMapper;
import com.smart_ai_retail_platform.backend.billing.repository.BillRepository;
import com.smart_ai_retail_platform.backend.billing.repository.BillItemRepository;
import com.smart_ai_retail_platform.backend.billing.service.BillingService;
import com.smart_ai_retail_platform.backend.common.exception.ShopNotFoundException;
import com.smart_ai_retail_platform.backend.common.exception.ResourceNotFoundException;
import com.smart_ai_retail_platform.backend.customer.dto.CustomerResponse;
import com.smart_ai_retail_platform.backend.customer.entity.Customer;
import com.smart_ai_retail_platform.backend.customer.service.CustomerService;
import com.smart_ai_retail_platform.backend.product.dto.ProductResponse;
import com.smart_ai_retail_platform.backend.product.entity.Product;
import com.smart_ai_retail_platform.backend.product.service.ProductService;
import com.smart_ai_retail_platform.backend.shop.entity.Shop;
import com.smart_ai_retail_platform.backend.shop.repository.ShopRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BillingServiceImpl implements BillingService {

    private static final BigDecimal MAX_BILL_AMOUNT = new BigDecimal("9999999999.99");
    private static final int MAX_HISTORY_PAGE_SIZE = 100;
    private static final Pattern BILL_NUMBER_PATTERN =
            Pattern.compile("^BILL-([0-9]+)$", Pattern.CASE_INSENSITIVE);

    private final BillRepository billRepository;
    private final BillItemRepository billItemRepository;
    private final ShopRepository shopRepository;
    private final CustomerService customerService;
    private final ProductService productService;
    private final BillMapper billMapper;
    private final EntityManager entityManager;
    private final Clock businessClock;

    @Override
    @Transactional
    public BillResponse createBill(Long shopId, CreateBillRequest request) {
        Shop shop = shopRepository.findById(shopId)
                .orElseThrow(() -> new ShopNotFoundException(shopId));

        if (request.getPaymentMethod() != null
                && request.getPaymentMethod() != PaymentMethod.CASH) {
            throw new BillConflictException("Only CASH payment is supported");
        }
        validateUniqueProducts(request.getItems());
        CustomerResponse customer = findActiveCustomer(shopId, request.getCustomerId());

        Map<Long, ProductResponse> products = lockAndReduceStock(shopId, request.getItems());
        Bill bill = new Bill();
        bill.setShop(shop);
        if (customer != null) {
            bill.setCustomer(entityManager.getReference(Customer.class, customer.getId()));
        }
        bill.setBillDateTime(LocalDateTime.now(businessClock));
        bill.setPaymentMethod(PaymentMethod.CASH);
        bill.setStatus(BillStatus.PAID);

        int totalItems = 0;
        BigDecimal grandTotal = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        for (CreateBillItemRequest itemRequest : request.getItems()) {
            ProductResponse product = products.get(itemRequest.getProductId());
            int quantity = itemRequest.getQuantity();
            totalItems = addItemCount(totalItems, quantity);
            BigDecimal lineTotal = product.getSellingPrice()
                    .multiply(BigDecimal.valueOf(quantity))
                    .setScale(2, RoundingMode.UNNECESSARY);
            grandTotal = grandTotal.add(lineTotal);
            if (lineTotal.compareTo(MAX_BILL_AMOUNT) > 0
                    || grandTotal.compareTo(MAX_BILL_AMOUNT) > 0) {
                throw new BillConflictException("Bill total exceeds the supported amount");
            }

            BillItem item = new BillItem();
            item.setProduct(entityManager.getReference(Product.class, product.getId()));
            item.setProductName(product.getName());
            item.setQuantity(quantity);
            item.setPriceAtPurchase(product.getSellingPrice());
            item.setSubtotal(lineTotal);
            bill.addItem(item);
        }

        bill.setTotalItems(totalItems);
        bill.setSubtotal(grandTotal);
        bill.setGrandTotal(grandTotal);

        Bill savedBill = billRepository.saveAndFlush(bill);
        return billMapper.toResponse(savedBill);
    }

    @Override
    public Page<BillSummaryResponse> getBillHistory(Long shopId, BillHistoryFilter filter) {
        validatePage(filter.page(), filter.size());
        validateDateRange(filter.fromDate(), filter.toDate());

        Long billId = parseBillNumber(filter.billNumber());
        String customerQuery = normalizeCustomerQuery(filter.customerQuery());
        LocalDateTime fromDateTime = filter.fromDate() == null
                ? null
                : filter.fromDate().atStartOfDay();
        LocalDateTime toDateTimeExclusive = toDateTimeExclusive(filter.toDate());
        PageRequest pageRequest = PageRequest.of(
                filter.page(),
                filter.size(),
                Sort.by(Sort.Order.desc("billDateTime"), Sort.Order.desc("id"))
        );

        return billRepository.searchHistory(
                        shopId,
                        billId,
                        customerQuery,
                        fromDateTime,
                        toDateTimeExclusive,
                        pageRequest
                )
                .map(billMapper::toSummary);
    }

    @Override
    public BillResponse getBill(Long shopId, Long billId) {
        Bill bill = billRepository.findByShopIdAndIdWithItems(shopId, billId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        return billMapper.toResponse(bill);
    }

    @Override
    public DailyBillingMetrics getDailyMetrics(
            Long shopId,
            LocalDateTime fromDateTime,
            LocalDateTime toDateTimeExclusive
    ) {
        DailyBillingMetrics metrics = billRepository.getDailyMetrics(
                shopId,
                BillStatus.PAID,
                fromDateTime,
                toDateTimeExclusive
        );
        return new DailyBillingMetrics(
                metrics.revenue() == null ? BigDecimal.ZERO.setScale(2) : metrics.revenue(),
                metrics.billCount(),
                metrics.savedCustomersServed()
        );
    }

    @Override
    public List<ProductSalesSummary> getTopSellingProducts(
            Long shopId,
            LocalDateTime fromDateTime,
            LocalDateTime toDateTimeExclusive,
            int limit
    ) {
        return billItemRepository.findTopSellingProducts(
                shopId,
                BillStatus.PAID,
                fromDateTime,
                toDateTimeExclusive,
                PageRequest.of(0, limit)
        );
    }

    private void validatePage(int page, int size) {
        if (page < 0) {
            throw new InvalidBillHistoryFilterException("Page must be zero or greater");
        }
        if (size < 1 || size > MAX_HISTORY_PAGE_SIZE) {
            throw new InvalidBillHistoryFilterException(
                    "Page size must be between 1 and " + MAX_HISTORY_PAGE_SIZE
            );
        }
    }

    private void validateDateRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new InvalidBillHistoryFilterException(
                    "fromDate must be on or before toDate"
            );
        }
    }

    private Long parseBillNumber(String billNumber) {
        if (billNumber == null || billNumber.isBlank()) {
            return null;
        }

        Matcher matcher = BILL_NUMBER_PATTERN.matcher(billNumber.trim());
        if (!matcher.matches()) {
            throw new InvalidBillHistoryFilterException(
                    "billNumber must use the format BILL- followed by digits"
            );
        }

        try {
            return Long.parseLong(matcher.group(1));
        } catch (NumberFormatException exception) {
            throw new InvalidBillHistoryFilterException("billNumber is outside the supported range");
        }
    }

    private String normalizeCustomerQuery(String customerQuery) {
        if (customerQuery == null || customerQuery.isBlank()) {
            return null;
        }
        String normalized = customerQuery.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 100) {
            throw new InvalidBillHistoryFilterException(
                    "customerQuery must not exceed 100 characters"
            );
        }
        return normalized;
    }

    private LocalDateTime toDateTimeExclusive(LocalDate toDate) {
        if (toDate == null) {
            return null;
        }
        try {
            return toDate.plusDays(1).atStartOfDay();
        } catch (DateTimeException exception) {
            throw new InvalidBillHistoryFilterException("toDate is outside the supported range");
        }
    }

    private CustomerResponse findActiveCustomer(Long shopId, Long customerId) {
        if (customerId == null) {
            return null;
        }

        CustomerResponse customer = customerService.getCustomer(shopId, customerId);
        if (!customer.isActive()) {
            throw new BillConflictException("Inactive customers cannot be used for new bills");
        }
        return customer;
    }

    private Map<Long, ProductResponse> lockAndReduceStock(
            Long shopId,
            List<CreateBillItemRequest> items
    ) {
        Map<Long, ProductResponse> products = new HashMap<>();
        items.stream()
                .sorted(Comparator.comparing(CreateBillItemRequest::getProductId))
                .forEach(item -> products.put(
                        item.getProductId(),
                        productService.reduceStockForSale(
                                shopId,
                                item.getProductId(),
                                item.getQuantity()
                        )
                ));
        return products;
    }

    private void validateUniqueProducts(List<CreateBillItemRequest> items) {
        Set<Long> productIds = new HashSet<>();
        for (CreateBillItemRequest item : items) {
            if (!productIds.add(item.getProductId())) {
                throw new BillConflictException(
                        "A product may appear only once in a bill; combine its quantities"
                );
            }
        }
    }

    private int addItemCount(int totalItems, int quantity) {
        try {
            return Math.addExact(totalItems, quantity);
        } catch (ArithmeticException exception) {
            throw new BillConflictException("Total bill quantity is too large");
        }
    }
}
