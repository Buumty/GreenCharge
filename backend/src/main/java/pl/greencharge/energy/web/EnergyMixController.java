package pl.greencharge.energy.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.greencharge.energy.business.EnergyMixService;
import pl.greencharge.energy.dto.DailyEnergyMix;

import java.util.List;

@RestController
public class EnergyMixController {

    private final EnergyMixService service;

    public EnergyMixController(EnergyMixService service) {
        this.service = service;
    }

    @GetMapping("/api/energy-mix")
    public ResponseEntity<List<DailyEnergyMix>> getEnergyMix() {
        return ResponseEntity.ok(service.getEnergyMix());
    }
}
