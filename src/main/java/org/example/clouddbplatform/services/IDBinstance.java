package org.example.clouddbplatform.services;


import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.UsageRecord;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

public interface IDBinstance {
    DBinstance provision(DBinstance dbInstance) throws IOException; // Create
    List<DBinstance> getAllInstances();          // Read All
    Optional<DBinstance> getInstanceById(Long id); // Read One
    DBinstance updateInstance(Long id, DBinstance updatedInstance); // Update
    void deleteInstance(Long id);               // Delete
    //List<UsageRecord> getUsageRecordsByInstanceId(Long id);
}