ALTER TABLE category
    ADD CONSTRAINT uk_category_id_shop UNIQUE (id, shop_id);

CREATE TABLE product (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    shop_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    selling_price DECIMAL(12, 2) NOT NULL,
    quantity INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_product_shop FOREIGN KEY (shop_id) REFERENCES shop (id),
    CONSTRAINT fk_product_category_same_shop
        FOREIGN KEY (category_id, shop_id) REFERENCES category (id, shop_id),
    CONSTRAINT ck_product_selling_price_positive CHECK (selling_price > 0),
    CONSTRAINT ck_product_quantity_nonnegative CHECK (quantity >= 0),
    CONSTRAINT ck_product_status_quantity CHECK (
        (status = 'ACTIVE' AND quantity > 0)
        OR (status = 'OUT_OF_STOCK' AND quantity = 0)
        OR status = 'DISCONTINUED'
    )
);

CREATE INDEX idx_product_shop_category ON product (shop_id, category_id);
CREATE INDEX idx_product_category_shop ON product (category_id, shop_id);
CREATE INDEX idx_product_shop_name ON product (shop_id, name);
