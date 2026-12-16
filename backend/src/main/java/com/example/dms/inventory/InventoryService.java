package com.example.dms.inventory;

import com.example.dms.common.BusinessException;
import com.example.dms.common.TenantContext;
import com.example.dms.product.ProductRepository;
import com.example.dms.report.DashboardChangedEvent;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {

    private final StockItemRepository stockItemRepository;

    private final InventoryTransactionRepository inventoryTransactionRepository;

    private final WarehouseRepository warehouseRepository;

    private final ProductRepository productRepository;

    private final JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public WarehouseResponse defaultWarehouse() {
        return warehouseRepository.findFirstByTenantIdOrderByIdAsc(TenantContext.tenantRequired())
            .map(WarehouseResponse::from)
            .orElseThrow(() -> new BusinessException("Warehouse is not configured"));
    }

    @Transactional(readOnly = true)
    public void validateWarehouse(Long tenantId, Long warehouseId) {
        if (!warehouseRepository.existsByIdAndTenantId(warehouseId, tenantId)) {
            throw new BusinessException("Warehouse not found");
        }
    }

    @Transactional
    public void increase(
        Long tenantId,
        Long warehouseId,
        Long productId,
        int quantity,
        String sourceType,
        Long sourceId,
        String note
    ) {
        validateWarehouse(tenantId, warehouseId);
        if (!productRepository.existsByIdAndTenantIdAndDeletedAtIsNullAndActiveTrue(productId, tenantId)) {
            throw new BusinessException("Product is unavailable or inactive");
        }

        jdbcTemplate.update(
            "insert into stock_items(tenant_id, warehouse_id, product_id, quantity_on_hand, version) "
                + "values (?, ?, ?, 0, 0) on conflict (tenant_id, warehouse_id, product_id) do nothing",
            tenantId,
            warehouseId,
            productId
        );

        StockItem stockItem = stockItemRepository.lock(tenantId, warehouseId, productId)
            .orElseThrow(() -> new BusinessException("Stock item not found"));

        int beforeQuantity = stockItem.getQuantityOnHand();
        stockItem.setQuantityOnHand(beforeQuantity + quantity);

        saveTransaction(
            tenantId,
            warehouseId,
            productId,
            sourceType,
            sourceId,
            "IN",
            quantity,
            beforeQuantity,
            beforeQuantity + quantity,
            note
        );
        publishDashboardChanged(tenantId);
    }

    @Transactional
    public void deduct(
        Long tenantId,
        Long warehouseId,
        Long productId,
        int quantity,
        String sourceType,
        Long sourceId,
        String note
    ) {
        StockItem stockItem = stockItemRepository.lock(tenantId, warehouseId, productId)
            .orElseThrow(() -> new BusinessException(
                "Product " + productId +
                " has not been stocked in warehouse " + warehouseId
            ));

        int beforeQuantity = stockItem.getQuantityOnHand();
        if (beforeQuantity < quantity) {
            throw new BusinessException(
                "Insufficient stock for product " + productId +
                ". Available: " + beforeQuantity +
                ", required: " + quantity
            );
        }

        stockItem.setQuantityOnHand(beforeQuantity - quantity);

        saveTransaction(
            tenantId,
            warehouseId,
            productId,
            sourceType,
            sourceId,
            "OUT",
            quantity,
            beforeQuantity,
            beforeQuantity - quantity,
            note
        );
        publishDashboardChanged(tenantId);
    }

    private void publishDashboardChanged(Long tenantId) {
        if (eventPublisher != null && tenantId != null) {
            eventPublisher.publishEvent(new DashboardChangedEvent(tenantId));
        }
    }

    @Transactional(readOnly = true)
    public List<StockItemResponse> stock() {
        return stockItemRepository.findByTenantId(TenantContext.tenantRequired())
            .stream()
            .map(StockItemResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public Page<InventoryTransactionResponse> history(Pageable pageable) {
        return inventoryTransactionRepository.findByTenantIdOrderByCreatedAtDescIdDesc(
            TenantContext.tenantRequired(),
            pageable
        ).map(InventoryTransactionResponse::from);
    }

    private void saveTransaction(
        Long tenantId,
        Long warehouseId,
        Long productId,
        String sourceType,
        Long sourceId,
        String direction,
        int quantity,
        int beforeQuantity,
        int afterQuantity,
        String note
    ) {
        inventoryTransactionRepository.save(
            InventoryTransaction.builder()
                .tenantId(tenantId)
                .warehouseId(warehouseId)
                .productId(productId)
                .sourceType(sourceType)
                .sourceId(sourceId)
                .direction(direction)
                .quantity(quantity)
                .beforeQuantity(beforeQuantity)
                .afterQuantity(afterQuantity)
                .note(note)
                .createdBy(TenantContext.userOrZero())
                .build()
        );
    }
}
