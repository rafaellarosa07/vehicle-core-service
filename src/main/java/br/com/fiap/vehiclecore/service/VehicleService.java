package br.com.fiap.vehiclecore.service;

import br.com.fiap.vehiclecore.client.SalesServiceClient;
import br.com.fiap.vehiclecore.client.SalesVehiclePayload;
import br.com.fiap.vehiclecore.domain.Vehicle;
import br.com.fiap.vehiclecore.domain.VehicleStatus;
import br.com.fiap.vehiclecore.exception.BusinessException;
import br.com.fiap.vehiclecore.repository.VehicleRepository;
import br.com.fiap.vehiclecore.web.dto.VehicleRequest;
import br.com.fiap.vehiclecore.web.dto.VehicleResponse;
import java.time.Clock;
import java.time.Year;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VehicleService {

    private final VehicleRepository vehicleRepository;
    private final SalesServiceClient salesServiceClient;
    private final Clock clock;

    public VehicleService(VehicleRepository vehicleRepository, SalesServiceClient salesServiceClient, Clock clock) {
        this.vehicleRepository = vehicleRepository;
        this.salesServiceClient = salesServiceClient;
        this.clock = clock;
    }

    /**
     * Cadastra o veículo e o disponibiliza no serviço de vendas. Se o serviço de vendas recusar ou estiver
     * indisponível, a transação local é desfeita (rollback), mantendo os dois serviços consistentes.
     */
    @Transactional
    public VehicleResponse create(VehicleRequest request) {
        validateYear(request.year());
        Vehicle vehicle = vehicleRepository.saveAndFlush(new Vehicle(UUID.randomUUID(), request.brand(),
                request.model(), request.year(), request.color(), request.price()));
        salesServiceClient.upsertVehicle(vehicle.getId(), SalesVehiclePayload.from(vehicle));
        return VehicleResponse.from(vehicle);
    }

    /** Edita os dados do veículo. Veículos vendidos (ou com venda em andamento) não podem ser editados. */
    @Transactional
    public VehicleResponse update(UUID id, VehicleRequest request) {
        validateYear(request.year());
        Vehicle vehicle = findEntity(id);
        if (vehicle.getStatus() == VehicleStatus.SOLD) {
            throw BusinessException.conflict("Veículo já foi vendido e não pode ser editado");
        }
        vehicle.update(request.brand(), request.model(), request.year(), request.color(), request.price());
        vehicleRepository.flush();
        salesServiceClient.upsertVehicle(vehicle.getId(), SalesVehiclePayload.from(vehicle));
        return VehicleResponse.from(vehicle);
    }

    @Transactional(readOnly = true)
    public VehicleResponse findById(UUID id) {
        return VehicleResponse.from(findEntity(id));
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> list(VehicleStatus status) {
        List<Vehicle> vehicles = status == null
                ? vehicleRepository.findAllByOrderByPriceAsc()
                : vehicleRepository.findByStatusOrderByPriceAsc(status);
        return vehicles.stream().map(VehicleResponse::from).toList();
    }

    private Vehicle findEntity(UUID id) {
        return vehicleRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Veículo não encontrado"));
    }

    private void validateYear(int year) {
        int maxYear = Year.now(clock).getValue() + 1;
        if (year > maxYear) {
            throw BusinessException.badRequest("Ano do veículo não pode ser maior que " + maxYear);
        }
    }
}
