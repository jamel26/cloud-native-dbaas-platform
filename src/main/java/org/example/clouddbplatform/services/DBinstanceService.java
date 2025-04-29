package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.DatabaseInstanceRepository;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.DatabaseStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class DBinstanceService implements IDBinstance {
    @Autowired
    DatabaseInstanceRepository repository;
    @Autowired
    ObjectMapper objectMapper;
    @Override
    public DBinstance provision(DBinstance dbInstance) {
        // Validate required fields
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

        // Set initial values
        dbInstance.setStatus(DatabaseStatus.PENDING);
        dbInstance.setCreatedAt(LocalDateTime.now());
        DBinstance savedInstance = repository.save(dbInstance);
        // Provision the database using Terraform
        provisionDatabaseWithTerraform(savedInstance);
        // Update status to ACTIVE
        savedInstance.setStatus(DatabaseStatus.ACTIVE);
        return repository.save(savedInstance);
    }

    @Override
    public List<DBinstance> getAllInstances()
    {
        return repository.findAll();
    }

    @Override
    public Optional<DBinstance> getInstanceById(Long id) {
        return repository.findById(id);
    }

    @Override
    public DBinstance updateInstance(Long id, DBinstance updatedInstance) {
        return repository.findById(id).map(db -> {
            // Validate updated fields
            if (updatedInstance.getName() != null && !updatedInstance.getName().isEmpty()) {
                db.setName(updatedInstance.getName());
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

            // Save to DB before Terraform
            DBinstance savedInstance = repository.save(db);

            // Update infrastructure with Terraform
            updateDatabaseWithTerraform(savedInstance);

            // Set status to ACTIVE
            savedInstance.setStatus(DatabaseStatus.ACTIVE);
            return repository.save(savedInstance);
        }).orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
    }

    @Override
    public void deleteInstance(Long id) {
        DBinstance dbInstance = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));

        // Set status to DELETING
        dbInstance.setStatus(DatabaseStatus.DELETED);
        repository.save(dbInstance);

        // Destroy infrastructure with Terraform
        deleteDatabaseWithTerraform(dbInstance);

        // Delete from repository
        repository.deleteById(id);
    }
    private void provisionDatabaseWithTerraform(DBinstance dbInstance) {
        try {
            System.out.println("Starting Terraform provisioning for " + dbInstance.getName());
            String instanceDir = "/app/terraform/instances/" + dbInstance.getIdDBinstance();
            new File(instanceDir).mkdirs();
            ProcessBuilder initPb = new ProcessBuilder("terraform", "init", "-backend=false");
            initPb.directory(new File(instanceDir));
            initPb.inheritIO();
            Process initProcess = initPb.start();
            int initExitCode = initProcess.waitFor();
            if (initExitCode != 0) {
                throw new RuntimeException("Terraform init failed with exit code: " + initExitCode);
            }
            // Copy Terraform files
            Files.copy(Paths.get("/app/terraform/main.tf"), Paths.get(instanceDir + "/main.tf"), StandardCopyOption.REPLACE_EXISTING);
            Files.copy(Paths.get("/app/terraform/variables.tf"), Paths.get(instanceDir + "/variables.tf"), StandardCopyOption.REPLACE_EXISTING);
            Files.copy(Paths.get("/app/terraform/outputs.tf"), Paths.get(instanceDir + "/outputs.tf"), StandardCopyOption.REPLACE_EXISTING);
            ProcessBuilder applyPb = new ProcessBuilder(
                    "terraform", "apply", "-auto-approve",
                    "-var", "db_name=" + dbInstance.getName(),
                    "-var", "db_type=" + dbInstance.getType().toString(),
                    "-var", "db_username=" + dbInstance.getDbUsername(),
                    "-var", "db_password=" + dbInstance.getDbPassword(),
                    "-var", "storage_size=" + dbInstance.getStorageSize(),
                    "-var", "replica_count=" + dbInstance.getReplicaCount(),
                    "-var", "availability_zone=" + (dbInstance.getAvailabilityZone() != null ? dbInstance.getAvailabilityZone().toString() : ""),
                    "-var", "backup_enabled=" + dbInstance.isBackupEnabled(),
                    "-var", "storage_class=standard",
                    "-var", "expose_external=true",
                    "-var", "firewall_ip=" + (dbInstance.getFirewallIp() != null ? dbInstance.getFirewallIp() : "")
            );
            applyPb.directory(new File(instanceDir));
            applyPb.inheritIO();
            Process applyProcess = applyPb.start();
            int applyExitCode = applyProcess.waitFor();
            if (applyExitCode != 0) {
                throw new RuntimeException("Terraform apply failed with exit code: " + applyExitCode);
            }
            System.out.println("Terraform apply completed");
        } catch (Exception e) {
            System.err.println("Terraform error: " + e.getMessage());
            throw new RuntimeException("Failed to provision database with Terraform", e);
        }
    }
    private void updateDatabaseWithTerraform(DBinstance dbInstance) {
        try {
            String instanceDir = "/app/terraform/instances/" + dbInstance.getIdDBinstance();
            File dir = new File(instanceDir);
            if (!dir.exists()) {
                throw new RuntimeException("Terraform state directory not found for instance: " + dbInstance.getIdDBinstance());
            }
            ProcessBuilder pb = new ProcessBuilder(
                    "terraform", "apply", "-auto-approve",
                    "-var", "db_name=" + dbInstance.getName(),
                    "-var", "db_type=" + dbInstance.getType().toString(),
                    "-var", "db_username=" + dbInstance.getDbUsername(),
                    "-var", "db_password=" + dbInstance.getDbPassword(),
                    "-var", "storage_size=" + dbInstance.getStorageSize(),
                    "-var", "replica_count=" + dbInstance.getReplicaCount(),
                    "-var", "availability_zone=" + (dbInstance.getAvailabilityZone() != null ? dbInstance.getAvailabilityZone().toString() : ""),
                    "-var", "backup_enabled=" + dbInstance.isBackupEnabled(),
                    "-var", "storage_class=standard",
                    "-var", "expose_external=true",
                    "-var", "firewall_ip=" + (dbInstance.getFirewallIp() != null ? dbInstance.getFirewallIp() : "")
            );
            pb.directory(dir);
            pb.inheritIO();
            Process process = pb.start();
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new RuntimeException("Terraform update failed with exit code: " + exitCode);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to update database with Terraform", e);
        }
    }

    private void deleteDatabaseWithTerraform(DBinstance dbInstance) {
        try {
            String instanceDir = "/app/terraform/instances/" + dbInstance.getIdDBinstance();
            File dir = new File(instanceDir);
            if (!dir.exists()) {
                throw new RuntimeException("Terraform state directory not found for instance: " + dbInstance.getIdDBinstance());
            }
            ProcessBuilder pb = new ProcessBuilder(
                    "terraform", "destroy", "-auto-approve",
                    "-var", "db_name=" + dbInstance.getName(),
                    "-var", "db_type=" + dbInstance.getType().toString(),
                    "-var", "db_username=" + dbInstance.getDbUsername(),
                    "-var", "db_password=" + dbInstance.getDbPassword(),
                    "-var", "storage_size=" + dbInstance.getStorageSize(),
                    "-var", "replica_count=" + dbInstance.getReplicaCount(),
                    "-var", "availability_zone=" + (dbInstance.getAvailabilityZone() != null ? dbInstance.getAvailabilityZone().toString() : ""),
                    "-var", "backup_enabled=" + dbInstance.isBackupEnabled(),
                    "-var", "storage_class=standard",
                    "-var", "expose_external=true",
                    "-var", "firewall_ip=" + (dbInstance.getFirewallIp() != null ? dbInstance.getFirewallIp() : "")
            );
            pb.directory(dir);
            pb.inheritIO();
            Process process = pb.start();
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new RuntimeException("Terraform destroy failed with exit code: " + exitCode);
            }
            // Clean up instance directory
            deleteDirectory(dir);
        } catch (Exception e) {
            throw new RuntimeException("Failed to delete database with Terraform", e);
        }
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
        directory.delete();
    }

}
