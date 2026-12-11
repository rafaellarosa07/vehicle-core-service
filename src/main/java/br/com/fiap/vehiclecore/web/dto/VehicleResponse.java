package br.com.fiap.vehiclecore.web.dto;

import br.com.fiap.vehiclecore.domain.Vehicle;
import br.com.fiap.vehiclecore.domain.VehicleStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record VehicleResponse(UUID id, String brand, String model, Integer year, String color, BigDecimal price,
                              VehicleStatus status, Instant createdAt, Instant updatedAt) {

    public static VehicleResponse from(Vehicle vehicle) {
        return new VehicleResponse(vehicle.getId(), vehicle.getBrand(), vehicle.getModel(), vehicle.getYear(),
                vehicle.getColor(), vehicle.getPrice(), vehicle.getStatus(), vehicle.getCreatedAt(),
                vehicle.getUpdatedAt());
    }
}
