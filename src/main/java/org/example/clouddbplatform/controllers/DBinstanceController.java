package org.example.clouddbplatform.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.services.DBinstanceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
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
    // 🔹 Provision (Create)
    @PostMapping("/provision")
    public ResponseEntity<DBinstance> provisionInstance(@RequestBody DBinstance dbinstance) {
        DBinstance created = service.provision(dbinstance);
        return ResponseEntity.ok(created);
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
