// src/main/java/org/example/clouddbplatform/controllers/PlanController.java
package org.example.clouddbplatform.controllers;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.entites.Plan;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.services.PlanService;
import org.example.clouddbplatform.services.DBinstanceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/plans")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class PlanController {

    private final PlanService planService;
    // used only to shape the response after provisioning (adds external endpoint, etc.)
    private final DBinstanceService dbinstanceService;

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
        return ResponseEntity.ok(planService.createPlan(plan));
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
     * Provisions a database instance using the selected plan’s defaults/limits, and
     * immediately generates the initial (fixed-price) invoice for the remainder of the month.
     *
     * Request body should contain the minimal DB seed (name, type, dbUsername, dbPassword).
     * Optional fields honored if provided: replicaCount, storageSize, maxConnections, namespace,
     * availabilityZone, firewallIps, backupEnabled.
     */
    @PostMapping("/{planId}/instances")
    public ResponseEntity<DBinstanceResponseDTO> provisionFromPlan(
            @PathVariable Long planId,
            @RequestBody DBinstance seed
    ) throws IOException {

        // Delegate to service: applies plan → provisions infra → creates initial invoice
        DBinstance created = planService.provisionInstanceFromPlan(planId, seed);

        // Build rich response (adds external endpoint / connection string / phpMyAdmin URL when applicable)
        DBinstanceResponseDTO dto = dbinstanceService.buildInstanceResponse(created);
        return ResponseEntity.ok(dto);
    }
}
