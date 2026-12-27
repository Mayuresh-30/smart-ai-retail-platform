CREATE TABLE category (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    shop_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    normalized_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_category_shop_normalized_name UNIQUE (shop_id, normalized_name),
    CONSTRAINT fk_category_shop FOREIGN KEY (shop_id) REFERENCES shop (id)
);

CREATE INDEX idx_category_shop ON category (shop_id);
