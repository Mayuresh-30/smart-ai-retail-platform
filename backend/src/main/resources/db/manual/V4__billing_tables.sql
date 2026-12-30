CREATE TABLE bill (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    shop_id BIGINT NOT NULL,
    customer_id BIGINT NULL,
    bill_date_time TIMESTAMP NOT NULL,
    payment_method VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    total_items INT NOT NULL,
    subtotal DECIMAL(12, 2) NOT NULL,
    grand_total DECIMAL(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_bill_shop FOREIGN KEY (shop_id) REFERENCES shop (id),
    CONSTRAINT fk_bill_customer FOREIGN KEY (customer_id) REFERENCES customer (id),
    CONSTRAINT ck_bill_cash_only CHECK (payment_method = 'CASH'),
    CONSTRAINT ck_bill_paid_status CHECK (status = 'PAID'),
    CONSTRAINT ck_bill_total_items_positive CHECK (total_items > 0),
    CONSTRAINT ck_bill_subtotal_positive CHECK (subtotal > 0),
    CONSTRAINT ck_bill_grand_total_positive CHECK (grand_total > 0),
    CONSTRAINT ck_bill_totals_equal CHECK (subtotal = grand_total)
);

CREATE TABLE bill_item (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    bill_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(150) NOT NULL,
    quantity INT NOT NULL,
    price_at_purchase DECIMAL(12, 2) NOT NULL,
    subtotal DECIMAL(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_bill_item_bill_product UNIQUE (bill_id, product_id),
    CONSTRAINT fk_bill_item_bill FOREIGN KEY (bill_id) REFERENCES bill (id),
    CONSTRAINT fk_bill_item_product FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT ck_bill_item_quantity_positive CHECK (quantity > 0),
    CONSTRAINT ck_bill_item_price_positive CHECK (price_at_purchase > 0),
    CONSTRAINT ck_bill_item_subtotal_positive CHECK (subtotal > 0)
);

CREATE INDEX idx_bill_shop_datetime ON bill (shop_id, bill_date_time);
CREATE INDEX idx_bill_shop_customer ON bill (shop_id, customer_id);
CREATE INDEX idx_bill_item_product ON bill_item (product_id);
