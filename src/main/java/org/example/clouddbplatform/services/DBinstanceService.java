package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.Repositories.DatabaseInstanceRepository;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.DatabaseStatus;
import org.example.clouddbplatform.entites.DatabaseType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class DBinstanceService implements IDBinstance {
    private static final Pattern IP_CIDR_PATTERN = Pattern.compile("^(([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])\\.){3}([0-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-5])(/([0-9]|[1-2][0-9]|3[0-2]))?$");
    private static final Logger logger = LoggerFactory.getLogger(DBinstanceService.class);
    private static final String TERRAFORM_DIR = "/app/terraform";
    private static final String INSTANCES_DIR = "/app/terraform/instances";
    private static final String KUBECONFIG_PATH = "/app/kubeconfig/config";

    @Autowired
    DatabaseInstanceRepository repository;

    @Autowired
    ObjectMapper objectMapper;

    @Override
    public DBinstance provision(DBinstance dbInstance) throws IOException {
        if (dbInstance.getName() == null || dbInstance.getName().isEmpty()) {
            throw new IllegalArgumentException("Database name is required");
        }
        if (dbInstance.getType() == null) {
            throw new IllegalArgumentException("Database type is required");
        }
        if (dbInstance.getDbUsername() == null || dbInstance.getDbUsername().isEmpty()) {
            throw new IllegalArgumentException("Database username is required");
        }
        if (dbInstance.getDbPassword() == null || dbInstance.getDbPassword().isEmpty()) {
            throw new IllegalArgumentException("Database password is required");
        }
        if (dbInstance.getReplicaCount() < 1) {
            throw new IllegalArgumentException("Replica count must be at least 1");
        }
        if (dbInstance.getFirewallIp() != null && !dbInstance.getFirewallIp().isEmpty() && !IP_CIDR_PATTERN.matcher(dbInstance.getFirewallIp()).matches()) {
            throw new IllegalArgumentException("Invalid firewall_ip format. Must be a valid IP or CIDR (e.g., 192.168.1.0/24)");
        }
        if (repository.findByName(dbInstance.getName()).isPresent()) {
            throw new IllegalArgumentException("Database name already exists: " + dbInstance.getName());
        }

        dbInstance.setStatus(DatabaseStatus.PENDING);
        dbInstance.setCreatedAt(LocalDateTime.now());
        logger.info("Provisioning DBinstance: name={}, type={}, replicaCount={}, firewallIp={}",
                dbInstance.getName(), dbInstance.getType(), dbInstance.getReplicaCount(),
                dbInstance.getFirewallIp() != null ? dbInstance.getFirewallIp() : "none");

        DBinstance savedInstance = repository.save(dbInstance);

        try {
            // Use database name for instance directory
            String instanceDir = INSTANCES_DIR + "/" + savedInstance.getName();
            provisionDatabaseWithTerraform(instanceDir, savedInstance);

            // Set external endpoint and connection string
            String outputJson = runTerraformCommandWithOutput(
                    new String[]{"terraform", "output", "-json"},
                    new File(instanceDir),
                    "Terraform output"
            );
            logger.debug("Terraform output: {}", outputJson);

            Map<String, Map<String, String>> outputs = objectMapper.readValue(outputJson, Map.class);
            String externalEndpoint = outputs.get("external_endpoint") != null ? outputs.get("external_endpoint").get("value") : null;
            String nodePort = null;
            if (externalEndpoint != null) {
                String[] parts = externalEndpoint.split(":");
                if (parts.length == 2) {
                    nodePort = parts[1];
                }
            }
            if (nodePort == null) {
                logger.warn("NodePort not found in external_endpoint, using default");
                nodePort = savedInstance.getType().equals(DatabaseType.POSTGRESQL) ? "30432" : "30306";
                ProcessBuilder pbNode = new ProcessBuilder(
                        "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "get", "nodes",
                        "-o", "jsonpath='{.items[0].status.addresses[0].address}'"
                );
                Process process = pbNode.start();
                String nodeIp = new String(process.getInputStream().readAllBytes()).trim().replace("'", "");
                int exitCode = process.waitFor();
                if (exitCode != 0 || nodeIp.isEmpty()) {
                    logger.warn("Could not get node IP, using localhost");
                    nodeIp = "localhost";
                }
                externalEndpoint = nodeIp + ":" + nodePort;
            }

            logger.info("Setting external endpoint to: {}", externalEndpoint);
            savedInstance.setExternalEndpoint(externalEndpoint);
            String connStr = savedInstance.getType().equals(DatabaseType.POSTGRESQL) ?
                    String.format("psql -h %s -U %s -d %s", externalEndpoint.split(":")[0], savedInstance.getDbUsername(), savedInstance.getName()) :
                    String.format("mysql -h %s -u %s -p%s %s", externalEndpoint.split(":")[0], savedInstance.getDbUsername(), savedInstance.getDbPassword(), savedInstance.getName());
            savedInstance.setConnectionString(connStr);

            savedInstance.setStatus(DatabaseStatus.ACTIVE);
            return repository.save(savedInstance);
        } catch (Exception e) {
            logger.error("Provisioning failed for instance: {}. Rolling back database record: {}",
                    dbInstance.getName(), e.getMessage(), e);
            repository.delete(savedInstance);
            throw new RuntimeException("Failed to provision database instance: " + e.getMessage(), e);
        }
    }

    @Override
    public List<DBinstance> getAllInstances() {
        return repository.findAll();
    }

    @Override
    public Optional<DBinstance> getInstanceById(Long id) {
        return repository.findById(id);
    }

    @Override
    public DBinstance updateInstance(Long id, DBinstance updatedInstance) {
        return repository.findById(id).map(db -> {
            String instanceDir = INSTANCES_DIR + "/" + db.getName();
            if (!Files.exists(Paths.get(instanceDir))) {
                throw new RuntimeException("Terraform state directory not found for instance: " + db.getName());
            }

            if (updatedInstance.getName() != null && !updatedInstance.getName().isEmpty()) {
                throw new IllegalArgumentException("Changing database name is not supported due to Terraform state dependency");
            }
            if (updatedInstance.getType() != null) {
                db.setType(updatedInstance.getType());
            }
            if (updatedInstance.getAvailabilityZone() != null) {
                db.setAvailabilityZone(updatedInstance.getAvailabilityZone());
            }
            if (updatedInstance.getStorageSize() > 0) {
                db.setStorageSize(updatedInstance.getStorageSize());
            }
            if (updatedInstance.getReplicaCount() >= 0) {
                db.setReplicaCount(updatedInstance.getReplicaCount());
            }
            if (updatedInstance.getDbUsername() != null && !updatedInstance.getDbUsername().isEmpty()) {
                db.setDbUsername(updatedInstance.getDbUsername());
            }
            if (updatedInstance.getDbPassword() != null && !updatedInstance.getDbPassword().isEmpty()) {
                db.setDbPassword(updatedInstance.getDbPassword());
            }
            db.setBackupEnabled(updatedInstance.isBackupEnabled());
            if (updatedInstance.getFirewallIp() != null) {
                db.setFirewallIp(updatedInstance.getFirewallIp());
            }
            db.setStatus(DatabaseStatus.PENDING);

            DBinstance savedInstance = repository.save(db);
            updateDatabaseWithTerraform(savedInstance);
            savedInstance.setStatus(DatabaseStatus.ACTIVE);
            return repository.save(savedInstance);
        }).orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
    }

    @Override
    public void deleteInstance(Long id) {
        DBinstance dbInstance = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
        dbInstance.setStatus(DatabaseStatus.DELETED);
        repository.save(dbInstance);
        try {
            deleteDatabaseWithTerraform(dbInstance);
        } catch (Exception e) {
            logger.warn("Failed to destroy Terraform resources for instance: {}. Continuing with deletion: {}",
                    dbInstance.getName(), e.getMessage(), e);
        }
        repository.deleteById(id);
    }

    private void provisionDatabaseWithTerraform(String instanceDir, DBinstance dbInstance) throws IOException {
        try {
            logger.info("Starting Terraform provisioning for {}", dbInstance.getName());

            Path terraformPath = Paths.get(TERRAFORM_DIR);
            Path instancesParentPath = Paths.get(INSTANCES_DIR);
            if (!Files.exists(terraformPath)) {
                logger.error("Terraform directory does not exist: {}", terraformPath);
                throw new IOException("Terraform directory does not exist: " + terraformPath);
            }
            if (!Files.exists(instancesParentPath)) {
                logger.info("Creating instances directory: {}", instancesParentPath);
                Files.createDirectories(instancesParentPath);
                logger.info("Created instances directory: {}", instancesParentPath);
            }

            logger.info("Checking Terraform source files");
            List<String> tfFiles = List.of("main.tf", "variables.tf", "outputs.tf");
            for (String file : tfFiles) {
                Path tfPath = Paths.get(TERRAFORM_DIR, file);
                if (!Files.exists(tfPath)) {
                    logger.error("Terraform file missing: {}", tfPath);
                    throw new IOException("Terraform file missing: " + tfPath);
                }
            }

            logger.info("Checking instance directory: {}", instanceDir);
            if (Files.exists(Paths.get(instanceDir))) {
                logger.info("Instance directory already exists: {}, cleaning it", instanceDir);
                deleteDirectory(new File(instanceDir));
                logger.info("Cleaned existing instance directory: {}", instanceDir);
            }
            logger.debug("Creating instance directory: {}", instanceDir);
            Files.createDirectories(Paths.get(instanceDir));
            logger.info("Created instance directory: {}", instanceDir);

            logger.debug("Copying Terraform files to: {}", instanceDir);
            copyTerraformFiles(instanceDir);
            logger.info("Terraform files copied to: {}", instanceDir);

            // Verify files are copied
            ProcessBuilder lsPb = new ProcessBuilder("ls", "-l", instanceDir);
            lsPb.redirectErrorStream(true);
            Process lsProcess = lsPb.start();
            StringBuilder lsOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(lsProcess.getInputStream())) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine();
                    lsOutput.append(line).append("\n");
                    logger.info("ls -l output: {}", line);
                }
            }
            int lsExitCode = lsProcess.waitFor();
            if (lsExitCode != 0) {
                logger.error("ls -l failed with exit code {}: {}", lsExitCode, lsOutput);
            } else {
                logger.info("Files in {}: {}", instanceDir, lsOutput);
            }

            Map<String, String> env = new HashMap<>();
            env.put("KUBECONFIG", KUBECONFIG_PATH);
            logger.debug("Set KUBECONFIG environment variable to: {}", KUBECONFIG_PATH);

            logger.debug("Running terraform init in: {}", instanceDir);
            ProcessBuilder initPb = new ProcessBuilder("terraform", "init", "-backend=false");
            initPb.directory(new File(instanceDir));
            initPb.environment().putAll(env);
            initPb.redirectErrorStream(true);
            Process initProcess = initPb.start();

            StringBuilder initOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(initProcess.getInputStream())) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine();
                    initOutput.append(line).append("\n");
                    logger.info("Terraform init output: {}", line);
                }
            }
            StringBuilder initErrorOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(initProcess.getErrorStream())) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine();
                    initErrorOutput.append(line).append("\n");
                    logger.error("Terraform init error: {}", line);
                }
            }

            int initExitCode = initProcess.waitFor();
            if (initExitCode != 0) {
                logger.error("terraform init failed with exit code {}: stdout={}, stderr={}",
                        initExitCode, initOutput, initErrorOutput);
                throw new RuntimeException("Terraform init failed with exit code " + initExitCode);
            }
            logger.info("terraform init completed successfully in: {}", instanceDir);

            List<String> applyCommand = new ArrayList<>();
            applyCommand.add("terraform");
            applyCommand.add("apply");
            applyCommand.add("-auto-approve");
            Map<String, String> variables = new HashMap<>();
            variables.put("db_name", dbInstance.getName());
            variables.put("db_type", dbInstance.getType().toString().toLowerCase());
            variables.put("db_username", dbInstance.getDbUsername());
            variables.put("db_password", dbInstance.getDbPassword());
            variables.put("storage_size", String.valueOf(dbInstance.getStorageSize()));
            variables.put("replica_count", String.valueOf(dbInstance.getReplicaCount()));
            variables.put("backup_enabled", String.valueOf(dbInstance.isBackupEnabled()));
            variables.put("storage_class", "standard");
            variables.put("expose_external", "true");
            variables.put("firewall_ip", Optional.ofNullable(dbInstance.getFirewallIp()).orElse(""));
            variables.put("node_port", "0");

            for (Map.Entry<String, String> entry : variables.entrySet()) {
                applyCommand.add("-var");
                applyCommand.add(entry.getKey() + "=" + entry.getValue());
            }

            String fullCommand = String.join(" ", applyCommand);
            logger.info("Running terraform apply in: {} with command: {}", instanceDir, fullCommand);
            logger.debug("Terraform apply variables: {}", variables);

            ProcessBuilder applyPb = new ProcessBuilder(applyCommand);
            applyPb.directory(new File(instanceDir));
            applyPb.environment().putAll(env);
            applyPb.redirectErrorStream(true);
            Process applyProcess = applyPb.start();

            StringBuilder applyOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(applyProcess.getInputStream())) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine();
                    applyOutput.append(line).append("\n");
                    logger.info("Terraform apply output: {}", line);
                }
            }
            StringBuilder applyErrorOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(applyProcess.getErrorStream())) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine();
                    applyErrorOutput.append(line).append("\n");
                    logger.error("Terraform apply error: {}", line);
                }
            }

            int applyExitCode = applyProcess.waitFor();
            if (applyExitCode != 0) {
                logger.error("terraform apply failed with exit code {}: stdout={}, stderr={}",
                        applyExitCode, applyOutput, applyErrorOutput);
                throw new RuntimeException("Terraform apply failed with exit code " + applyExitCode);
            }
            logger.info("terraform apply completed successfully in: {}", instanceDir);

            // Verify resource creation
            ProcessBuilder checkPb = new ProcessBuilder(
                    "kubectl", "--kubeconfig=" + KUBECONFIG_PATH, "get", "deployments",
                    "-n", "default", "-l", "app=" + dbInstance.getName(), "-o", "name"
            );
            Process checkProcess = checkPb.start();
            StringBuilder checkOutput = new StringBuilder();
            try (Scanner scanner = new Scanner(checkProcess.getInputStream())) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine();
                    checkOutput.append(line).append("\n");
                    logger.info("kubectl get deployments output: {}", line);
                }
            }
            int checkExitCode = checkProcess.waitFor();
            if (checkExitCode != 0 || checkOutput.length() == 0) {
                logger.warn("No deployment found for app={}", dbInstance.getName());
            } else {
                logger.info("Deployment found: {}", checkOutput.toString().trim());
            }
        } catch (IOException | InterruptedException e) {
            logger.error("Failed to provision database instance {}: {}", dbInstance.getName(), e.getMessage(), e);
            throw new RuntimeException("Provisioning failed: " + e.getMessage(), e);
        }
    }

    private void updateDatabaseWithTerraform(DBinstance dbInstance) {
        try {
            String instanceDir = INSTANCES_DIR + "/" + dbInstance.getName();
            File dir = new File(instanceDir);
            if (!dir.exists()) {
                logger.error("Terraform state directory not found for instance: {}", dbInstance.getName());
                throw new RuntimeException("Terraform state directory not found for instance: " + dbInstance.getName());
            }
            // Verify state file exists
            Path stateFile = Paths.get(instanceDir, "terraform.tfstate");
            if (!Files.exists(stateFile)) {
                logger.error("Terraform state file missing: {}", stateFile);
                throw new RuntimeException("Terraform state file missing: " + stateFile);
            }

            List<String> applyCommand = new ArrayList<>(List.of("terraform", "apply", "-auto-approve"));
            Map<String, String> variables = new HashMap<>();
            variables.put("db_name", dbInstance.getName());
            variables.put("db_type", dbInstance.getType().toString().toLowerCase());
            variables.put("db_username", dbInstance.getDbUsername());
            variables.put("db_password", dbInstance.getDbPassword());
            variables.put("storage_size", String.valueOf(dbInstance.getStorageSize()));
            variables.put("replica_count", String.valueOf(dbInstance.getReplicaCount()));
            variables.put("backup_enabled", String.valueOf(dbInstance.isBackupEnabled()));
            variables.put("storage_class", "standard");
            variables.put("expose_external", "true");
            variables.put("firewall_ip", Optional.ofNullable(dbInstance.getFirewallIp()).orElse(""));
            variables.put("node_port", "0");

            for (Map.Entry<String, String> entry : variables.entrySet()) {
                applyCommand.add("-var");
                applyCommand.add(entry.getKey() + "=" + entry.getValue());
            }

            String fullCommand = String.join(" ", applyCommand);
            logger.info("Running terraform apply for update in: {} with command: {}", instanceDir, fullCommand);
            runTerraformCommand(applyCommand.toArray(new String[0]), dir, "Terraform apply for update");
            logger.info("Terraform update completed successfully for instance: {}", dbInstance.getName());
        } catch (Exception e) {
            logger.error("Failed to update database with Terraform for instance: {}: {}", dbInstance.getName(), e.getMessage(), e);
            throw new RuntimeException("Failed to update database with Terraform: " + e.getMessage(), e);
        }
    }

    private void deleteDatabaseWithTerraform(DBinstance dbInstance) {
        try {
            String instanceDir = INSTANCES_DIR + "/" + dbInstance.getName();
            File dir = new File(instanceDir);
            if (!dir.exists()) {
                logger.warn("Terraform state directory not found for instance: {}, skipping destroy", dbInstance.getName());
                return;
            }
            // Verify state file exists
            Path stateFile = Paths.get(instanceDir, "terraform.tfstate");
            if (!Files.exists(stateFile)) {
                logger.warn("Terraform state file missing: {}, skipping destroy", stateFile);
                deleteDirectory(dir);
                return;
            }

            logger.info("Starting Terraform destroy for {}", dbInstance.getName());
            List<String> destroyCommand = new ArrayList<>(List.of("terraform", "destroy", "-auto-approve"));
            Map<String, String> variables = new HashMap<>();
            variables.put("db_name", dbInstance.getName());
            variables.put("db_type", dbInstance.getType().toString().toLowerCase());
            variables.put("db_username", dbInstance.getDbUsername());
            variables.put("db_password", dbInstance.getDbPassword());
            variables.put("storage_size", String.valueOf(dbInstance.getStorageSize()));
            variables.put("replica_count", String.valueOf(dbInstance.getReplicaCount()));
            variables.put("backup_enabled", String.valueOf(dbInstance.isBackupEnabled()));
            variables.put("storage_class", "standard");
            variables.put("expose_external", "true");
            variables.put("firewall_ip", Optional.ofNullable(dbInstance.getFirewallIp()).orElse(""));
            variables.put("node_port", "0");

            for (Map.Entry<String, String> entry : variables.entrySet()) {
                destroyCommand.add("-var");
                destroyCommand.add(entry.getKey() + "=" + entry.getValue());
            }

            String fullCommand = String.join(" ", destroyCommand);
            logger.info("Running terraform destroy in: {} with command: {}", instanceDir, fullCommand);
            runTerraformCommand(destroyCommand.toArray(new String[0]), dir, "Terraform destroy");
            logger.info("Terraform destroy completed for instance: {}", dbInstance.getName());
            deleteDirectory(dir);
        } catch (Exception e) {
            logger.error("Failed to delete database with Terraform for instance: {}: {}", dbInstance.getName(), e.getMessage(), e);
            throw new RuntimeException("Failed to delete database with Terraform: " + e.getMessage(), e);
        }
    }

    private void copyTerraformFiles(String instanceDir) throws IOException {
        List<String> tfFiles = List.of("main.tf", "variables.tf", "outputs.tf");
        for (String file : tfFiles) {
            Path source = Paths.get(TERRAFORM_DIR, file);
            Path destination = Paths.get(instanceDir, file);
            if (!Files.exists(source)) {
                logger.error("Terraform source file missing: {}", source);
                throw new IOException("Terraform source file missing: " + source);
            }
            Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING);
            logger.debug("Copied {} to {}", source, destination);
        }
    }

    private void runTerraformCommand(String[] command, File directory, String description) throws IOException, InterruptedException {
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

        StringBuilder errorOutput = new StringBuilder();
        try (Scanner scanner = new Scanner(process.getErrorStream())) {
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine();
                errorOutput.append(line).append("\n");
                logger.error("{} error: {}", description, line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            logger.error("{} failed with exit code {}: stdout={}, stderr={}", description, exitCode, output, errorOutput);
            throw new RuntimeException(description + " failed with exit code " + exitCode + ": " + errorOutput);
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

        StringBuilder errorOutput = new StringBuilder();
        try (Scanner scanner = new Scanner(process.getErrorStream())) {
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine();
                errorOutput.append(line).append("\n");
                logger.error("{} error: {}", description, line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            logger.error("{} failed with exit code {}: stdout={}, stderr={}", description, exitCode, output, errorOutput);
            throw new RuntimeException(description + " failed with exit code " + exitCode + ": " + errorOutput);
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
        boolean deleted = directory.delete();
        if (!deleted) {
            logger.warn("Failed to delete directory: {}", directory.getAbsolutePath());
        }
    }
}