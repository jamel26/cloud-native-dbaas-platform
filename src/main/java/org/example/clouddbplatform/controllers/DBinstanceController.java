package org.example.clouddbplatform.controllers;

import lombok.AllArgsConstructor;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.services.DBinstanceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@AllArgsConstructor
@RequestMapping("/api/dbinstances")
public class DBinstanceController {
    @Autowired
    private DBinstanceService service;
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
    public ResponseEntity<DBinstance> getInstanceById(@PathVariable Long id) {
        return service.getInstanceById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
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
