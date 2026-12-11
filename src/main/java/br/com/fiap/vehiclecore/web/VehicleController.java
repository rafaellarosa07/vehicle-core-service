package br.com.fiap.vehiclecore.web;

import br.com.fiap.vehiclecore.domain.VehicleStatus;
import br.com.fiap.vehiclecore.service.VehicleService;
import br.com.fiap.vehiclecore.web.dto.VehicleRequest;
import br.com.fiap.vehiclecore.web.dto.VehicleResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/vehicles")
@Tag(name = "Veículos", description = "Cadastro e edição de veículos à venda")
public class VehicleController {

    private final VehicleService vehicleService;

    public VehicleController(VehicleService vehicleService) {
        this.vehicleService = vehicleService;
    }

    @PostMapping
    @Operation(summary = "Cadastra um veículo para venda (marca, modelo, ano, cor, preço)")
    public ResponseEntity<VehicleResponse> create(@Valid @RequestBody VehicleRequest request) {
        VehicleResponse created = vehicleService.create(request);
        return ResponseEntity.created(URI.create("/vehicles/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edita os dados de um veículo")
    public VehicleResponse update(@PathVariable UUID id, @Valid @RequestBody VehicleRequest request) {
        return vehicleService.update(id, request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta um veículo do cadastro")
    public VehicleResponse findById(@PathVariable UUID id) {
        return vehicleService.findById(id);
    }

    @GetMapping
    @Operation(summary = "Lista o cadastro de veículos (uso administrativo; listagens de venda ficam no serviço de vendas)")
    public List<VehicleResponse> list(@RequestParam(required = false) VehicleStatus status) {
        return vehicleService.list(status);
    }
}
