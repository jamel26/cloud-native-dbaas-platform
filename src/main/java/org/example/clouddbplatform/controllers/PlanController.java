// src/main/java/org/example/clouddbplatform/controllers/PlanController.java
package org.example.clouddbplatform.controllers;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.UserRepository;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.Plan;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.services.DBinstanceService;
import org.example.clouddbplatform.services.PlanService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/plans")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class PlanController {

    private final PlanService planService;
    private final DBinstanceService dbinstanceService; // used to shape responses (endpoint, conn string, etc.)
    private final UserRepository userRepository;

    // ---------- Plans CRUD ----------

    @GetMapping
    public ResponseEntity<List<Plan>> getAllPlans() {
        return ResponseEntity.ok(planService.getAllPlans());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Plan> getPlanById(@PathVariable Long id) {
        return ResponseEntity.ok(planService.getPlanById(id));
    }

    @PostMapping
    public ResponseEntity<Plan> createPlan(@RequestBody Plan plan) {
        Plan created = planService.createPlan(plan);
        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Plan> updatePlan(@PathVariable Long id, @RequestBody Plan updated) {
        return ResponseEntity.ok(planService.updatePlan(id, updated));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePlan(@PathVariable Long id) {
        planService.deletePlan(id);
        return ResponseEntity.noContent().build();
    }

    // ---------- Provision DB from a Plan ----------

    /**
     * Provisions a database instance using the selected plan’s defaults/limits,
     * and immediately generates the initial invoice for the remainder of the month.
     *
     * Body must include: name, type, dbUsername, dbPassword.
     * Optional: replicaCount, storageSize, maxConnections, namespace, availabilityZone,
     * firewallIps, backupEnabled, tags.
     */
    @PostMapping("/{planId}/instances")
    public ResponseEntity<DBinstanceResponseDTO> provisionFromPlan(
            @PathVariable Long planId,
            @RequestBody DBinstance seed,
            Authentication authentication
    ) throws IOException {

        if (authentication == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        // Resolve the authenticated user (owner) from principal email/username
        String email = authentication.getName();
        User owner = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Owner not found: " + email));

        // Ensure owner is set so PlanService validation passes
        seed.setOwner(owner);

        // Delegate: plan → provision infra → create initial invoice
        DBinstance created = planService.provisionInstanceFromPlan(planId, seed);

        // Build a rich response (external endpoint, connection string, phpMyAdmin URL, etc.)
        DBinstanceResponseDTO dto = dbinstanceService.buildInstanceResponse(created);

        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/dbinstances/{id}")
                .buildAndExpand(created.getIdDBinstance())
                .toUri();

        return ResponseEntity.created(location).body(dto);
    }

    // ---------- Local exception mapping (optional; keeps responses clean) ----------

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }
}
