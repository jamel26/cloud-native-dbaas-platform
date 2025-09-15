package org.example.clouddbplatform.controllers;

import org.example.clouddbplatform.dto.BackupSettingsRequest;
import org.example.clouddbplatform.dto.BackupInfoDTO;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.dto.RestoreRequest;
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
import java.util.Map;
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

    /* ==================== Provisioning & CRUD ==================== */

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
        List<DBinstanceResponseDTO> responses = dbinstanceService
                .getAllInstancesForOwner(email)
                .stream()
                .map(dbinstanceService::buildInstanceResponse)
                .collect(Collectors.toList());
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{id}")
    public ResponseEntity<DBinstanceResponseDTO> getInstanceById(@PathVariable Long id,
                                                                 Authentication authentication) {
        String email = authentication.getName();
        DBinstance instance = dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(instance));
    }

    @PutMapping("/{id}")
    public ResponseEntity<DBinstanceResponseDTO> updateInstance(@PathVariable Long id,
                                                                @RequestBody DBinstance updated,
                                                                Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));

        DBinstance saved = dbinstanceService.updateInstance(id, updated);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(saved));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteInstance(@PathVariable Long id, Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));

        dbinstanceService.deleteInstance(id);
        return ResponseEntity.noContent().build();
    }

    /* ==================== Start/Stop ==================== */

    @PutMapping("/stop/{id}")
    public ResponseEntity<DBinstanceResponseDTO> stopInstance(@PathVariable Long id,
                                                              Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));

        DBinstance stopped = dbinstanceService.scaleInstance(id, 0);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(stopped));
    }

    @PutMapping("/start/{id}")
    public ResponseEntity<DBinstanceResponseDTO> startInstance(@PathVariable Long id,
                                                               Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));

        DBinstance started = dbinstanceService.scaleInstance(id, null);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(started));
    }

    /* ==================== Backup policy ==================== */

    // PUT /{id}/backup-policy  (update enable/disable + cron/retain)
    @PutMapping("/{id}/backup-policy")
    public ResponseEntity<DBinstanceResponseDTO> updateBackupPolicy(@PathVariable Long id,
                                                                    @RequestBody BackupSettingsRequest req,
                                                                    Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));

        DBinstance updated = dbinstanceService.updateBackupSettings(
                id,
                req.getEnabled(),
                req.getCron(),
                req.getRetain()
        );
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(updated));
    }

    // GET /{id}/backup-policy  (read effective settings)
    @GetMapping("/{id}/backup-policy")
    public ResponseEntity<BackupSettingsRequest> getBackupPolicy(@PathVariable Long id,
                                                                 Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));
        return ResponseEntity.ok(dbinstanceService.getBackupPolicy(id));
    }

    /* ==================== Backups list / create ==================== */

    // GET /{id}/backups
    @GetMapping("/{id}/backups")
    public ResponseEntity<List<BackupInfoDTO>> listBackups(@PathVariable Long id,
                                                           Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));
        return ResponseEntity.ok(dbinstanceService.listBackups(id));
    }

    // POST /{id}/backups   body: { "name": "optional-friendly-name" }
    @PostMapping("/{id}/backups")
    public ResponseEntity<BackupInfoDTO> createBackup(@PathVariable Long id,
                                                      @RequestBody(required = false) Map<String, Object> body,
                                                      Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));

        String name = null;
        if (body != null && body.get("name") != null) {
            Object v = body.get("name");
            name = (v instanceof String) ? (String) v : String.valueOf(v);
        }
        BackupInfoDTO created = dbinstanceService.createBackup(id, name);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /* ==================== Restore ==================== */

    @PostMapping("/{id}/restore")
    public ResponseEntity<DBinstanceResponseDTO> restoreFromBackup(@PathVariable Long id,
                                                                   @RequestBody RestoreRequest req,
                                                                   Authentication authentication) {
        String email = authentication.getName();
        dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));

        if (req.getBackupUrl() == null || req.getBackupUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "backupUrl is required");
        }

        DBinstanceResponseDTO dto = dbinstanceService.restoreFromBackup(id, req.getBackupUrl());
        return ResponseEntity.ok(dto);
    }
}
