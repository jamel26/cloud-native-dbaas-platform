package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.Repositories.DatabaseInstanceRepository;
import org.example.clouddbplatform.Repositories.TagRepository;
import org.example.clouddbplatform.dto.BackupInfoDTO;
import org.example.clouddbplatform.dto.BackupSettingsRequest;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.dto.SnapshotInfoDTO;
import org.example.clouddbplatform.entites.*;
import org.example.clouddbplatform.events.DBinstanceDeletedEvent;
import org.example.clouddbplatform.integrations.LonghornClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.Collections;
import java.util.List;
import java.util.Optional;


@Service
public class DBinstanceService implements IDBinstance {

    private static final Logger logger = LoggerFactory.getLogger(DBinstanceService.class);

    private static final Pattern IP_CIDR_PATTERN = Pattern.compile(
            "^(([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])\\.){3}"
                    + "([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])(/([0-9]|[1-2][0-9]|3[0-2]))?$"
    );

    private static final String TERRAFORM_DIR = "/app/terraform";
    private static final String INSTANCES_DIR  = TERRAFORM_DIR + "/instances";

    // Accept either KUBECONFIG_PATH or KUBECONFIG from env, else default path
    private static final String KUBECONFIG_PATH =
            Optional.ofNullable(System.getenv("KUBECONFIG_PATH"))
                    .or(() -> Optional.ofNullable(System.getenv("KUBECONFIG")))
                    .orElse("/app/kubeconfig/config");

    @Value("${phpmyadmin.base-url}")
    private String phpMyAdminBaseUrl;

    // Default backup schedule/retention (used when enabling backups or if per-DB setting not persisted)
    @Value("${app.backup.cron:0 2 * * 0}")
    private String defaultBackupCron;

    @Value("${app.backup.retain:7}")
    private Integer defaultBackupRetain;

    private final DatabaseInstanceRepository repository;
    private final ObjectMapper objectMapper;
    private final TagRepository tagRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final UserService userService;
    private final LonghornClient longhorn;

