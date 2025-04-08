package org.example.clouddbplatform.services;

import org.example.clouddbplatform.Repositories.DatabaseInstanceRepository;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.DatabaseStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class DBinstanceService implements IDBinstance {
    @Autowired
    private DatabaseInstanceRepository repository;
    @Override
    public DBinstance provision(DBinstance dbInstance) {
        dbInstance.setStatus(DatabaseStatus.PENDING);
        dbInstance.setCreatedAt(LocalDateTime.now());
        return repository.save(dbInstance);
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
            db.setName(updatedInstance.getName());
            db.setType(updatedInstance.getType());
            db.setAvailabilityZone(updatedInstance.getAvailabilityZone());
            db.setStorageSize(updatedInstance.getStorageSize());
            db.setReplicaCount(updatedInstance.getReplicaCount());
            db.setDbUsername(updatedInstance.getDbUsername());
            db.setDbPassword(updatedInstance.getDbPassword());
            db.setBackupEnabled(updatedInstance.isBackupEnabled());
            db.setFirewallIp(updatedInstance.getFirewallIp());
            db.setStatus(updatedInstance.getStatus());
            return repository.save(db);
        }).orElseThrow(() -> new RuntimeException("DBInstance not found with id " + id));
    }

    @Override
    public void deleteInstance(Long id) {
        repository.deleteById(id);

    }
}
