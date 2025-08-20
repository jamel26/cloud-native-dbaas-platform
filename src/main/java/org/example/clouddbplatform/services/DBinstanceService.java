package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.Repositories.DatabaseInstanceRepository;
import org.example.clouddbplatform.Repositories.TagRepository;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.entites.*;
import org.example.clouddbplatform.events.DBinstanceDeletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class DBinstanceService implements IDBinstance {
    private static final Pattern IP_CIDR_PATTERN = Pattern.compile(
            "^(([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])\\.){3}"
                    + "([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])(/([0-9]|[1-2][0-9]|3[0-2]))?$");
    private static final Logger logger = LoggerFactory.getLogger(DBinstanceService.class);

    private static final String TERRAFORM_DIR = "/app/terraform";
    private static final String INSTANCES_DIR  = TERRAFORM_DIR + "/instances";

    private static final String KUBECONFIG_PATH = System.getenv("KUBECONFIG_PATH") != null
            ? System.getenv("KUBECONFIG_PATH")
            : "/app/kubeconfig/config";

    @Value("${phpmyadmin.base-url}")
    private String phpMyAdminBaseUrl;

    private final DatabaseInstanceRepository repository;
    private final ObjectMapper objectMapper;
    private final TagRepository tagRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final UserService userService;

    public DBinstanceService(DatabaseInstanceRepository repository,
                             ObjectMapper objectMapper,
                             TagRepository tagRepository,
                             ApplicationEventPublisher eventPublisher,
                             UserService userService) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.tagRepository = tagRepository;
        this.eventPublisher = eventPublisher;
        this.userService = userService;
    }

    /* -------------------- Public API -------------------- */

    @Override
    public DBinstance provision(DBinstance dbInstance) throws IOException {
        validateInput(dbInstance, true); // creating
        dbInstance.setStatus(DatabaseStatus.PENDING);
        dbInstance.setCreatedAt(LocalDateTime.now());

        // Resolve and persist tag entities first (so we can read the namespace tag reliably)
        if (dbInstance.getTags() != null && !dbInstance.getTags().isEmpty()) {
            List<Tag> resolvedTags = resolveAndPersistTags(dbInstance.getTags());
            dbInstance.setTags(resolvedTags);
        }

        if (dbInstance.getOwner() == null) {
            throw new IllegalArgumentException("Database instance must have an owner.");
        }

        // Decide namespace from tag (or default)
        String ns = extractNamespaceTag(dbInstance).orElse("default");
        dbInstance.setNamespace(ns);

        logger.info("Provisioning DBinstance: name={}, type={}, replicas={}, ns={}, firewallIps={}",
                dbInstance.getName(), dbInstance.getType(), dbInstance.getReplicaCount(), ns,
                dbInstance.getFirewallIps() != null ? dbInstance.getFirewallIps() : "none");

        // Save the DB row with chosen namespace
        DBinstance saved = repository.save(dbInstance);

        try {
            // Ensure namespace exists ONCE (outside Terraform) — idempotent
            ensureNamespaceExists(ns);

            // Terraform apply in per-instance folder
            String instanceDir = instanceDirFor(saved.getName());
            provisionDatabaseWithTerraform(instanceDir, saved);

            // Collect outputs (external endpoint), fallback to dynamic NodePort discovery if missing
            String outputJson = runTerraformCommandWithOutput(
                    new String[]{"terraform", "output", "-json"},
                    new File(instanceDir),
                    "Terraform output"
            );
            Map<String, Map<String, String>> outputs = objectMapper.readValue(outputJson, Map.class);
            String externalEndpoint = outputs.get("external_endpoint") != null
                    ? outputs.get("external_endpoint").get("value")
                    : null;

            if (externalEndpoint == null) {
                externalEndpoint = resolveNodePort(saved);
            }

            saved.setExternalEndpoint(externalEndpoint);
            saved.setConnectionString(buildConnectionString(saved, externalEndpoint));

            // phpMyAdmin URL only for MySQL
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
            repository.delete(saved);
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

        if (inbound.getName() != null && !inbound.getName().isEmpty() && !inbound.getName().equals(saved.getName())) {
            throw new IllegalArgumentException("Changing database name is not supported due to Terraform state dependency");
        }

        // Merge, re-derive namespace, validate
        applyUpdates(saved, inbound);

        // Re-resolve namespace from tags if present, else keep current, else default
        String ns = Optional.ofNullable(saved.getNamespace())
                .filter(s -> !s.isBlank())
                .orElseGet(() -> extractNamespaceTag(saved).orElse("default"));
        saved.setNamespace(ns);

        validateInput(saved, false); // updating (allow replicas=0)

        saved.setStatus(DatabaseStatus.PENDING);
        DBinstance persisted = repository.save(saved);

        // Ensure namespace exists before applying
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
        String instanceDir = instanceDirFor(dbInstance.getName());
        File tfState = new File(instanceDir + "/terraform.tfstate");
        if (tfState.exists()) {
            try {
                String stateJson = Files.readString(tfState.toPath());
                Map<String, Object> state = objectMapper.readValue(stateJson, Map.class);
                Map<String, Object> outputs = (Map<String, Object>) state.get("outputs");
                if (outputs != null) {
                    Map<String, Object> endpointOutput = (Map<String, Object>) outputs.get("external_endpoint");
                    if (endpointOutput != null) {
                        externalEndpoint = (String) endpointOutput.get("value");
                    }
                }
            } catch (Exception e) {
                logger.error("Failed to read Terraform output for {}: {}", dbInstance.getName(), e.getMessage(), e);
            }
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
                    : Math.max(1, db.getReplicaCount());

            db.setReplicaCount(newReplicaCount);
            db.setStatus(newReplicaCount == 0 ? DatabaseStatus.STOPPED : DatabaseStatus.ACTIVE);
            DBinstance saved = repository.save(db);

            // Ensure ns exists (defensive)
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

    /* -------------------- Internal helpers -------------------- */

    private String instanceDirFor(String name) {
        return INSTANCES_DIR + "/" + safeName(name);
    }

    private String safeName(String name) {
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void validateInput(DBinstance db, boolean creating) {
        if (db.getName() == null || db.getName().isEmpty())
            throw new IllegalArgumentException("Database name is required");
        if (db.getType() == null)
            throw new IllegalArgumentException("Database type is required");
        if (db.getDbUsername() == null || db.getDbUsername().isEmpty())
            throw new IllegalArgumentException("Database username is required");
        if (db.getDbPassword() == null || db.getDbPassword().isEmpty())
            throw new IllegalArgumentException("Database password is required");

        // replicas: on create >=1, on update >=0 (to allow stop)
        if (creating) {
            if (db.getReplicaCount() < 1)
                throw new IllegalArgumentException("Replica count must be at least 1");
        } else {
            if (db.getReplicaCount() < 0)
                throw new IllegalArgumentException("Replica count cannot be negative");
        }

        if (creating && repository.findByName(db.getName()).isPresent())
            throw new IllegalArgumentException("Database name already exists: " + db.getName());

        if (db.getFirewallIps() != null) {
            for (String cidr : db.getFirewallIps()) {
                if (cidr == null || cidr.trim().isEmpty() || !IP_CIDR_PATTERN.matcher(cidr.trim()).matches()) {
                    throw new IllegalArgumentException("Invalid CIDR format in firewallIps: '" + cidr + "'");
                }
            }
        }

        validateMaxConnections(db.getMaxConnections());
    }

    private Map<String, String> buildVars(DBinstance db) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("db_name", db.getName());
        vars.put("db_type", db.getType().toString().toLowerCase());
        vars.put("db_username", db.getDbUsername());
        vars.put("db_password", db.getDbPassword()); // passed to TF; we scrub logs elsewhere
        vars.put("storage_size", String.valueOf(db.getStorageSize()));
        vars.put("replica_count", String.valueOf(db.getReplicaCount()));
        vars.put("backup_enabled", String.valueOf(db.isBackupEnabled()));
        vars.put("storage_class", "longhorn");
        vars.put("expose_external", "true");

        // Prefer persisted namespace, otherwise tag/default
        String namespace = Optional.ofNullable(db.getNamespace())
                .filter(s -> !s.isBlank())
                .orElseGet(() -> extractNamespaceTag(db).orElse("default"));
        vars.put("namespace", namespace);

        vars.put("db_max_connections", String.valueOf(db.getMaxConnections() != null ? db.getMaxConnections() : 100));

        if (db.getFirewallIps() != null && !db.getFirewallIps().isEmpty()) {
            String jsonArray = db.getFirewallIps().stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(ip -> !ip.isEmpty())
                    .map(ip -> "\"" + ip + "\"")
                    .collect(Collectors.joining(", ", "[", "]"));
            vars.put("firewall_ip", jsonArray);
        } else {
            vars.put("firewall_ip", "[]");
        }
        return vars;
    }

    private void provisionDatabaseWithTerraform(String instanceDir, DBinstance db) throws IOException, InterruptedException {
        Path instPath = Paths.get(instanceDir);
        Files.createDirectories(Paths.get(INSTANCES_DIR));
        if (Files.exists(instPath)) {
            deleteDirectory(new File(instanceDir));
        }
        Files.createDirectories(instPath);

        for (String f : List.of("main.tf", "variables.tf", "outputs.tf")) {
            Path src  = Paths.get(TERRAFORM_DIR, f);
            Path dest = instPath.resolve(f);
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
        }

        runTerraformCommand(new String[]{"terraform", "init", "-backend=false"}, new File(instanceDir), "Terraform init");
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
        // very light redaction; adapt if TF plan exposes values differently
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
            // Node InternalIP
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

            // Prefer persisted namespace, else tag/default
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
            return "localhost:30306"; // fallback
        }
    }

    private String buildConnectionString(DBinstance dbInstance, String externalEndpoint) {
        String[] parts = externalEndpoint.split(":");
        String host = parts[0];
        String port = (parts.length > 1)
                ? parts[1]
                : (dbInstance.getType() == DatabaseType.POSTGRESQL ? "5432" : "3306");

        if (dbInstance.getType().equals(DatabaseType.POSTGRESQL)) {
            return String.format("psql -h %s -p %s -U %s -d %s", host, port, dbInstance.getDbUsername(), dbInstance.getName());
        } else {
            // Don't echo password; -p prompts, -D picks DB
            return String.format("mysql -h %s -P %s -u %s -p -D %s", host, port, dbInstance.getDbUsername(), dbInstance.getName());
        }
    }

    private void applyUpdates(DBinstance db, DBinstance updated) {
        if (updated.getType() != null) db.setType(updated.getType());
        if (updated.getStorageSize() > 0) db.setStorageSize(updated.getStorageSize());
        if (updated.getReplicaCount() >= 0) db.setReplicaCount(updated.getReplicaCount());
        if (updated.getDbUsername() != null && !updated.getDbUsername().isEmpty()) db.setDbUsername(updated.getDbUsername());
        if (updated.getDbPassword() != null && !updated.getDbPassword().isEmpty()) db.setDbPassword(updated.getDbPassword());
        db.setBackupEnabled(updated.isBackupEnabled());
        if (updated.getFirewallIps() != null) db.setFirewallIps(updated.getFirewallIps());
        if (updated.getMaxConnections() != null) db.setMaxConnections(updated.getMaxConnections());

        // If you want to allow updating tags at runtime:
        if (updated.getTags() != null) {
            db.setTags(resolveAndPersistTags(updated.getTags()));
            // If tags changed, we might update namespace on save() later
        }
    }

    private Optional<String> extractNamespaceTag(DBinstance dbInstance) {
        if (dbInstance.getTags() == null || dbInstance.getTags().isEmpty()) return Optional.empty();
        return dbInstance.getTags().stream()
                .filter(tag -> "namespace".equalsIgnoreCase(tag.getKey()))
                .map(Tag::getValue)
                .filter(v -> v != null && !v.isBlank())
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
            // Check existence
            ProcessBuilder check = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "get", "ns", namespace
            ).redirectErrorStream(true);
            Process c = check.start();
            int code = c.waitFor();
            if (code == 0) {
                logger.info("Namespace '{}' already exists.", namespace);
                return;
            }

            // Create if missing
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
}