    public DBinstanceService(DatabaseInstanceRepository repository,
                             ObjectMapper objectMapper,
                             TagRepository tagRepository,
                             ApplicationEventPublisher eventPublisher,
                             UserService userService,
                             LonghornClient longhorn) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.tagRepository = tagRepository;
        this.eventPublisher = eventPublisher;
        this.userService = userService;
        this.longhorn = longhorn;
    }

    /* =========================== Public API =========================== */

    @Override
    public DBinstance provision(DBinstance dbInstance) throws IOException {
        validateInput(dbInstance, true);
        dbInstance.setStatus(DatabaseStatus.PENDING);
        dbInstance.setCreatedAt(LocalDateTime.now());

        if (dbInstance.getTags() != null && !dbInstance.getTags().isEmpty()) {
            dbInstance.setTags(resolveAndPersistTags(dbInstance.getTags()));
        }
        if (dbInstance.getOwner() == null) {
            throw new IllegalArgumentException("Database instance must have an owner.");
        }

        String ns = extractNamespaceTag(dbInstance).orElse("default");
        dbInstance.setNamespace(ns);

        logger.info("Provisioning DBinstance: name={}, type={}, replicas={}, ns={}, firewallIps={}, backupEnabled={}, cron={}, retain={}",
                dbInstance.getName(), dbInstance.getType(), dbInstance.getReplicaCount(), ns,
                dbInstance.getFirewallIps() != null ? dbInstance.getFirewallIps() : "none",
                dbInstance.isBackupEnabled(), defaultBackupCron, defaultBackupRetain
        );

        DBinstance saved = repository.save(dbInstance);

        try {
            ensureNamespaceExists(ns);

            String instanceDir = instanceDirFor(saved.getName());
            provisionDatabaseWithTerraform(instanceDir, saved);

            // Try to capture Longhorn PV name (used by backup/snapshot APIs)
            try {
                String pvName = resolveBoundPVName(ns, saved.getName() + "-pvc");
                if (pvName != null && !pvName.isBlank()) {
                    saved.setLonghornVolume(pvName);
                    repository.save(saved);
                    logger.info("Captured Longhorn volume (PV) for {}: {}", saved.getName(), pvName);
                } else {
                    logger.warn("PV name for PVC {}/{} not found right after provisioning.", ns, saved.getName() + "-pvc");
                }
            } catch (Exception e) {
                logger.warn("Could not capture Longhorn PV name for {}: {}", saved.getName(), e.getMessage());
            }

            // --- Read Terraform outputs (prefer internal DNS for connectionString) ---
            String outputJson = runTerraformCommandWithOutput(
                    new String[]{"terraform", "output", "-json"},
                    new File(instanceDir),
                    "Terraform output"
            );
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> outputs = objectMapper.readValue(outputJson, Map.class);

            String externalEndpoint = null;
            String internalDnsEndpoint = null;

            if (outputs != null) {
                if (outputs.get("external_endpoint") != null) {
                    Object v = outputs.get("external_endpoint").get("value");
                    if (v != null) externalEndpoint = String.valueOf(v);
                }
                if (outputs.get("database_dns_endpoint") != null) {
                    Object v = outputs.get("database_dns_endpoint").get("value");
                    if (v != null) internalDnsEndpoint = String.valueOf(v);
                }
            }
            if (externalEndpoint == null) {
                externalEndpoint = resolveNodePort(saved);
            }

            saved.setExternalEndpoint(externalEndpoint);
            // Store internal DNS endpoint into connectionString if available, fallback to external
            saved.setConnectionString(
                    internalDnsEndpoint != null ? internalDnsEndpoint : buildCliConnectionString(saved, externalEndpoint)
            );

            if (saved.getType() == DatabaseType.MYSQL && externalEndpoint != null) {
                String phpMyAdminUrl = phpMyAdminBaseUrl +
                        "?db=" + saved.getName() +
                        "&pma_username=" + saved.getDbUsername();
                saved.setPhpMyAdminUrl(phpMyAdminUrl);
            }

            saved.setStatus(DatabaseStatus.ACTIVE);
            return repository.save(saved);
        } catch (Exception e) {
            logger.error("Provisioning failed for {}: {}", saved.getName(), e.getMessage(), e);
            saved.setStatus(DatabaseStatus.FAILED); // keep row (no hard delete)
            repository.save(saved);
            throw new RuntimeException("Failed to provision database instance: " + e.getMessage(), e);
        }
    }

    public List<DBinstance> getAllInstances() {
        return repository.findAll().stream()
                .filter(i -> i.getDeletedAt() == null)
                .collect(Collectors.toList());
    }

    public List<DBinstance> getAllInstancesForOwner(String email) {
        return repository.findByOwnerEmailAndDeletedAtIsNull(email);
    }

    @Override
    public Optional<DBinstance> getInstanceById(Long id) {
        return repository.findById(id);
    }

    @Override
    @Transactional
    public DBinstance updateInstance(Long id, DBinstance inbound) {
        DBinstance saved = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));

        String instanceDir = instanceDirFor(saved.getName());
        if (!Files.exists(Paths.get(instanceDir))) {
            throw new RuntimeException("Terraform state directory not found for instance: " + saved.getName());
        }

        if (inbound.getName() != null && !inbound.getName().isEmpty()
                && !inbound.getName().equals(saved.getName())) {
            throw new IllegalArgumentException("Changing database name is not supported due to Terraform state dependency");
        }

        applyUpdates(saved, inbound);

        String ns = Optional.ofNullable(saved.getNamespace())
                .filter(s -> !s.isBlank())
                .orElseGet(() -> extractNamespaceTag(saved).orElse("default"));
        saved.setNamespace(ns);

        validateInput(saved, false);

        saved.setStatus(DatabaseStatus.PENDING);
        DBinstance persisted = repository.save(saved);

        ensureNamespaceExists(ns);
        applyTerraformVars(instanceDir, buildVars(persisted));

        persisted.setStatus(DatabaseStatus.ACTIVE);
        return repository.save(persisted);
    }

    @Override
    @Transactional
    public void deleteInstance(Long id) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));

        eventPublisher.publishEvent(new DBinstanceDeletedEvent(this, db.getIdDBinstance().longValue()));
        db.setStatus(DatabaseStatus.DELETED);
        db.setDeletedAt(LocalDateTime.now());
        repository.save(db); // soft delete

        String instanceDir = instanceDirFor(db.getName());
        try {
            destroyTerraform(instanceDir, buildVars(db));
            logger.info("Terraform resources destroyed for instance: {}", db.getName());
        } catch (Exception e) {
            logger.error("Failed to destroy Terraform resources for {}: {}", db.getName(), e.getMessage(), e);
        }
    }

    public DBinstanceResponseDTO buildInstanceResponse(DBinstance dbInstance) {
        String externalEndpoint = null;
        String internalDnsEndpoint = null;

        String instanceDir = instanceDirFor(dbInstance.getName());
        File tfState = new File(instanceDir + "/terraform.tfstate");
        if (tfState.exists()) {
            try {
                String stateJson = Files.readString(tfState.toPath());
                @SuppressWarnings("unchecked")
                Map<String, Object> state = objectMapper.readValue(stateJson, Map.class);
                @SuppressWarnings("unchecked")
                Map<String, Object> outputs = (Map<String, Object>) state.get("outputs");
                if (outputs != null) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> endpointOutput = (Map<String, Object>) outputs.get("external_endpoint");
                    if (endpointOutput != null) {
                        externalEndpoint = (String) endpointOutput.get("value");
                    }
                    @SuppressWarnings("unchecked")
                    Map<String, Object> dnsOutput = (Map<String, Object>) outputs.get("database_dns_endpoint");
                    if (dnsOutput != null) {
                        internalDnsEndpoint = (String) dnsOutput.get("value");
                    }
                }
            } catch (Exception e) {
                logger.error("Failed to read Terraform output for {}: {}", dbInstance.getName(), e.getMessage(), e);
            }
        }

        // Keep DB row’s connectionString up-to-date if we discovered an internal endpoint
        if (internalDnsEndpoint != null && (dbInstance.getConnectionString() == null
                || !internalDnsEndpoint.equals(dbInstance.getConnectionString()))) {
            dbInstance.setConnectionString(internalDnsEndpoint);
            repository.save(dbInstance);
        }

        return new DBinstanceResponseDTO(dbInstance, externalEndpoint);
    }

    public DBinstance scaleInstance(Long id, Integer targetReplicaCount) {
        return repository.findById(id).map(db -> {
            String instanceDir = instanceDirFor(db.getName());
            if (!Files.exists(Paths.get(instanceDir))) {
                throw new RuntimeException("Terraform state directory not found for instance: " + db.getName());
            }

            int newReplicaCount = (targetReplicaCount != null)
                    ? targetReplicaCount
                    : Math.max(1, Optional.ofNullable(db.getReplicaCount()).orElse(1));

            db.setReplicaCount(newReplicaCount);
            db.setStatus(newReplicaCount == 0 ? DatabaseStatus.STOPPED : DatabaseStatus.ACTIVE);
            DBinstance saved = repository.save(db);

            String ns = Optional.ofNullable(saved.getNamespace())
                    .filter(s -> !s.isBlank())
                    .orElseGet(() -> extractNamespaceTag(saved).orElse("default"));
            ensureNamespaceExists(ns);

            applyTerraformVars(instanceDir, buildVars(saved));
            return repository.save(saved);
        }).orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
    }

    public Optional<DBinstance> findUserInstanceById(Long id, String email) {
        return repository.findByIdDBinstanceAndOwnerEmail(id, email);
    }

    /* ------------------ Backups / Policy (Angular endpoints) ------------------ */

    /** GET /{id}/backup-policy */
    public BackupSettingsRequest getBackupPolicy(Long id) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
        BackupSettingsRequest r = new BackupSettingsRequest();
        r.setEnabled(db.isBackupEnabled());
        // If per-DB cron/retain aren’t persisted, return effective defaults so UI renders something sensible
        r.setCron(defaultBackupCron);
        r.setRetain(defaultBackupRetain);
        return r;
    }

    /** PUT /{id}/backup-policy */
    @Transactional
    public DBinstance updateBackupSettings(Long id, Boolean enabled, String cron, Integer retain) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));

        if (enabled != null) db.setBackupEnabled(enabled);
        String effectiveCron  = (cron != null && !cron.isBlank()) ? cron : defaultBackupCron;
        int effectiveKeep     = (retain != null && retain > 0) ? retain : Optional.ofNullable(defaultBackupRetain).orElse(7);

        String instanceDir = instanceDirFor(db.getName());
        if (!Files.exists(Paths.get(instanceDir))) {
            throw new RuntimeException("Terraform state directory not found for instance: " + db.getName());
        }

        db.setStatus(DatabaseStatus.PENDING);
        DBinstance saved = repository.save(db);

        Map<String, String> vars = buildVars(saved);
        // Force provided policy (cron MUST be quoted)
        vars.put("backup_cron",   tfQuote(effectiveCron));
        vars.put("backup_retain", String.valueOf(effectiveKeep));

        applyTerraformVars(instanceDir, vars);

        saved.setStatus(DatabaseStatus.ACTIVE);
        return repository.save(saved);
    }

    /** GET /{id}/backups */
    public List<BackupInfoDTO> listBackups(Long id) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
        String volume = ensureLonghornVolume(db);

        // Make a mutable copy to avoid UnsupportedOperationException when LonghornClient returns List.of()
        List<BackupInfoDTO> items = new ArrayList<>(Optional.ofNullable(longhorn.listBackups(volume)).orElse(Collections.emptyList()));

        if (items.size() > 1) {
            items.sort(
                    Comparator.<BackupInfoDTO, LocalDateTime>comparing(
                            (BackupInfoDTO x) -> safeDate(x.getCreatedAt()),
                            Comparator.nullsLast(Comparator.naturalOrder())
                    ).reversed()
            );
        }
        return items;
    }

    /** POST /{id}/backups (create on-demand backup to backup store) */
    @Transactional
    public BackupInfoDTO createBackup(Long id, String optionalName) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
        String volume = ensureLonghornVolume(db);

        db.setStatus(DatabaseStatus.PENDING);
        repository.save(db);

        String snapshot = longhorn.createBackup(volume, optionalName);

