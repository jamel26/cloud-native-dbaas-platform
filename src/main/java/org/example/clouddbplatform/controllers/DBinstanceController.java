package org.example.clouddbplatform.controllers;

import org.example.clouddbplatform.dto.*;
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
        String email = requireEmail(authentication);
        User user = userService.findByEmail(email);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");
        dbInstance.setOwner(user);

        DBinstance provisioned = dbinstanceService.provision(dbInstance);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dbinstanceService.buildInstanceResponse(provisioned));
    }

    @GetMapping("/getAllInstances")
    public ResponseEntity<List<DBinstanceResponseDTO>> getAllInstances(Authentication authentication) {
        String email = requireEmail(authentication);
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
        DBinstance instance = requireOwnedInstance(id, authentication);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(instance));
    }

    @PutMapping("/{id}")
    public ResponseEntity<DBinstanceResponseDTO> updateInstance(@PathVariable Long id,
                                                                @RequestBody DBinstance updated,
                                                                Authentication authentication) {
        requireOwnedInstance(id, authentication);
        DBinstance saved = dbinstanceService.updateInstance(id, updated);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(saved));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteInstance(@PathVariable Long id, Authentication authentication) {
        requireOwnedInstance(id, authentication);
        dbinstanceService.deleteInstance(id);
        return ResponseEntity.noContent().build();
    }

    /* ==================== Start/Stop ==================== */

    @PutMapping("/stop/{id}")
    public ResponseEntity<DBinstanceResponseDTO> stopInstance(@PathVariable Long id,
                                                              Authentication authentication) {
        requireOwnedInstance(id, authentication);
        DBinstance stopped = dbinstanceService.scaleInstance(id, 0);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(stopped));
    }

    @PutMapping("/start/{id}")
    public ResponseEntity<DBinstanceResponseDTO> startInstance(@PathVariable Long id,
                                                               Authentication authentication) {
        requireOwnedInstance(id, authentication);
        // null → keep current or minimum 1 as defined in service
        DBinstance started = dbinstanceService.scaleInstance(id, null);
        return ResponseEntity.ok(dbinstanceService.buildInstanceResponse(started));
    }

    /* ==================== Backup policy ==================== */

    // PUT /{id}/backup-policy  (update enable/disable + cron/retain)
    @PutMapping("/{id}/backup-policy")
    public ResponseEntity<DBinstanceResponseDTO> updateBackupPolicy(@PathVariable Long id,
                                                                    @RequestBody BackupSettingsRequest req,
                                                                    Authentication authentication) {
        requireOwnedInstance(id, authentication);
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
        requireOwnedInstance(id, authentication);
        return ResponseEntity.ok(dbinstanceService.getBackupPolicy(id));
    }

    /* ==================== Backups list / create ==================== */

    // GET /{id}/backups
    @GetMapping("/{id}/backups")
    public ResponseEntity<List<BackupInfoDTO>> listBackups(@PathVariable Long id,
                                                           Authentication authentication) {
        requireOwnedInstance(id, authentication);
        return ResponseEntity.ok(dbinstanceService.listBackups(id));
    }

    // POST /{id}/backups   body: { "name": "optional-friendly-name" }
    @PostMapping("/{id}/backups")
    public ResponseEntity<BackupInfoDTO> createBackup(@PathVariable Long id,
                                                      @RequestBody(required = false) Map<String, Object> body,
                                                      Authentication authentication) {
        requireOwnedInstance(id, authentication);
        String name = extractString(body, "name");
        BackupInfoDTO created = dbinstanceService.createBackup(id, name);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /* ==================== Restore ==================== */

    @PostMapping("/{id}/restore")
    public ResponseEntity<DBinstanceResponseDTO> restoreFromBackup(@PathVariable Long id,
                                                                   @RequestBody RestoreRequest req,
                                                                   Authentication authentication) {
        requireOwnedInstance(id, authentication);
        if (req.getBackupUrl() == null || req.getBackupUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "backupUrl is required");
        }
        DBinstanceResponseDTO dto = dbinstanceService.restoreFromBackup(id, req.getBackupUrl());
        return ResponseEntity.ok(dto);
    }

    /* ==================== Helpers ==================== */

    private String requireEmail(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return authentication.getName();
    }

    private DBinstance requireOwnedInstance(Long id, Authentication authentication) {
        String email = requireEmail(authentication);
        return dbinstanceService.findUserInstanceById(id, email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Instance not found or not owned by user."));
    }

    private String extractString(Map<String, Object> body, String key) {
        if (body == null) return null;
        Object v = body.get(key);
        if (v == null) return null;
        return (v instanceof String) ? (String) v : String.valueOf(v);
    }
    /* ==================== Snapshots (list / create / restore / delete) ==================== */

    // GET /{id}/snapshots  — list volume snapshots (most-recent first)
    @GetMapping("/{id}/snapshots")
    public ResponseEntity<List<SnapshotInfoDTO>> listSnapshots(@PathVariable Long id,
                                                               Authentication authentication) {
        requireOwnedInstance(id, authentication);
        return ResponseEntity.ok(dbinstanceService.listSnapshots(id));
    }

    // POST /{id}/snapshots  — create a point-in-time snapshot (fast, local)
// optional body: { "name": "human-friendly-optional-name" }
    @PostMapping("/{id}/snapshots")
    public ResponseEntity<SnapshotInfoDTO> createSnapshot(@PathVariable Long id,
                                                          @RequestBody(required = false) Map<String, Object> body,
                                                          Authentication authentication) {
        requireOwnedInstance(id, authentication);
        String name = extractString(body, "name");
        SnapshotInfoDTO created = dbinstanceService.createSnapshot(id, name);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // POST /{id}/snapshots/{name}/restore  — revert volume to a given snapshot (fast restore)
    @PostMapping("/{id}/snapshots/{name}/restore")
    public ResponseEntity<DBinstanceResponseDTO> restoreSnapshot(@PathVariable Long id,
                                                                 @PathVariable("name") String snapshotName,
                                                                 Authentication authentication) {
        requireOwnedInstance(id, authentication);
        DBinstanceResponseDTO dto = dbinstanceService.restoreSnapshot(id, snapshotName);
        return ResponseEntity.ok(dto);
    }

    // DELETE /{id}/snapshots/{name}  — delete a snapshot by name
    @DeleteMapping("/{id}/snapshots/{name}")
    public ResponseEntity<Void> deleteSnapshot(@PathVariable Long id,
                                               @PathVariable("name") String snapshotName,
                                               Authentication authentication) {
        requireOwnedInstance(id, authentication);
        dbinstanceService.deleteSnapshot(id, snapshotName);
        return ResponseEntity.noContent().build();
    }

}
