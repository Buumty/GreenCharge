package pl.greencharge.energy.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.greencharge.energy.business.ChargingWindowService;
import pl.greencharge.energy.business.exception.ChargingWindowNotFoundException;
import pl.greencharge.energy.dto.ChargingWindow;

@RestController
public class ChargingWindowController {

    private final ChargingWindowService service;

    public ChargingWindowController(ChargingWindowService service) {
        this.service = service;
    }

    @GetMapping("/api/charging-window")
    public ResponseEntity<ChargingWindow> getChargingWindow(
            @RequestParam("hours") int hours) {

        ChargingWindow window = service.findBestWindow(hours)
                .orElseThrow(ChargingWindowNotFoundException::new);

        return ResponseEntity.ok(window);
    }
}