// brief poll for a fresh Completed row that references this snapshot
        List<BackupInfoDTO> finalList = Collections.emptyList();
        long until = System.currentTimeMillis() + 5000; // up to 5s
        do {
            finalList = Optional.ofNullable(longhorn.listBackups(volume)).orElse(Collections.emptyList());
            boolean has = finalList.stream().anyMatch(b ->
                    snapshot.equalsIgnoreCase(b.getSnapshotName()) &&
                            b.getUrl() != null && !b.getUrl().isBlank());
            if (has) break;
            try { Thread.sleep(500); } catch (InterruptedException ignored) {}
        } while (System.currentTimeMillis() < until);

        db.setStatus(DatabaseStatus.ACTIVE);
        repository.save(db);

// Prefer the row we just created, else return minimal info
        return finalList.stream()
                .filter(b -> snapshot.equalsIgnoreCase(b.getSnapshotName()))
                .findFirst()
                .orElseGet(() -> {
                    BackupInfoDTO dto = new BackupInfoDTO();
                    dto.setName(optionalName);
                    dto.setSnapshotName(snapshot);
                    dto.setUrl(null);
                    dto.setCreatedAt(null);
                    return dto;
                });

    }

    /** POST /{id}/restore (restore from backup URL; DR) */
    @Transactional
    public DBinstanceResponseDTO restoreFromBackup(Long id, String backupUrl) {
        if (backupUrl == null || backupUrl.isBlank()) {
            throw new IllegalArgumentException("backupUrl is required");
        }

        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));

        String instanceDir = instanceDirFor(db.getName());
        if (!Files.exists(Paths.get(instanceDir))) {
            throw new RuntimeException("Terraform state directory not found for instance: " + db.getName());
        }

        String ns = Optional.ofNullable(db.getNamespace())
                .filter(s -> !s.isBlank())
                .orElseGet(() -> extractNamespaceTag(db).orElse("default"));
        ensureNamespaceExists(ns);

        db.setStatus(DatabaseStatus.PENDING);
        repository.save(db);

        stopWorkload(db);
        try {
            // Only pass this var for the restore apply; buildVars() never includes it
            Map<String, String> vars = buildVars(db);
            vars.put("restore_from_backup_url", tfQuote(backupUrl));

            logger.info("Restoring instance '{}' from backup URL: {}", db.getName(), backupUrl);
            applyTerraformVars(instanceDir, vars);

            // Re-resolve outputs (external + internal DNS) after restore
            try {
                String outputJson = runTerraformCommandWithOutput(
                        new String[]{"terraform", "output", "-json"},
                        new File(instanceDir),
                        "Terraform output (post-restore)"
                );
                @SuppressWarnings("unchecked")
                Map<String, Map<String, Object>> outputs = objectMapper.readValue(outputJson, Map.class);
                String externalEndpoint = null;
                String internalDnsEndpoint = null;
                if (outputs != null) {
                    if (outputs.get("external_endpoint") != null) {
                        Object v = outputs.get("external_endpoint").get("value");
                        if (v != null) externalEndpoint = String.valueOf(v);
                    }
                    if (outputs.get("database_dns_endpoint") != null) {
                        Object v = outputs.get("database_dns_endpoint").get("value");
                        if (v != null) internalDnsEndpoint = String.valueOf(v);
                    }
                }
                if (externalEndpoint == null) externalEndpoint = resolveNodePort(db);
                db.setExternalEndpoint(externalEndpoint);
                db.setConnectionString(
                        internalDnsEndpoint != null ? internalDnsEndpoint : buildCliConnectionString(db, externalEndpoint)
                );
            } catch (Exception e) {
                logger.warn("Failed to read outputs after restore for {}: {}", db.getName(), e.getMessage());
            }
        } finally {
            startWorkload(db);
        }

        db.setStatus(DatabaseStatus.ACTIVE);
        repository.save(db);
        return new DBinstanceResponseDTO(db, db.getExternalEndpoint());
    }

    /* ------------------ Snapshots (local, fast restore) ------------------ */

    /** GET /{id}/snapshots */
    public List<SnapshotInfoDTO> listSnapshots(Long id) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
        String volume = ensureLonghornVolume(db);

        // Make a mutable copy for safe sorting
        List<SnapshotInfoDTO> snaps = new ArrayList<>(Optional.ofNullable(longhorn.listSnapshots(volume)).orElse(Collections.emptyList()));
        if (snaps.size() > 1) {
            snaps.sort(
                    Comparator.<SnapshotInfoDTO, ZonedDateTime>comparing(
                            (SnapshotInfoDTO s) -> safeDateZoned(s.getCreatedAt()),
                            Comparator.nullsLast(Comparator.naturalOrder())
                    ).reversed()
            );
        }
        return snaps;
    }

    /** POST /{id}/snapshots */
    @Transactional
    public SnapshotInfoDTO createSnapshot(Long id, String optionalName) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
        String volume = ensureLonghornVolume(db);

        String snap = longhorn.createSnapshot(volume, optionalName);
        String nowIso = ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return new SnapshotInfoDTO(snap, nowIso, null, null);
    }

    /** POST /{id}/snapshots/{name}/restore */
    @Transactional
    public DBinstanceResponseDTO restoreSnapshot(Long id, String snapshotName) {
        if (snapshotName == null || snapshotName.isBlank())
            throw new IllegalArgumentException("snapshotName is required");

        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));

        // 1) figure out Longhorn volume (PV)
        String volume = ensureLonghornVolume(db);

        String ns = Optional.ofNullable(db.getNamespace()).filter(s -> !s.isBlank())
                .orElseGet(() -> extractNamespaceTag(db).orElse("default"));
        String appLabel = "app=" + db.getName();

        db.setStatus(DatabaseStatus.PENDING);
        repository.save(db);

        // 2) stop workload & ensure pods are gone
        stopWorkload(db);                                      // scale statefulset to 0
        waitForNoPods(ns, appLabel, 60_000);                   // wait up to 60s

        // 3) DETACH volume in Longhorn, then wait for 'detached'
        longhorn.detach(volume);
        boolean detached = longhorn.waitUntilDetached(volume, 120_000); // up to 2 minutes
        if (!detached) {
            startWorkload(db); // best effort rollback
            db.setStatus(DatabaseStatus.FAILED);
            repository.save(db);
            throw new RuntimeException("Longhorn volume did not detach; aborting snapshot revert.");
        }

        try {
            // 4) revert to snapshot (frontend disabled now)
            longhorn.revertToSnapshot(volume, snapshotName);
        } finally {
            // 5) restart workload
            startWorkload(db);
        }

        db.setStatus(DatabaseStatus.ACTIVE);
        repository.save(db);
        return new DBinstanceResponseDTO(db, db.getExternalEndpoint());
    }

    // add this small helper (wait for pods to terminate)
    private void waitForNoPods(String ns, String label, long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(5_000, timeoutMs);
        while (System.currentTimeMillis() < deadline) {
            try {
                ProcessBuilder pb = new ProcessBuilder(
                        "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "-n", ns,
                        "get", "pods", "-l", label, "-o", "name"
                ).redirectErrorStream(true);
                Process p = pb.start();
                String out;
                try (Scanner sc = new Scanner(p.getInputStream())) {
                    out = sc.useDelimiter("\\A").hasNext() ? sc.next() : "";
                }
                p.waitFor();
                if (out == null || out.isBlank()) return;
                Thread.sleep(1500);
            } catch (Exception ignore) {}
        }
        logger.warn("Timeout waiting for pods with {} in ns={} to terminate", label, ns);
    }


    /** DELETE /{id}/snapshots/{name} */
    @Transactional
    public void deleteSnapshot(Long id, String snapshotName) {
        if (snapshotName == null || snapshotName.isBlank())
            throw new IllegalArgumentException("snapshotName is required");

        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
        String volume = ensureLonghornVolume(db);

        longhorn.deleteSnapshot(volume, snapshotName);
    }

    /* =========================== Internal helpers =========================== */

    private static String tfQuote(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private String instanceDirFor(String name) {
        return INSTANCES_DIR + "/" + safeName(name);
    }

    private String safeName(String name) {
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void validateInput(DBinstance db, boolean creating) {
        if (db.getName() == null || db.getName().isBlank())
            throw new IllegalArgumentException("Database name is required");
        if (db.getType() == null)
            throw new IllegalArgumentException("Database type is required");
        if (db.getDbUsername() == null || db.getDbUsername().isBlank())
            throw new IllegalArgumentException("Database username is required");
        if (db.getDbPassword() == null || db.getDbPassword().isBlank())
            throw new IllegalArgumentException("Database password is required");

        Integer replicas = Optional.ofNullable(db.getReplicaCount()).orElse(1);
        if (creating) {
            if (replicas < 1) throw new IllegalArgumentException("Replica count must be at least 1");
        } else if (replicas < 0) {
            throw new IllegalArgumentException("Replica count cannot be negative");
        }

        Integer storage = Optional.ofNullable(db.getStorageSize()).orElse(10);
        if (storage < 1) throw new IllegalArgumentException("Storage size must be at least 1 GB");

        if (creating && repository.findByName(db.getName()).isPresent())
            throw new IllegalArgumentException("Database name already exists: " + db.getName());

        if (db.getFirewallIps() != null) {
            for (String cidr : db.getFirewallIps()) {
                if (cidr == null || cidr.trim().isEmpty()
                        || !IP_CIDR_PATTERN.matcher(cidr.trim()).matches()) {
                    throw new IllegalArgumentException("Invalid CIDR format in firewallIps: '" + cidr + "'");
                }
            }
        }

        validateMaxConnections(db.getMaxConnections());
    }

    private Map<String, String> buildVars(DBinstance db) {
        Map<String, String> vars = new LinkedHashMap<>();

        // Strings (quoted)
        vars.put("db_name", tfQuote(db.getName()));
        vars.put("db_type", tfQuote(db.getType().toString().toLowerCase()));
        vars.put("db_username", tfQuote(db.getDbUsername()));
        vars.put("db_password", tfQuote(db.getDbPassword()));
        vars.put("storage_class", tfQuote("longhorn"));

        String namespace = Optional.ofNullable(db.getNamespace()).filter(s -> !s.isBlank())
                .orElseGet(() -> extractNamespaceTag(db).orElse("default"));
        vars.put("namespace", tfQuote(namespace));

        String zone = Optional.ofNullable(db.getAvailabilityZone()).map(Enum::name)
                .orElse("DC1").toLowerCase();
        vars.put("node_selector_key", tfQuote("topology.kubernetes.io/zone"));
        vars.put("node_selector_value", tfQuote(zone));

        // Numbers / bools (unquoted)
        int storageGi = Optional.ofNullable(db.getStorageSize()).orElse(10);
        int replicas  = Optional.ofNullable(db.getReplicaCount()).orElse(1);
        int maxConn   = Optional.ofNullable(db.getMaxConnections()).orElse(100);

        vars.put("storage_size", String.valueOf(Math.max(1, storageGi)));
        vars.put("replica_count", String.valueOf(Math.max(0, replicas)));
        vars.put("db_max_connections", String.valueOf(Math.max(10, Math.min(1000, maxConn))));
        vars.put("expose_external", "true");

        // Backup controls (cron must be quoted)
        boolean enabled = db.isBackupEnabled();
        vars.put("backup_enabled", String.valueOf(enabled));
        vars.put("backup_cron",   tfQuote(enabled ? defaultBackupCron : "0 2 * * 0"));
        vars.put("backup_retain", String.valueOf(enabled ? defaultBackupRetain : 7));

        // Firewall list as HCL literal list
        if (db.getFirewallIps() != null && !db.getFirewallIps().isEmpty()) {
            String list = db.getFirewallIps().stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(ip -> !ip.isEmpty())
                    .map(ip -> "\"" + ip + "\"")
                    .collect(Collectors.joining(", ", "[", "]"));
            vars.put("firewall_ip", list);
        } else {
            vars.put("firewall_ip", "[]");
        }

        // IMPORTANT: do NOT set restore_from_backup_url here.
        // It’s only injected during an actual restore in restoreFromBackup(...).

        return vars;
    }

    private void provisionDatabaseWithTerraform(String instanceDir, DBinstance db)
            throws IOException {
        Path instPath = Paths.get(instanceDir);
        Files.createDirectories(Paths.get(INSTANCES_DIR));
        if (Files.exists(instPath)) deleteDirectory(new File(instanceDir));
        Files.createDirectories(instPath);

        for (String f : List.of("main.tf", "variables.tf", "outputs.tf")) {
            Path src  = Paths.get(TERRAFORM_DIR, f);
            Path dest = instPath.resolve(f);
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
        }

        runTerraformCommand(
                new String[]{"terraform", "init", "-backend=false"},
                new File(instanceDir),
                "Terraform init"
        );
        applyTerraformVars(instanceDir, buildVars(db));
    }

    private void applyTerraformVars(String instanceDir, Map<String, String> vars) {
        List<String> cmd = new ArrayList<>();
        cmd.add("terraform");
        cmd.add("apply");
        cmd.add("-auto-approve");
        cmd.add("-input=false");
        vars.forEach((k, v) -> { cmd.add("-var"); cmd.add(k + "=" + v); });
        runTerraformCommand(cmd.toArray(new String[0]), new File(instanceDir), "Terraform apply");
    }

    private void destroyTerraform(String instanceDir, Map<String, String> vars) {
        List<String> cmd = new ArrayList<>();
        cmd.add("terraform");
        cmd.add("destroy");
        cmd.add("-auto-approve");
        cmd.add("-input=false");
        vars.forEach((k, v) -> { cmd.add("-var"); cmd.add(k + "=" + v); });
        runTerraformCommand(cmd.toArray(new String[0]), new File(instanceDir), "Terraform destroy");
        deleteDirectory(new File(instanceDir));
    }

    private void runTerraformCommand(String[] command, File dir, String description) {
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(dir);
            pb.environment().put("KUBECONFIG", KUBECONFIG_PATH);
            pb.redirectErrorStream(true);
            Process p = pb.start();

            StringBuilder output = new StringBuilder();
            try (Scanner sc = new Scanner(p.getInputStream())) {
                while (sc.hasNextLine()) {
                    String line = scrub(sc.nextLine());
                    output.append(line).append("\n");
                    logger.info("{}: {}", description, line);
                }
            }
            int exitCode = p.waitFor();
            if (exitCode != 0) {
                throw new RuntimeException(description + " failed with exit code " + exitCode + "\nOutput:\n" + output);
            }
        } catch (Exception e) {
            throw new RuntimeException(description + " failed: " + e.getMessage(), e);
        }
    }

    private String runTerraformCommandWithOutput(String[] command, File directory, String description)
            throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(directory);
        pb.environment().put("KUBECONFIG", KUBECONFIG_PATH);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        StringBuilder output = new StringBuilder();
        try (Scanner scanner = new Scanner(process.getInputStream())) {
            while (scanner.hasNextLine()) {
                String line = scrub(scanner.nextLine());
                output.append(line).append("\n");
                logger.info("{} output: {}", description, line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new RuntimeException(description + " failed with exit code " + exitCode + "\nOutput:\n" + output);
        }
        return output.toString();
    }

    private String scrub(String line) {
        return line.replaceAll("(?i)(db_password|password)\\s*=\\s*\"?[^\"]+\"?", "$1=\"***\"");
    }

    private void deleteDirectory(File directory) {
        if (directory.isDirectory()) {
            File[] files = directory.listFiles();
            if (files != null) for (File f : files) deleteDirectory(f);
        }
        if (!directory.delete()) {
            logger.warn("Failed to delete directory: {}", directory.getAbsolutePath());
        }
    }

    private String resolveNodePort(DBinstance dbInstance) {
        try {
            ProcessBuilder pbNode = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "get", "nodes",
                    "-o", "jsonpath={.items[0].status.addresses[?(@.type==\"InternalIP\")].address}"
            );
            pbNode.redirectErrorStream(true);
            Process nodeProcess = pbNode.start();
            StringBuilder nodeOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(nodeProcess.getInputStream())) {
                while (scanner.hasNextLine()) nodeOutput.append(scanner.nextLine());
            }
            if (nodeProcess.waitFor() != 0) throw new RuntimeException("Failed to get node IP address");
            String nodeIp = nodeOutput.toString().trim();

            String namespace = Optional.ofNullable(dbInstance.getNamespace())
                    .filter(s -> !s.isBlank())
                    .orElseGet(() -> extractNamespaceTag(dbInstance).orElse("default"));

            String serviceName = dbInstance.getName();

            ProcessBuilder pbPort = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "-n", namespace,
                    "get", "svc", serviceName,
                    "-o", "jsonpath={.spec.ports[0].nodePort}"
            );
            pbPort.redirectErrorStream(true);
            Process portProcess = pbPort.start();
            StringBuilder portOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(portProcess.getInputStream())) {
                while (scanner.hasNextLine()) portOutput.append(scanner.nextLine());
            }
            if (portProcess.waitFor() != 0) throw new RuntimeException("Failed to get service nodePort");
            String nodePort = portOutput.toString().trim();

            return nodeIp + ":" + nodePort;
        } catch (Exception e) {
            logger.warn("Failed to dynamically resolve nodePort: {}", e.getMessage());
            return "localhost:30306";
        }
    }

    /** Keeps CLI connection string as a fallback when internal DNS output isn’t available. */
    private String buildCliConnectionString(DBinstance dbInstance, String externalEndpoint) {
        String[] parts = externalEndpoint != null ? externalEndpoint.split(":") : new String[]{"localhost","3306"};
        String host = parts[0];
        String port = (parts.length > 1)
                ? parts[1]
                : (dbInstance.getType() == DatabaseType.POSTGRESQL ? "5432" : "3306");

        if (dbInstance.getType() == DatabaseType.POSTGRESQL) {
            return String.format("psql -h %s -p %s -U %s -d %s", host, port, dbInstance.getDbUsername(), dbInstance.getName());
        } else {
            return String.format("mysql -h %s -P %s -u %s -p -D %s", host, port, dbInstance.getDbUsername(), dbInstance.getName());
        }
    }

    private void applyUpdates(DBinstance db, DBinstance updated) {
        if (updated.getType() != null) db.setType(updated.getType());
        if (updated.getDbUsername() != null && !updated.getDbUsername().isBlank()) db.setDbUsername(updated.getDbUsername());
        if (updated.getDbPassword() != null && !updated.getDbPassword().isBlank()) db.setDbPassword(updated.getDbPassword());
        db.setBackupEnabled(updated.isBackupEnabled());
        if (updated.getFirewallIps() != null) db.setFirewallIps(updated.getFirewallIps());
        if (updated.getMaxConnections() != null) db.setMaxConnections(updated.getMaxConnections());
        if (updated.getTags() != null) db.setTags(resolveAndPersistTags(updated.getTags()));
        if (updated.getAvailabilityZone() != null) db.setAvailabilityZone(updated.getAvailabilityZone());
    }

    private Optional<String> extractNamespaceTag(DBinstance dbInstance) {
        if (dbInstance.getTags() == null || dbInstance.getTags().isEmpty()) return Optional.empty();
        return dbInstance.getTags().stream()
                .filter(tag -> "namespace".equalsIgnoreCase(tag.getKey()))
                .map(Tag::getValue)
                .filter(v -> v != null && !v.isBlank())
                .map(v -> v.toLowerCase(Locale.ROOT).replaceAll("_", "-"))
                .findFirst();
    }

    private List<Tag> resolveAndPersistTags(List<Tag> tags) {
        List<Tag> resolved = new ArrayList<>();
        for (Tag tag : tags) {
            Tag existing = tagRepository.findByKeyAndValue(tag.getKey(), tag.getValue())
                    .orElseGet(() -> tagRepository.save(new Tag(null, tag.getKey(), tag.getValue(), new ArrayList<>())));
            resolved.add(existing);
        }
        return resolved;
    }

    private void validateMaxConnections(Integer maxConnections) {
        if (maxConnections == null) return;
        if (maxConnections < 10) {
            throw new IllegalArgumentException("Max connections must be at least 10.");
        }
        if (maxConnections > 1000) {
            throw new IllegalArgumentException("Max connections cannot exceed 1000.");
        }
    }

    /** Ensure a namespace exists once (idempotent). Skips when 'default'. */
    private void ensureNamespaceExists(String namespace) {
        if (namespace == null || namespace.isBlank() || "default".equals(namespace)) return;

        try {
            ProcessBuilder check = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "get", "ns", namespace
            ).redirectErrorStream(true);
            Process c = check.start();
            int code = c.waitFor();
            if (code == 0) {
                logger.info("Namespace '{}' already exists.", namespace);
                return;
            }

            logger.info("Creating namespace '{}' ...", namespace);
            ProcessBuilder create = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "create", "ns", namespace
            ).redirectErrorStream(true);
            Process p = create.start();
            int createCode = p.waitFor();
            if (createCode != 0) {
                throw new RuntimeException("Failed to create namespace '" + namespace + "'. Exit code: " + createCode);
            }
            logger.info("Namespace '{}' created.", namespace);
        } catch (Exception e) {
            throw new RuntimeException("Namespace ensure failed for '" + namespace + "': " + e.getMessage(), e);
        }
    }

    /** Resolve PV name bound to a PVC (needed for Longhorn volume name). */
    private String resolveBoundPVName(String namespace, String pvcName) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "-n", namespace,
                    "get", "pvc", pvcName, "-o", "jsonpath={.spec.volumeName}"
            ).redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder out = new StringBuilder();
            try (Scanner sc = new Scanner(p.getInputStream())) {
                while (sc.hasNextLine()) out.append(sc.nextLine());
            }
            if (p.waitFor() != 0) return null;
            return out.toString().trim();
        } catch (Exception e) {
            logger.warn("Failed to resolve PV for PVC {}/{}: {}", namespace, pvcName, e.getMessage());
            return null;
        }
    }

    /** Ensure we know the Longhorn volume name (PV) for this instance; capture if missing. */
    private String ensureLonghornVolume(DBinstance db) {
        String vol = db.getLonghornVolume();
        if (vol != null && !vol.isBlank()) return vol;

        String ns = Optional.ofNullable(db.getNamespace()).filter(s -> !s.isBlank())
                .orElseGet(() -> extractNamespaceTag(db).orElse("default"));
        String pv = resolveBoundPVName(ns, db.getName() + "-pvc");
        if (pv == null || pv.isBlank()) {
            throw new RuntimeException("Cannot determine Longhorn volume (PV) for instance " + db.getName());
        }
        db.setLonghornVolume(pv);
        repository.save(db);
        return pv;
    }

    private LocalDateTime safeDate(String iso) {
        try {
            return iso != null ? LocalDateTime.parse(iso) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private ZonedDateTime safeDateZoned(String iso) {
        try {
            return iso != null ? ZonedDateTime.parse(iso) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /* --------- Quiesce helpers for safe restore (snapshot/backup) --------- */
    private void stopWorkload(DBinstance db) {
        String ns = Optional.ofNullable(db.getNamespace()).orElse("default");
        String name = db.getName();
        WorkloadKind kind = detectWorkloadKind(ns, name);
        scaleWorkload(kind, ns, name, 0);
        runKubectl("wait", "--for=delete", "pod", "-l", "app=" + name, "-n", ns, "--timeout=60s");
    }

    private void startWorkload(DBinstance db) {
        String ns = Optional.ofNullable(db.getNamespace()).orElse("default");
        String name = db.getName();
        int replicas = Math.max(1, Optional.ofNullable(db.getReplicaCount()).orElse(1));
        WorkloadKind kind = detectWorkloadKind(ns, name);
        scaleWorkload(kind, ns, name, replicas);
    }




    private enum WorkloadKind { STATEFULSET, DEPLOYMENT }

    /** Detect if this instance is backed by a StatefulSet or a Deployment. */
    private WorkloadKind detectWorkloadKind(String namespace, String name) {
        if (kubectlOk("get", "statefulset", name, "-n", namespace)) {
            return WorkloadKind.STATEFULSET;
        }
        if (kubectlOk("get", "deployment", name, "-n", namespace)) {
            return WorkloadKind.DEPLOYMENT;
        }
        // As a final fallback, try label app=<name> for either kind
        if (kubectlOk("-n", namespace, "get", "statefulset", "-l", "app=" + name) ) {
            return WorkloadKind.STATEFULSET;
        }
        if (kubectlOk("-n", namespace, "get", "deployment", "-l", "app=" + name) ) {
            return WorkloadKind.DEPLOYMENT;
        }
        throw new RuntimeException("No Deployment/StatefulSet found for '" + name + "' in ns '" + namespace + "'");
    }

    private void scaleWorkload(WorkloadKind kind, String ns, String name, int replicas) {
        String resource = (kind == WorkloadKind.STATEFULSET) ? "statefulset" : "deployment";
        runKubectl("scale", resource, name, "--replicas=" + replicas, "-n", ns);
    }

    private boolean kubectlOk(String... args) {
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add("kubectl"); cmd.add("--kubeconfig=" + KUBECONFIG_PATH);
            cmd.addAll(Arrays.asList(args));
            ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
            Process p = pb.start();
            // drain output so the process doesn't hang
            try (Scanner sc = new Scanner(p.getInputStream())) {
                while (sc.hasNextLine()) { sc.nextLine(); }
            }
            int rc = p.waitFor();
            return rc == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void runKubectl(String... args) {
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add("kubectl"); cmd.add("--kubeconfig=" + KUBECONFIG_PATH);
            cmd.addAll(Arrays.asList(args));
            ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder out = new StringBuilder();
            try (Scanner sc = new Scanner(p.getInputStream())) {
                while (sc.hasNextLine()) {
                    String line = sc.nextLine();
                    out.append(line).append('\n');
                }
            }
            int rc = p.waitFor();
            if (rc != 0) throw new RuntimeException("kubectl failed: " + String.join(" ", args) + "\n" + out);
        } catch (Exception e) {
            throw new RuntimeException("kubectl error: " + e.getMessage(), e);
        }
    }
}
