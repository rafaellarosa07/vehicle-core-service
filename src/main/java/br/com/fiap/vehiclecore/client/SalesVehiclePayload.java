package br.com.fiap.vehiclecore.client;

import br.com.fiap.vehiclecore.domain.Vehicle;
import java.math.BigDecimal;

/** Contrato enviado ao serviço de vendas em PUT /internal/vehicles/{id}. */
public record SalesVehiclePayload(String brand, String model, Integer year, String color, BigDecimal price) {

    public static SalesVehiclePayload from(Vehicle vehicle) {
        return new SalesVehiclePayload(vehicle.getBrand(), vehicle.getModel(), vehicle.getYear(), vehicle.getColor(),
                vehicle.getPrice());
    }
}
