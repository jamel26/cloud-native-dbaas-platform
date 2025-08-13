package org.example.clouddbplatform.controllers;

import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.services.DBinstanceService;
import org.example.clouddbplatform.services.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/dbinstances")
@CrossOrigin(origins = "*")
public class DBinstanceController {

    private final DBinstanceService dbinstanceService;
    private final UserService userService;

    public DBinstanceController(DBinstanceService dbinstanceService, UserService userService) {
        this.dbinstanceService = dbinstanceService;
        this.userService = userService;
    }

    @PostMapping("/provision")
    public ResponseEntity<DBinstanceResponseDTO> provision(@RequestBody DBinstance dbInstance,
                                                           Authentication authentication) throws Exception {
        String email = authentication.getName();
        User user = userService.findByEmail(email);
        dbInstance.setOwner(user);

        DBinstance provisioned = dbinstanceService.provision(dbInstance);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dbinstanceService.buildInstanceResponse(provisioned));
    }

    @GetMapping("/getAllInstances")
    public ResponseEntity<List<DBinstanceResponseDTO>> getAllInstances(Authentication authentication) {
        String email = authentication.getName();
        // Prefer repository query to avoid N+1
        List<DBinstanceResponseDTO> responses = dbinstanceService
                .getAllInstancesForOwner(email)
                .stream()
                .map(dbinstanceService::buildInstanceResponse)
                .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{id}")
    public ResponseEntity<DBinstanceResponseDTO> getInstanceById(@PathVariable Long id, Authentication authentication) {
        String email = authentication.getName();
        DBinstance instance = dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Instance not found or not owned by user."));
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(instance));
    }

    @PutMapping("/{id}")
    public ResponseEntity<DBinstanceResponseDTO> updateInstance(@PathVariable Long id,
                                                                @RequestBody DBinstance updated,
                                                                Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Instance not found or not owned by user."));

        DBinstance saved = dbinstanceService.updateInstance(id, updated);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(saved));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteInstance(@PathVariable Long id, Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Instance not found or not owned by user."));

        dbinstanceService.deleteInstance(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/stop/{id}")
    public ResponseEntity<DBinstanceResponseDTO> stopInstance(@PathVariable Long id, Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Instance not found or not owned by user."));

        DBinstance stopped = dbinstanceService.scaleInstance(id, 0);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(stopped));
    }

    @PutMapping("/start/{id}")
    public ResponseEntity<DBinstanceResponseDTO> startInstance(@PathVariable Long id, Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Instance not found or not owned by user."));

        DBinstance started = dbinstanceService.scaleInstance(id, null);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(started));
    }
}
