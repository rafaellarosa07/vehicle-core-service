package br.com.fiap.vehiclecore.repository;

import br.com.fiap.vehiclecore.domain.Vehicle;
import br.com.fiap.vehiclecore.domain.VehicleStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findAllByOrderByPriceAsc();

    List<Vehicle> findByStatusOrderByPriceAsc(VehicleStatus status);
}
