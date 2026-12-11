CREATE TABLE vehicles (
    id               UUID PRIMARY KEY,
    brand            VARCHAR(60)              NOT NULL,
    model            VARCHAR(60)              NOT NULL,
    manufacture_year INTEGER                  NOT NULL,
    color            VARCHAR(60)              NOT NULL,
    price            NUMERIC(12, 2)           NOT NULL,
    status           VARCHAR(10)              NOT NULL,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_vehicles_status_price ON vehicles (status, price);

CREATE TABLE payment_notifications (
    id           UUID PRIMARY KEY,
    payment_code UUID                     NOT NULL,
    status       VARCHAR(10)              NOT NULL,
    outcome      VARCHAR(10)              NOT NULL,
    detail       VARCHAR(255),
    received_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_payment_notifications_code ON payment_notifications (payment_code);
