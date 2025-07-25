package org.example.clouddbplatform.controllers;

import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.services.DBinstanceService;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/dbinstances")
@CrossOrigin(origins = "*")
public class DBinstanceController {

    @Autowired
    private DBinstanceService service;

    @PostMapping("/provision")
    public ResponseEntity<DBinstanceResponseDTO> provision(@RequestBody DBinstance dbInstance) throws Exception {
        DBinstance provisioned = service.provision(dbInstance);
        DBinstanceResponseDTO response = service.buildInstanceResponse(provisioned);
        return ResponseEntity.ok(response); // ✅ Return enriched response
    }


    @GetMapping("/getAllInstances")
    public ResponseEntity<List<DBinstanceResponseDTO>> getAllInstances() {
        List<DBinstanceResponseDTO> responses = service.getAllInstances().stream()
                .map(instance -> service.buildInstanceResponse(instance))
                .toList();
        return ResponseEntity.ok(responses);
    }


    @GetMapping("/getInstanceById/{id}")
    public ResponseEntity<Optional<DBinstance>> getInstanceById(@PathVariable Long id) {
        Optional<DBinstance> instance = service.getInstanceById(id);
        return instance.isPresent() ? ResponseEntity.ok(instance) : ResponseEntity.notFound().build();
    }

    @PutMapping("/updateInstance/{id}")
    public ResponseEntity<DBinstance> updateInstance(@PathVariable Long id, @RequestBody DBinstance updated) {
        DBinstance updatedInstance = service.updateInstance(id, updated);
        return ResponseEntity.ok(updatedInstance);
    }

    @DeleteMapping("/deleteInstance/{id}")
    public ResponseEntity<Void> deleteInstance(@PathVariable Long id) {
        service.deleteInstance(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/getInstanceResponse/{id}")
    public ResponseEntity<DBinstanceResponseDTO> getInstanceResponse(@PathVariable Long id) {
        Optional<DBinstance> instance = service.getInstanceById(id);
        if (instance.isPresent()) {
            DBinstanceResponseDTO response = service.buildInstanceResponse(instance.get());
            return ResponseEntity.ok(response);
        } else {
            return ResponseEntity.notFound().build();
        }
    }
    @PutMapping("/stop/{id}")
    public ResponseEntity<DBinstance> stopInstance(@PathVariable Long id) {
        DBinstance stopped = service.scaleInstance(id, 0);
        return ResponseEntity.ok(stopped);
    }

    @PutMapping("/start/{id}")
    public ResponseEntity<DBinstance> startInstance(@PathVariable Long id) {
        DBinstance started = service.scaleInstance(id, null); // null means restore previous value
        return ResponseEntity.ok(started);
    }

}