package org.example.clouddbplatform.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.SneakyThrows;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.services.DBinstanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Optional;


@RestController
@AllArgsConstructor
@RequestMapping("/api/dbinstances")
public class DBinstanceController {
    @Autowired
    private DBinstanceService service;
    @Autowired
    private ObjectMapper objectMapper;
    private static final Logger logger = LoggerFactory.getLogger(DBinstanceController.class);
    // 🔹 Provision (Create)

    @PostMapping("/provision")
    public ResponseEntity<?> provisionInstance(@Valid @RequestBody DBinstance dbinstance) {
        logger.info("Provisioning DBinstance: name={}, type={}, replicaCount={}",
                dbinstance.getName(), dbinstance.getType(), dbinstance.getReplicaCount());
        try {
            DBinstance created = service.provision(dbinstance);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (IllegalArgumentException e) {
            logger.warn("Invalid input: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        } catch (IOException | RuntimeException e) {
            logger.error("Provisioning failed: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to provision database: " + e.getMessage()));
        }
    }
    // 🔹 Read All
    @GetMapping("/getAllInstances")
    public ResponseEntity<List<DBinstance>> getAllInstances() {
        return ResponseEntity.ok(service.getAllInstances());
    }
    // 🔹 Read by ID
    @GetMapping("/getInstanceById/{id}")
    public ResponseEntity<DBinstanceResponseDTO> getInstanceById(@PathVariable Long id) {
        Optional<DBinstance> dbInstanceOpt = service.getInstanceById(id);
        if (dbInstanceOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        DBinstance dbInstance = dbInstanceOpt.get();
        String externalEndpoint = null;
        // Read Terraform output
        String instanceDir = "/app/terraform/instances/" + dbInstance.getIdDBinstance();
        File outputFile = new File(instanceDir + "/terraform.tfstate");
        if (outputFile.exists()) {
            try {
                String tfState = Files.readString(Paths.get(outputFile.getPath()));
                Map<String, Object> state = objectMapper.readValue(tfState, Map.class);
                Map<String, Object> outputs = (Map<String, Object>) state.get("outputs");
                if (outputs != null) {
                    Map<String, Object> endpointOutput = (Map<String, Object>) outputs.get("external_endpoint");
                    if (endpointOutput != null) {
                        externalEndpoint = (String) endpointOutput.get("value");
                    }
                }
            } catch (Exception e) {
                System.err.println("Failed to read Terraform output: " + e.getMessage());
            }
        }
        DBinstanceResponseDTO response = new DBinstanceResponseDTO(dbInstance, externalEndpoint);
        return ResponseEntity.ok(response);
    }
    // 🔹 Update
    @PutMapping("/updateInstance/{id}")
    public ResponseEntity<DBinstance> updateInstance(@PathVariable Long id, @RequestBody DBinstance updated) {
        DBinstance updatedInstance = service.updateInstance(id, updated);
        return ResponseEntity.ok(updatedInstance);
    }

    // 🔹 Delete
    @DeleteMapping("/deleteInstance/{id}")
    public ResponseEntity<Void> deleteInstance(@PathVariable Long id) {
        service.deleteInstance(id);
        return ResponseEntity.noContent().build();
    }

}
