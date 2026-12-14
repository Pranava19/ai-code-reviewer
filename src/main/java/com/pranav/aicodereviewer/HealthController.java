package com.pranav.aicodereviewer;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Health check controller.
 */
@RestController
public class HealthController {

    /**
     * Returns a simple health status string.
     *
     * @return "ok"
     */
    @GetMapping("/health")
    public String health() {
        return "ok";
    }
}
