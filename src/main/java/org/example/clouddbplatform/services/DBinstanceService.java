package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.Repositories.DatabaseInstanceRepository;
import org.example.clouddbplatform.Repositories.TagRepository;
import org.example.clouddbplatform.dto.DBinstanceResponseDTO;
import org.example.clouddbplatform.entites.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
// NEW IMPORT: ApplicationEventPublisher
import org.springframework.context.ApplicationEventPublisher;
// NEW IMPORT: The custom event class
import org.example.clouddbplatform.events.DBinstanceDeletedEvent;

import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class DBinstanceService implements IDBinstance {
    // Regex pattern to validate IP or CIDR format
    private static final Pattern IP_CIDR_PATTERN = Pattern.compile(
            "^(([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])\\.){3}"
                    + "([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])(/([0-9]|[1-2][0-9]|3[0-2]))?$");
    private static final Logger logger = LoggerFactory.getLogger(DBinstanceService.class);
    private static final String TERRAFORM_DIR = "/app/terraform";
    private static final String INSTANCES_DIR = TERRAFORM_DIR + "/instances";
    private static final String KUBECONFIG_PATH = System.getenv("KUBECONFIG_PATH") != null
            ? System.getenv("KUBECONFIG_PATH")
            : "/app/kubeconfig/config";
    @Value("${phpmyadmin.base-url}")
    private String phpMyAdminBaseUrl;


    @Autowired
    private DatabaseInstanceRepository repository;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TagRepository tagRepository;
    // REMOVED THE CIRCULAR DEPENDENCY
    // @Autowired
    // private BillingService billingService;
    // NEW: Inject the event publisher instead
    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired // Add this to inject the UserService
    private UserService userService;


    @Override
    public DBinstance provision(DBinstance dbInstance) throws IOException {
        validateInput(dbInstance);
        dbInstance.setStatus(DatabaseStatus.PENDING);
        dbInstance.setCreatedAt(LocalDateTime.now());
        if (dbInstance.getTags() != null && !dbInstance.getTags().isEmpty()) {
            List<Tag> resolvedTags = resolveAndPersistTags(dbInstance.getTags());
            dbInstance.setTags(resolvedTags);
        }

        if (dbInstance.getOwner() == null) {
            throw new IllegalArgumentException("Database instance must have an owner.");
        }

        logger.info("Provisioning DBinstance: name={}, type={}, replicaCount={}, firewallIp={}",
                dbInstance.getName(), dbInstance.getType(), dbInstance.getReplicaCount(),
                dbInstance.getFirewallIps() != null ? dbInstance.getFirewallIps() : "none");
        dbInstance.getMaxConnections();

        extractNamespaceTag(dbInstance).ifPresent(dbInstance::setNamespace);
        DBinstance saved = repository.save(dbInstance);


        try {
            String instanceDir = INSTANCES_DIR + "/" + saved.getName();
            provisionDatabaseWithTerraform(instanceDir, saved);

            String outputJson = runTerraformCommandWithOutput(
                    new String[]{"terraform", "output", "-json"},
                    new File(instanceDir),
                    "Terraform output"
            );
            logger.debug("Terraform output: {}", outputJson);

            Map<String, Map<String, String>> outputs = objectMapper.readValue(outputJson, Map.class);
            String externalEndpoint = outputs.get("external_endpoint") != null ? outputs.get("external_endpoint").get("value") : null;

            if (externalEndpoint == null) {
                externalEndpoint = resolveNodePort(saved);
            }

            logger.info("Setting external endpoint to: {}", externalEndpoint);
            saved.setExternalEndpoint(externalEndpoint);
            saved.setConnectionString(buildConnectionString(saved, externalEndpoint));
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


    @Override
    public Optional<DBinstance> getInstanceById(Long id) {
        return repository.findById(id);
    }

    @Override
    @Transactional
    public DBinstance updateInstance(Long id, DBinstance updated) {
        return repository.findById(id).map(db -> {
            String instanceDir = INSTANCES_DIR + "/" + db.getName();
            if (!Files.exists(Paths.get(instanceDir))) {
                throw new RuntimeException("Terraform state directory not found for instance: " + db.getName());
            }
            if (updated.getName() != null && !updated.getName().isEmpty() && !updated.getName().equals(db.getName())) {
                throw new IllegalArgumentException("Changing database name is not supported due to Terraform state dependency");
            }
            // Ensure validation is also called during updates
            validateMaxConnections(updated.getMaxConnections());
            validateInput(updated); // Added validation for update operations
            updateDatabaseFields(db, updated);
            db.setStatus(DatabaseStatus.PENDING);

            DBinstance saved = repository.save(db);
            applyTerraformVars(instanceDir, buildVars(saved));
            saved.setStatus(DatabaseStatus.ACTIVE);
            return repository.save(saved);
        }).orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
    }

    @Override
    @Transactional
    public void deleteInstance(Long id) {
        DBinstance db = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));

        // NEW: Publish a DBinstanceDeletedEvent instead of calling billingService directly.
        eventPublisher.publishEvent(new DBinstanceDeletedEvent(this, db.getIdDBinstance().longValue()));
        db.setStatus(DatabaseStatus.DELETED);
        db.setDeletedAt(LocalDateTime.now());
        repository.save(db); // Save the soft-deleted status

        // Optional: Clean up the K8s resources but keep DBinstance for tracking
        String instanceDir = INSTANCES_DIR + "/" + db.getName();
        try {
            destroyTerraform(instanceDir, buildVars(db));
            logger.info("Terraform resources destroyed for instance: {}", db.getName());
        } catch (Exception e) {
            logger.error("Failed to destroy Terraform resources for {}: {}", db.getName(), e.getMessage(), e);

        }
    }


    private void validateInput(DBinstance db) {
        if (db.getName() == null || db.getName().isEmpty())
            throw new IllegalArgumentException("Database name is required");
        if (db.getType() == null)
            throw new IllegalArgumentException("Database type is required");
        if (db.getDbUsername() == null || db.getDbUsername().isEmpty())
            throw new IllegalArgumentException("Database username is required");
        if (db.getDbPassword() == null || db.getDbPassword().isEmpty())
            throw new IllegalArgumentException("Database password is required");
        if (db.getReplicaCount() < 1)
            throw new IllegalArgumentException("Replica count must be at least 1");
        if (db != null && db.getIdDBinstance() == null && repository.findByName(db.getName()).isPresent())
            throw new IllegalArgumentException("Database name already exists: " + db.getName());
        if (db.getFirewallIps() != null) {
            for (String cidr : db.getFirewallIps()) {
                // Modified: Explicitly check for null or empty string before pattern matching
                if (cidr == null || cidr.trim().isEmpty() || !IP_CIDR_PATTERN.matcher(cidr.trim()).matches()) {
                    throw new IllegalArgumentException("Invalid CIDR format in firewallIps: '" + cidr + "' is not a valid IP or CIDR.");
                }
            }
        }

    }

    private Map<String, String> buildVars(DBinstance db) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("db_name", db.getName());
        vars.put("db_type", db.getType().toString().toLowerCase());
        vars.put("db_username", db.getDbUsername());
        vars.put("db_password", db.getDbPassword());
        vars.put("storage_size", String.valueOf(db.getStorageSize()));
        vars.put("replica_count", String.valueOf(db.getReplicaCount()));
        vars.put("backup_enabled", String.valueOf(db.isBackupEnabled()));
        vars.put("storage_class", "longhorn");
        vars.put("expose_external", "true");
        String namespace = extractNamespaceTag(db).orElse("default");
        vars.put("namespace", namespace);
        vars.put("db_max_connections", String.valueOf(db.getMaxConnections() != null ? db.getMaxConnections() : 100));


        if (db.getFirewallIps() != null && !db.getFirewallIps().isEmpty()) {
            String jsonArray = db.getFirewallIps().stream()
                    .filter(Objects::nonNull) // Ensure no null elements are processed
                    .map(String::trim)        // Trim whitespace
                    .filter(ip -> !ip.isEmpty()) // Ensure no empty strings remain after trimming
                    .map(ip -> "\"" + ip + "\"") // Wrap each valid IP/CIDR in quotes for Terraform's list parsing
                    .collect(Collectors.joining(", ", "[", "]"));
            vars.put("firewall_ip", jsonArray);
        } else {
            vars.put("firewall_ip", "[]");
        }

        return vars;
    }

    private void provisionDatabaseWithTerraform(String instanceDir, DBinstance db) throws IOException, InterruptedException {
        Path instPath = Paths.get(instanceDir);
        Path instancesBaseDir = Paths.get(INSTANCES_DIR);
        Files.createDirectories(instancesBaseDir);
        if (Files.exists(instPath)) {
            // Clean up existing instance directory if it exists, to ensure a fresh start
            deleteDirectory(new File(instanceDir));
        }
        Files.createDirectories(instPath);

        // Copy Terraform configuration files to the instance-specific directory
        for (String f : List.of("main.tf", "variables.tf", "outputs.tf")) {
            Path source = Paths.get(TERRAFORM_DIR, f);
            Path destination = instPath.resolve(f);
            Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }

        // Initialize Terraform backend
        runTerraformCommand(new String[]{"terraform", "init", "-backend=false"}, new File(instanceDir), "Terraform init");
        // Apply Terraform configuration with the built variables
        applyTerraformVars(instanceDir, buildVars(db));
    }

    private void applyTerraformVars(String instanceDir, Map<String, String> vars) {
        List<String> cmd = new ArrayList<>();
        cmd.add("terraform");
        cmd.add("apply");
        cmd.add("-auto-approve");
        cmd.add("-input=false"); // Prevent Terraform from prompting for input
        vars.forEach((k, v) -> {
            cmd.add("-var");
            cmd.add(k + "=" + v);
        });
        runTerraformCommand(cmd.toArray(new String[0]), new File(instanceDir), "Terraform apply");
    }

    private void destroyTerraform(String instanceDir, Map<String, String> vars) {
        List<String> cmd = new ArrayList<>();
        cmd.add("terraform");
        cmd.add("destroy");
        cmd.add("-auto-approve");
        cmd.add("-input=false"); // Prevent Terraform from prompting for input
        vars.forEach((k, v) -> {
            cmd.add("-var");
            cmd.add(k + "=" + v);
        });
        runTerraformCommand(cmd.toArray(new String[0]), new File(instanceDir), "Terraform destroy");
        // Clean up the instance directory after successful destruction
        deleteDirectory(new File(instanceDir));
    }

    private void runTerraformCommand(String[] command, File dir, String description) {
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(dir);
            // Set KUBECONFIG environment variable for kubectl commands within Terraform
            pb.environment().put("KUBECONFIG", KUBECONFIG_PATH);
            pb.redirectErrorStream(true); // Merge stderr into stdout
            Process p = pb.start();
            StringBuilder output = new StringBuilder();
            try (Scanner sc = new Scanner(p.getInputStream())) {
                while (sc.hasNextLine()) {
                    String line = sc.nextLine();
                    output.append(line).append("\n");
                    logger.info("{}: {}", description, line); // Log Terraform output
                }
            }
            int exitCode = p.waitFor();
            if (exitCode != 0) {
                // If Terraform command fails, throw a runtime exception with the output
                throw new RuntimeException(description + " failed with exit code " + exitCode + "\nOutput:\n" + output.toString());
            }
        } catch (Exception e) {
            throw new RuntimeException(description + " failed: " + e.getMessage(), e);
        }
    }

    private String runTerraformCommandWithOutput(String[] command, File directory, String description) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(directory);
        pb.environment().put("KUBECONFIG", KUBECONFIG_PATH);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        StringBuilder output = new StringBuilder();
        try (Scanner scanner = new Scanner(process.getInputStream())) {
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine();
                output.append(line).append("\n");
                logger.info("{} output: {}", description, line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new RuntimeException(description + " failed with exit code " + exitCode + "\nOutput:\n" + output.toString());
        }

        return output.toString();
    }

    private void deleteDirectory(File directory) {
        if (directory.isDirectory()) {
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) {
                    deleteDirectory(file);
                }
            }
        }
        if (!directory.delete()) {
            logger.warn("Failed to delete directory: {}", directory.getAbsolutePath());
        }
    }

    private String resolveNodePort(DBinstance dbInstance) {
        try {
            // 1. Get the IP of the first node
            ProcessBuilder pbNode = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "get", "nodes",
                    "-o", "jsonpath={.items[0].status.addresses[0].address}"
            );
            pbNode.redirectErrorStream(true);
            Process nodeProcess = pbNode.start();
            StringBuilder nodeOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(nodeProcess.getInputStream())) {
                while (scanner.hasNextLine()) {
                    nodeOutput.append(scanner.nextLine());
                }
            }
            int exitNode = nodeProcess.waitFor();
            if (exitNode != 0) {
                throw new RuntimeException("Failed to get node IP address");
            }
            String nodeIp = nodeOutput.toString().trim();

            // 2. Get the dynamically assigned nodePort of the service
            String namespace = extractNamespaceTag(dbInstance).orElse("default");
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
                while (scanner.hasNextLine()) {
                    portOutput.append(scanner.nextLine());
                }
            }
            int exitPort = portProcess.waitFor();
            if (exitPort != 0) {
                throw new RuntimeException("Failed to get service nodePort");
            }
            String nodePort = portOutput.toString().trim();

            return nodeIp + ":" + nodePort;

        } catch (Exception e) {
            logger.warn("Failed to dynamically resolve nodePort: {}", e.getMessage());
            return "localhost:30306"; // fallback default port
        }
    }



    private String buildConnectionString(DBinstance dbInstance, String externalEndpoint) {
        String host = externalEndpoint.split(":")[0];
        if (dbInstance.getType().equals(DatabaseType.POSTGRESQL)) {
            return String.format("psql -h %s -U %s -d %s", host, dbInstance.getDbUsername(), dbInstance.getName());
        } else {
            return String.format("mysql -h %s -u %s -p%s %s", host, dbInstance.getDbUsername(), dbInstance.getDbPassword(), dbInstance.getName());
        }
    }

    private void updateDatabaseFields(DBinstance db, DBinstance updated) {
        // Only update fields if the new value is not null and, for strings, not empty
        if (updated.getType() != null) {
            db.setType(updated.getType());
        }
        if (updated.getStorageSize() > 0) {
            db.setStorageSize(updated.getStorageSize());
        }
        if (updated.getReplicaCount() >= 0) {
            db.setReplicaCount(updated.getReplicaCount());
        }
        if (updated.getDbUsername() != null && !updated.getDbUsername().isEmpty()) {
            db.setDbUsername(updated.getDbUsername());
        }
        if (updated.getDbPassword() != null && !updated.getDbPassword().isEmpty()) {
            db.setDbPassword(updated.getDbPassword());
        }
        db.setBackupEnabled(updated.isBackupEnabled());
        if (updated.getFirewallIps() != null) {
            // The validation in validateInput() should ensure this list is clean
            db.setFirewallIps(updated.getFirewallIps());
        }
        if (updated.getMaxConnections() != null) {
            db.setMaxConnections(updated.getMaxConnections());
        }
    }
    public DBinstanceResponseDTO buildInstanceResponse(DBinstance dbInstance) {
        String externalEndpoint = null;
        String instanceDir = INSTANCES_DIR + "/" + dbInstance.getName();
        File outputFile = new File(instanceDir + "/terraform.tfstate");
        if (outputFile.exists()) {
            try {
                // Read Terraform state to get outputs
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
                logger.error("Failed to read Terraform output for instance {}: {}", dbInstance.getName(), e.getMessage(), e);
            }
        }
        return new DBinstanceResponseDTO(dbInstance, externalEndpoint);
    }
    private Optional<String> extractNamespaceTag(DBinstance dbInstance) {
        if (dbInstance.getTags() == null || dbInstance.getTags().isEmpty()) {
            return Optional.empty();
        }

        return dbInstance.getTags().stream()
                .filter(tag -> "namespace".equalsIgnoreCase(tag.getKey()))
                .map(Tag::getValue)
                .findFirst();
    }
    private List<Tag> resolveAndPersistTags(List<Tag> tags) {
        List<Tag> resolvedTags = new ArrayList<>();
        for (Tag tag : tags) {
            Tag existingTag = tagRepository.findByKeyAndValue(tag.getKey(), tag.getValue())
                    .orElseGet(() -> tagRepository.save(new Tag(null, tag.getKey(), tag.getValue(), new ArrayList<>())));
            resolvedTags.add(existingTag);
        }
        return resolvedTags;
    }
    //new added for stop and start the database
    public DBinstance scaleInstance(Long id, Integer targetReplicaCount) {
        return repository.findById(id).map(db -> {
            String instanceDir = INSTANCES_DIR + "/" + db.getName();
            if (!Files.exists(Paths.get(instanceDir))) {
                throw new RuntimeException("Terraform state directory not found for instance: " + db.getName());
            }

            int newReplicaCount = (targetReplicaCount != null) ? targetReplicaCount : Math.max(1, db.getReplicaCount());

            db.setReplicaCount(newReplicaCount);
            db.setStatus(newReplicaCount == 0 ? DatabaseStatus.STOPPED : DatabaseStatus.ACTIVE);
            DBinstance saved = repository.save(db);

            Map<String, String> vars = buildVars(saved);
            applyTerraformVars(instanceDir, vars);

            return repository.save(saved);
        }).orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
    }


    private void validateMaxConnections(Integer maxConnections) {
        if (maxConnections == null) {
            return;
        }
        if (maxConnections < 10) {
            throw new IllegalArgumentException("Max connections must be at least 10.");
        }
        if (maxConnections > 100) {
            throw new IllegalArgumentException("Max connections cannot exceed 1000.");
        }
    }

}
